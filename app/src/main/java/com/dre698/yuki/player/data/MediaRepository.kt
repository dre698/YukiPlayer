package com.dre698.yuki.player.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** The steps of a rescan; each owns a slice [from]..[to] of the overall progress bar. */
enum class RescanPhase(val from: Float, val to: Float) {
    CLEARING(0f, 0.05f),
    FINDING(0.05f, 0.15f),
    SCANNING(0.15f, 0.9f),
    LOADING(0.9f, 1f),
}

/** Where a rescan stands: the [phase], how far through it ([fraction], 0..1) and the files done of [total]. */
data class RescanProgress(val phase: RescanPhase, val fraction: Float = 0f, val done: Int = 0, val total: Int = 0) {
    val overall: Float get() = phase.from + (phase.to - phase.from) * fraction.coerceIn(0f, 1f)
}

internal fun folderOf(path: String?): String? = path?.substringBeforeLast('/', "")?.ifEmpty { null }

internal fun isInside(folder: String, parent: String): Boolean = folder == parent || folder.startsWith("$parent/")

class MediaRepository(
    private val context: Context,
    private val settings: AppSettings,
    private val downloads: DownloadStore,
) {

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs

    /** Everything found on the device; [songs] is this without the excluded folders and the songs below the minimum length. */
    private val _scanned = MutableStateFlow<List<Song>>(emptyList())
    val scanned: StateFlow<List<Song>> = _scanned

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded

    private fun artistsOf(artist: String, title: String, albumArtist: String = ""): List<String> {
        val names = ArtistSplit.collect(
            rawArtist = artist,
            title = title,
            delimiters = settings.artistDelimiters.flow.value,
            words = settings.artistWordDelimiters.flow.value,
            extractFromTitle = settings.artistFromTitle.flow.value,
        )
        if (!settings.groupByAlbumArtist.flow.value || albumArtist.isBlank() || albumArtist.equals("various artists", ignoreCase = true)) return names
        // The album artist goes first, so it is the main artist of every song on the album.
        val main = ArtistSplit.split(albumArtist, settings.artistDelimiters.flow.value, settings.artistWordDelimiters.flow.value)
        return (main + names).distinctBy { it.lowercase() }
    }

    /** Re-applies the artist separators to the songs already loaded. */
    suspend fun resplit(): List<Song> = withContext(Dispatchers.Default) {
        _scanned.value = _scanned.value.map { it.copy(artists = artistsOf(it.artist, it.title, it.albumArtist)) }
        publish()
    }

    /** Re-applies the excluded folders and the minimum song length without scanning again. */
    suspend fun refilter(): List<Song> = withContext(Dispatchers.Default) { publish() }

    private fun publish(): List<Song> {
        val excluded = settings.excludedFolders.flow.value
        val minMs = settings.minSongSeconds.flow.value * 1000L
        // Downloaded songs are always listed: the scanner can fail to read the length of a fragmented m4a.
        val downloaded = downloads.ids().toHashSet()
        val visible = _scanned.value.filter { song ->
            val folder = folderOf(song.path)
            (song.durationMs >= minMs || song.id in downloaded) &&
                (folder == null || excluded.none { isInside(folder, it) })
        }
        _songs.value = visible
        return visible
    }

    suspend fun refresh(): List<Song> = withContext(Dispatchers.IO) {
        val out = ArrayList<Song>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.YEAR,
        ) + if (Build.VERSION.SDK_INT >= 30) arrayOf(MediaStore.Audio.Media.GENRE, MediaStore.Audio.Media.ALBUM_ARTIST) else emptyArray()
        // Downloaded songs are always listed: the scanner can fail to read the length of a fragmented m4a.
        val downloaded = downloads.ids()
        val selection = "(${MediaStore.Audio.Media.IS_MUSIC} != 0)" +
            if (downloaded.isEmpty()) "" else " OR ${MediaStore.Audio.Media._ID} IN (${downloaded.joinToString(",")})"
        context.contentResolver.query(collection, projection, selection, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val iDuration = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val iTrack = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val iYear = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val iGenre = if (Build.VERSION.SDK_INT >= 30) c.getColumnIndex(MediaStore.Audio.Media.GENRE) else -1
            val iAlbumArtist = if (Build.VERSION.SDK_INT >= 30) c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST) else -1
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val title = c.getString(iTitle).orUnknown("Unknown title")
                val artist = c.getString(iArtist).orUnknown("Unknown artist")
                val albumArtist = if (iAlbumArtist >= 0) c.getString(iAlbumArtist).orEmpty().trim() else ""
                var song = Song(
                    id = id,
                    title = title,
                    artist = artist,
                    album = c.getString(iAlbum).orUnknown("Unknown album"),
                    albumId = c.getLong(iAlbumId),
                    durationMs = c.getLong(iDuration),
                    uri = ContentUris.withAppendedId(collection, id),
                    path = c.getString(iData),
                    trackNo = c.getInt(iTrack) % 1000,
                    artists = artistsOf(artist, title, albumArtist),
                    addedAt = c.getLong(iAdded),
                    year = c.getInt(iYear),
                    genre = if (iGenre >= 0) cleanGenre(c.getString(iGenre)) else "",
                    albumArtist = albumArtist,
                )
                // Downloaded files carry no tags or cover: use what YouTube Music said about them.
                downloads.meta(id)?.let { m ->
                    // "YouTube Music" only stands for a missing album; grouping by it gave every such song one cover.
                    val album = m.album.takeUnless { it == "YouTube Music" }.orEmpty()
                    // The artist keeps same-named albums apart.
                    val albumKey = if (album.isEmpty()) m.videoId else "$album\u0000${m.artists.firstOrNull() ?: m.artist}"
                    song = song.copy(
                        title = m.title,
                        artist = m.artist,
                        artists = m.artists.ifEmpty { artistsOf(m.artist, m.title) },
                        album = album.ifEmpty { m.title },
                        albumId = DOWNLOAD_ALBUM_BASE + kotlin.math.abs(albumKey.hashCode().toLong()),
                        artUrl = m.artUrl,
                        trackNo = if (m.track > 0) m.track else song.trackNo,
                        durationMs = if (song.durationMs > 0) song.durationMs else m.durationMs,
                    )
                }
                out += song
            }
        }
        out.sortBy { it.title.lowercase() }
        _scanned.value = out
        val visible = publish()
        _loaded.value = true
        visible
    }

    /**
     * Asks Android's media scanner to look at storage again: every audio file found on the device
     * plus every path already known, so files that were deleted drop out of MediaStore. [onProgress]
     * gets the current step. Call [refresh] afterwards to pick up the result.
     */
    suspend fun rescanStorage(onProgress: (RescanProgress) -> Unit = {}) = withContext(Dispatchers.IO) {
        val paths = LinkedHashSet<String>()
        _scanned.value.forEach { s -> s.path?.let { paths.add(it) } }
        onProgress(RescanProgress(RescanPhase.FINDING))
        walkAudio(Environment.getExternalStorageDirectory(), 0, paths)
        val all = paths.toList()
        onProgress(RescanProgress(RescanPhase.SCANNING, 0f, 0, all.size))
        var done = 0
        for (batch in all.chunked(100)) {
            val left = AtomicInteger(batch.size)
            val finished = CompletableDeferred<Unit>()
            MediaScannerConnection.scanFile(context, batch.toTypedArray(), null) { _, _ ->
                if (left.decrementAndGet() == 0) finished.complete(Unit)
            }
            withTimeoutOrNull(30_000L) { finished.await() }
            done += batch.size
            onProgress(RescanProgress(RescanPhase.SCANNING, done.toFloat() / all.size, done, all.size))
        }
    }

    /** Audio files under [dir], skipping hidden folders, folders with a .nomedia file and Android/. */
    private fun walkAudio(dir: File, depth: Int, out: MutableSet<String>) {
        if (depth > 12) return
        val children = dir.listFiles() ?: return
        if (children.any { it.name == ".nomedia" }) return
        for (f in children) {
            if (f.isDirectory) {
                if (f.name.startsWith(".") || (depth == 0 && f.name == "Android")) continue
                walkAudio(f, depth + 1, out)
            } else if (f.extension.lowercase() in AUDIO_EXTS) out.add(f.path)
        }
    }

    private companion object {
        val AUDIO_EXTS = setOf("mp3", "m4a", "flac", "ogg", "oga", "opus", "wav", "aac", "alac", "wma", "mka")

        /** Album ids of downloaded songs, kept clear of the ids MediaStore hands out. */
        const val DOWNLOAD_ALBUM_BASE = 1_000_000_000_000L
    }

    /** Old ID3 tags store a number like "(13)" instead of a name; those are treated as no genre. */
    private fun cleanGenre(raw: String?): String {
        val g = raw?.trim().orEmpty()
        if (g.isEmpty() || g == "<unknown>") return ""
        if (g.all { it.isDigit() || it == '(' || it == ')' }) return ""
        return g
    }

    private fun String?.orUnknown(fallback: String): String =
        if (this.isNullOrBlank() || this == "<unknown>") fallback else this
}
