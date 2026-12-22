package com.dre698.yuki.player.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Cover art cache in three tiers: memory (LRU), disk (small JPEGs in cacheDir) and the media
 * provider. Covers are keyed per album and sized to a few fixed buckets, so scrolling a list only
 * hits the provider once per album instead of once per row and size.
 */
object ArtCache {
    private val memory = object : LruCache<String, Bitmap>(memoryLimit()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun memoryLimit(): Int = if (LowRam.on) {
        (Runtime.getRuntime().maxMemory() / 16).toInt().coerceIn(6 * 1024 * 1024, 24 * 1024 * 1024)
    } else {
        (Runtime.getRuntime().maxMemory() / 8).toInt().coerceIn(16 * 1024 * 1024, 96 * 1024 * 1024)
    }

    /** Applies the limit of the current low-RAM mode and reloads covers in the matching format. */
    fun applyMemoryMode() {
        memory.resize(memoryLimit())
        memory.evictAll()
    }
    private val misses: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val gate = Semaphore(4)
    private val writes = java.util.concurrent.atomic.AtomicInteger()

    /** Most the disk tier may hold; the least recently used covers are deleted past it. */
    @Volatile private var limitBytes = 200L * 1024 * 1024

    /** [mb] of 0 or less means no limit. */
    fun setLimitMb(mb: Int) {
        limitBytes = if (mb <= 0) Long.MAX_VALUE else mb * 1024L * 1024L
    }

    /** Deletes the least recently used covers until the disk tier is a little under the limit. */
    fun trim(context: Context) {
        if (limitBytes == Long.MAX_VALUE) return
        val files = dir(context).listFiles { f -> f.isFile && f.name.endsWith(".jpg") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= limitBytes) return
        val target = limitBytes / 10 * 9
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= target) break
            total -= f.length()
            f.delete()
        }
    }

    @Volatile private var dir: File? = null

    private fun dir(context: Context): File =
        dir ?: File(context.applicationContext.cacheDir, "art").also { it.mkdirs(); dir = it }

    /** Size of the "Original" player cover: the picture as it is, but never larger than this so memory stays safe. */
    const val ORIGINAL_PX = 1600

    private val buckets = intArrayOf(192, 256, 384, 512, 800, ORIGINAL_PX)

    private fun bucket(px: Int) = when {
        px <= 192 -> 192
        px <= 256 -> 256
        px <= 384 -> 384
        px <= 512 -> 512
        px <= 1080 -> 800
        else -> if (LowRam.on) 800 else ORIGINAL_PX
    }

    private fun artKey(song: Song) = when {
        song.videoId != null -> "y${song.videoId}"
        song.albumId > 0 -> "a${song.albumId}"
        else -> "s${song.id}"
    }
    private fun memKey(song: Song, b: Int) = "${artKey(song)}:$b"

    fun peek(song: Song, px: Int): Bitmap? = memory.get(memKey(song, bucket(px)))

    suspend fun load(context: Context, song: Song, px: Int): Bitmap? {
        val b = bucket(px)
        val k = memKey(song, b)
        memory.get(k)?.let { return it }
        if (k in misses) return null
        return withContext(Dispatchers.IO) {
            memory.get(k)?.let { return@withContext it }
            val file = File(dir(context), "${artKey(song)}_$b.jpg")
            if (file.isFile) {
                BitmapFactory.decodeFile(file.path, decodeOptions())?.let {
                    // Marks the cover as recently used (at most once a day) so trimming keeps what is actually shown.
                    val now = System.currentTimeMillis()
                    if (now - file.lastModified() > 86_400_000L) file.setLastModified(now)
                    memory.put(k, it)
                    return@withContext it
                }
                file.delete()
            }
            gate.withPermit {
                currentCoroutineContext().ensureActive()
                memory.get(k)?.let { return@withPermit it }
                try {
                    val raw = if (song.artUrl != null) downloadArt(song.artUrl, b) else context.contentResolver.loadThumbnail(song.uri, Size(b, b), null)
                    // Covers have no transparency, so RGB_565 halves their memory on small phones.
                    val wanted = if (LowRam.on) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                    val bmp = if (raw.config == Bitmap.Config.HARDWARE || (LowRam.on && raw.config != wanted)) {
                        raw.copy(wanted, false).also { raw.recycle() }
                    } else raw
                    runCatching {
                        val tmp = File(file.parentFile, file.name + ".tmp")
                        FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                        if (!tmp.renameTo(file)) tmp.delete()
                    }
                    if (writes.incrementAndGet() % 50 == 0) trim(context)
                    memory.put(k, bmp)
                    bmp
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    misses.add(k)
                    null
                }
            }
        }
    }

    /** Forgets every cover, in memory and on disk; they are read from the files again when needed. */
    fun clearAll(context: Context) {
        memory.evictAll()
        misses.clear()
        dir(context).listFiles()?.forEach { it.delete() }
    }

    /** Forgets the cover of this song's album after its embedded picture changed. */
    fun invalidate(context: Context, song: Song) {
        val key = artKey(song)
        for (b in buckets) {
            memory.remove("$key:$b")
            misses.remove("$key:$b")
            File(dir(context), "${key}_$b.jpg").delete()
        }
    }

    suspend fun loadUrl(url: String, px: Int): Bitmap? {
        val b = bucket(px)
        val k = "u:$url:$b"
        memory.get(k)?.let { return it }
        return withContext(Dispatchers.IO) {
            gate.withPermit { runCatching { downloadArt(url, b) }.getOrNull()?.also { memory.put(k, it) } }
        }
    }

    private fun decodeOptions(sample: Int = 1) = BitmapFactory.Options().apply {
        inSampleSize = sample
        if (LowRam.on) inPreferredConfig = Bitmap.Config.RGB_565
    }

    /** Drops the covers held in memory; they come back from disk when shown again. */
    fun trimMemory() = memory.evictAll()

    private fun downloadArt(url: String, target: Int): Bitmap {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 12000
            val bytes = c.inputStream.use { it.readBytes() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= target) sample *= 2
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions(sample))
                ?: throw java.io.IOException("bad image")
        } finally {
            c.disconnect()
        }
    }

    /** Warms the disk cache for every album in the background; nothing is kept in memory. */
    suspend fun prefetch(context: Context, songs: List<Song>) = withContext(Dispatchers.IO) {
        val seen = HashSet<String>()
        val d = dir(context)
        for (s in songs) {
            if (!seen.add(artKey(s))) continue
            if (File(d, "${artKey(s)}_192.jpg").isFile) continue
            if (memKey(s, 192) in misses) continue
            load(context, s, 192)
            kotlinx.coroutines.yield()
        }
    }
}

@Composable
fun rememberSongArt(song: Song?, px: Int): State<ImageBitmap?> {
    val context = LocalContext.current.applicationContext
    return produceState<ImageBitmap?>(
        initialValue = song?.let { ArtCache.peek(it, px) }?.asImageBitmap(),
        song?.id,
        px,
    ) {
        value = if (song == null) null else ArtCache.load(context, song, px)?.asImageBitmap()
    }
}

@Composable
fun rememberUrlImage(url: String?, px: Int): State<ImageBitmap?> = produceState<ImageBitmap?>(null, url, px) {
    value = if (url == null) null else ArtCache.loadUrl(url, px)?.asImageBitmap()
}
