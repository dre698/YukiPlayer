package com.dre698.yuki.player.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Artist photos from the Deezer search API, the same source PixelPlayer uses. The picture is
 * downloaded once, shrunk and kept in cacheDir; artists without a match are remembered for a few
 * days so a missing photo does not trigger a request on every scroll.
 */
object ArtistImages {
    private const val SEARCH = "https://api.deezer.com/search/artist"
    private const val NONE_TTL_MS = 3L * 24 * 3600 * 1000
    private const val TARGET_PX = 512

    private val memory = object : LruCache<String, Bitmap>(memoryLimit()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val gate = Semaphore(3)

    private fun memoryLimit() = (if (LowRam.on) 4 else 12) * 1024 * 1024

    fun applyMemoryMode() {
        memory.resize(memoryLimit())
        memory.evictAll()
    }
    private val failedThisSession: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Volatile private var dir: File? = null

    private fun dir(context: Context): File =
        dir ?: File(context.applicationContext.cacheDir, "artists").also { it.mkdirs(); dir = it }

    private fun norm(name: String) = name.trim().lowercase()

    private fun hash(name: String): String =
        MessageDigest.getInstance("MD5").digest(norm(name).toByteArray()).joinToString("") { "%02x".format(it) }

    private fun letters(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    fun peek(name: String): Bitmap? = memory.get(norm(name))

    suspend fun load(context: Context, name: String, online: Boolean): Bitmap? {
        val key = norm(name)
        if (key.isEmpty() || key == "unknown artist") return null
        memory.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            val d = dir(context)
            val file = File(d, "${hash(name)}.jpg")
            if (file.isFile) {
                BitmapFactory.decodeFile(file.path, decodeOptions())?.let {
                    memory.put(key, it)
                    return@withContext it
                }
                file.delete()
            }
            val none = File(d, "${hash(name)}.none")
            if (none.isFile && System.currentTimeMillis() - none.lastModified() < NONE_TTL_MS) return@withContext null
            if (!online || key in failedThisSession) return@withContext null
            gate.withPermit {
                try {
                    val url = findUrl(name)
                    if (url == null) {
                        runCatching { none.writeText("") }
                        return@withPermit null
                    }
                    val bytes = download(url) ?: run { failedThisSession.add(key); return@withPermit null }
                    val bmp = decodeScaled(bytes) ?: return@withPermit null
                    runCatching { FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
                    memory.put(key, bmp)
                    bmp
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    failedThisSession.add(key)
                    null
                }
            }
        }
    }

    fun clear(context: Context) {
        memory.evictAll()
        failedThisSession.clear()
        dir(context).listFiles()?.forEach { it.delete() }
    }

    private fun findUrl(name: String): String? {
        val body = httpGet("$SEARCH?q=${URLEncoder.encode(name, "UTF-8")}&limit=6") ?: return null
        val data = JSONObject(body).optJSONArray("data") ?: return null
        val wanted = letters(name)
        for (i in 0 until data.length()) {
            val o = data.optJSONObject(i) ?: continue
            val got = letters(o.optString("name"))
            if (got.isEmpty() || wanted.isEmpty()) continue
            if (got == wanted || got.contains(wanted) || wanted.contains(got)) {
                return listOf("picture_xl", "picture_big", "picture_medium")
                    .map { o.optString(it) }
                    .firstOrNull { it.startsWith("https://") && !it.contains("/images/artist//") }
            }
        }
        return null
    }

    private fun decodeOptions(sample: Int = 1) = BitmapFactory.Options().apply {
        inSampleSize = sample
        if (LowRam.on) inPreferredConfig = Bitmap.Config.RGB_565
    }

    fun trimMemory() = memory.evictAll()

    private fun decodeScaled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= TARGET_PX) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions(sample))
    }

    private fun httpGet(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 12000
            c.setRequestProperty("User-Agent", "YukiPlayer/1.0 (personal use)")
            if (c.responseCode !in 200..299) return null
            return c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
        } finally {
            c.disconnect()
        }
    }

    private fun download(url: String): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 15000
            if (c.responseCode !in 200..299) return null
            val bytes = c.inputStream.use { it.readBytes() }
            return if (bytes.size in 1..(4 * 1024 * 1024)) bytes else null
        } finally {
            c.disconnect()
        }
    }
}

@Composable
fun rememberArtistImage(name: String, enabled: Boolean): State<ImageBitmap?> {
    val context = LocalContext.current.applicationContext
    return produceState<ImageBitmap?>(
        initialValue = ArtistImages.peek(name)?.asImageBitmap(),
        name,
        enabled,
    ) {
        value = ArtistImages.load(context, name, enabled)?.asImageBitmap()
    }
}
