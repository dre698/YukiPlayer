package com.dre698.yuki.player.download

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.dre698.yuki.player.data.DownloadMeta
import com.dre698.yuki.player.data.DownloadStore
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yt.StreamResolver
import com.dre698.yuki.player.yt.remoteSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch

/**
 * Saves YouTube Music songs into Music/Yuki Player so they play offline. Songs are downloaded one at a
 * time; [DownloadService] keeps the process alive and shows the progress while the queue is not empty.
 */
class Downloads(
    private val context: Context,
    private val store: DownloadStore,
    /** The album name and cover of a song that was listed without them, or null when it is on no album. */
    private val findAlbum: suspend (Song) -> Pair<String, String?>?,
    /** Called after a file is saved, so the library is scanned again and shows it. */
    private val onSaved: () -> Unit,
) {
    /** [percent] is -1 while the song is still waiting. */
    data class Item(val song: Song, val percent: Int)

    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<Song>(Channel.UNLIMITED)
    private val main = Handler(Looper.getMainLooper())

    /** Songs queued in bulk; they don't get a toast each when they finish. */
    private val quiet = ConcurrentHashMap.newKeySet<Long>()

    /** Subfolder of Music/Yuki Player for the songs queued with their album or playlist. */
    private val folders = ConcurrentHashMap<Long, String>()

    init {
        scope.launch { for (song in queue) process(song) }
    }

    /**
     * Queues a whole album or playlist into its own folder named [name], leaving out songs that are already
     * saved or waiting.
     */
    fun enqueueAll(songs: List<Song>, name: String) {
        scope.launch {
            val fresh = songs.distinctBy { it.videoId }.filter { song ->
                val vid = song.videoId
                vid != null && _items.value.none { it.song.videoId == vid } && !isDownloaded(vid)
            }
            if (fresh.isEmpty()) {
                toast(tr("Already downloaded"))
                return@launch
            }
            quiet.addAll(fresh.map { it.id })
            folderName(name)?.let { folder -> fresh.forEach { folders[it.id] = folder } }
            _items.update { list -> list + fresh.map { Item(it, -1) } }
            toast(tr("Downloading") + ": ${fresh.size} " + tr("songs"))
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
            fresh.forEach { queue.send(it) }
        }
    }

    /** Drops everything still waiting; the song being saved right now is finished. */
    fun cancelWaiting() {
        val dropped = HashSet<Long>()
        while (true) {
            val song = queue.tryReceive().getOrNull() ?: break
            dropped += song.id
        }
        quiet.removeAll(dropped)
        folders.keys.removeAll(dropped)
        _items.update { list -> list.filterNot { it.song.id in dropped } }
    }

    fun enqueue(song: Song) {
        val vid = song.videoId ?: return
        scope.launch {
            if (_items.value.any { it.song.videoId == vid }) {
                toast(tr("Already in the download queue"))
                return@launch
            }
            if (isDownloaded(vid)) {
                toast(tr("Already downloaded"))
                return@launch
            }
            _items.update { it + Item(song, -1) }
            toast(tr("Downloading") + ": " + song.title)
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
            queue.send(song)
        }
    }

    /** [name] made safe to use as a folder name; null when nothing usable is left. */
    private fun folderName(name: String): String? =
        name.replace(UNSAFE, "_").take(80).trim(' ', '.').takeIf { it.isNotEmpty() }

    private fun isDownloaded(videoId: String): Boolean {
        val m = store.byVideo(videoId) ?: return false
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, m.mediaId)
        val exists = runCatching {
            context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media._ID), null, null, null)?.use { it.count > 0 } ?: false
        }.getOrDefault(false)
        if (!exists) store.remove(m.mediaId)
        return exists
    }

    /** Looks up the album and cover of earlier downloads that were saved without one. */
    fun repairAlbums() {
        scope.launch {
            var changed = false
            for (m in store.all()) {
                if (hasAlbum(m.album)) continue
                val song = remoteSong(m.videoId, m.title, m.artists, NO_ALBUM, m.durationMs, m.artUrl)
                val found = lookup(song) ?: continue
                // The file may have been removed from the list while the lookup ran.
                if (store.meta(m.mediaId) == null) continue
                store.add(
                    DownloadMeta(m.videoId, m.mediaId, m.title, m.artist, m.artists, found.first, found.second ?: m.artUrl, m.durationMs, m.track),
                )
                changed = true
            }
            if (changed) onSaved()
        }
    }

    private fun hasAlbum(album: String) = album.isNotBlank() && album != NO_ALBUM && album != "Unknown album"

    private suspend fun lookup(song: Song): Pair<String, String?>? = try {
        findAlbum(song)?.takeIf { hasAlbum(it.first) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "no album for ${song.videoId}", e)
        null
    }

    private suspend fun process(song: Song) {
        try {
            // Home cards and mixes list songs without an album, and often with a video thumbnail as cover.
            val found = if (hasAlbum(song.album)) null else lookup(song)
            val full = if (found == null) song else song.copy(album = found.first, artUrl = found.second ?: song.artUrl)
            val meta = download(full)
            store.add(meta)
            if (song.id !in quiet) toast(tr("Downloaded") + ": " + song.title)
            onSaved()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "download failed for ${song.videoId}", e)
            toast(tr("Download failed") + ": " + song.title)
        } finally {
            quiet.remove(song.id)
            folders.remove(song.id)
            _items.update { list -> list.filterNot { it.song.id == song.id } }
        }
    }

    private fun setPercent(song: Song, percent: Int) {
        _items.update { list -> list.map { if (it.song.id == song.id && it.percent != percent) it.copy(percent = percent) else it } }
    }

    // ---- download ------------------------------------------------------------------------

    private class Sink(val out: OutputStream, val abort: () -> Unit, val finish: () -> Long)

    private fun download(song: Song): DownloadMeta {
        val vid = song.videoId ?: throw IOException("not a YouTube Music song")
        val r = StreamResolver.resolve(vid, m4aOnly = true)
        val ext = "m4a"
        val mime = "audio/mp4"
        val artist = song.artist.trim()
        val base = (if (artist.isNotEmpty()) "$artist - ${song.title}" else song.title).replace(UNSAFE, "_")
        val sink = openSink(song, base, ext, mime)
        var ok = false
        val mediaId = try {
            sink.out.use { copy(r, it) { p -> setPercent(song, p) } }
            sink.finish().also { ok = true }
        } finally {
            if (!ok) sink.abort()
        }
        return DownloadMeta(
            videoId = vid,
            mediaId = mediaId,
            title = song.title,
            artist = song.artist,
            artists = song.artists,
            album = if (hasAlbum(song.album)) song.album else "",
            artUrl = song.artUrl,
            durationMs = song.durationMs,
            track = song.trackNo,
        )
    }

    private fun openSink(song: Song, base: String, ext: String, mime: String): Sink {
        val resolver = context.contentResolver
        val path = folders[song.id]?.let { "Yuki Player/$it" } ?: "Yuki Player"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "$base.$ext")
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/$path")
                put(MediaStore.Audio.Media.TITLE, song.title)
                put(MediaStore.Audio.Media.ARTIST, song.artist)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IOException("cannot create the file")
            val out = resolver.openOutputStream(uri) ?: throw IOException("cannot open the file")
            return Sink(
                out,
                abort = { runCatching { resolver.delete(uri, null, null) } },
                finish = {
                    resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                    ContentUris.parseId(uri)
                },
            )
        }
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), path)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create $dir")
        val file = File(dir, "$base.$ext")
        return Sink(
            file.outputStream(),
            abort = { file.delete() },
            finish = {
                var id = -1L
                val latch = CountDownLatch(1)
                MediaScannerConnection.scanFile(context, arrayOf(file.path), arrayOf(mime)) { _, uri ->
                    if (uri != null) id = ContentUris.parseId(uri)
                    latch.countDown()
                }
                latch.await(15, java.util.concurrent.TimeUnit.SECONDS)
                if (id < 0) throw IOException("file was not indexed")
                id
            },
        )
    }

    /** Ranged requests in chunks: a single open-ended request is throttled by the server. */
    private fun copy(r: StreamResolver.Resolved, out: OutputStream, progress: (Int) -> Unit) {
        val buf = ByteArray(64 * 1024)
        var pos = 0L
        var total = -1L
        var last = -1
        while (total < 0 || pos < total) {
            var attempt = 0
            while (true) {
                val start = pos
                val c = URL(r.url).openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 15_000
                    c.readTimeout = 20_000
                    c.setRequestProperty("User-Agent", r.userAgent)
                    c.setRequestProperty("Accept-Encoding", "identity")
                    c.setRequestProperty("Range", "bytes=$start-${start + CHUNK - 1}")
                    val code = c.responseCode
                    if (code != 206 && code != 200) throw IOException("http $code")
                    if (code == 200 && start > 0) throw IOException("range ignored")
                    if (code == 206) {
                        total = c.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: throw IOException("no length")
                    }
                    c.inputStream.use { ins ->
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            pos += n
                        }
                    }
                    if (code == 200) total = pos
                    break
                } catch (e: IOException) {
                    if (++attempt >= 3 || (pos == 0L && total < 0)) throw e
                } finally {
                    c.disconnect()
                }
            }
            val p = if (total > 0) (pos * 100 / total).toInt().coerceIn(0, 100) else 0
            if (p != last) {
                last = p
                progress(p)
            }
        }
    }

    private fun toast(text: String) {
        main.post { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
    }

    private companion object {
        const val TAG = "Downloads"
        /** What the YouTube Music parser puts in place of a missing album. */
        const val NO_ALBUM = "YouTube Music"
        const val CHUNK = 4L * 1024 * 1024
        /** Characters a file or folder name cannot hold. */
        val UNSAFE = Regex("[\\\\/:*?\"<>|]")
    }
}
