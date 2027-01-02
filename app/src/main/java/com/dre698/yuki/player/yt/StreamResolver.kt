package com.dre698.yuki.player.yt

import android.os.SystemClock
import android.util.Log
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.StreamInfo
import com.dre698.yuki.player.stream.StreamFormat
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** Turns a video id into a direct audio URL with NewPipeExtractor. URLs expire, so they are cached for a few hours only. */
object StreamResolver {
    private const val TTL_MS = 4L * 3600 * 1000
    private const val TAG = "StreamResolver"
    private const val TIMING = "YukiTiming"
    /** Set once at startup; lets requests carry the signed-in account so YouTube skips the bot check. */
    @Volatile var auth: YtAuth? = null

    fun clearCache() = cache.clear()
    private const val FIREFOX_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
    private val cache = ConcurrentHashMap<String, Pair<Resolved, Long>>()
    private const val UNCAPPED = Int.MAX_VALUE
    private const val MAX_VIDEO_HEIGHT = 720

    /** Cache key: a capped (low quality) stream of a song is not the same stream as its best one. */
    private fun keyOf(videoId: String, maxKbps: Int, m4aOnly: Boolean = false) =
        (if (maxKbps == UNCAPPED) videoId else "$videoId@$maxKbps") + if (m4aOnly) "#m4a" else ""

    @Volatile private var ready = false

    private fun init() {
        if (ready) return
        synchronized(this) {
            if (!ready) {
                NewPipe.init(HttpDownloader)
                ready = true
            }
        }
    }

    class Resolved(val url: String, val userAgent: String, val format: StreamFormat? = null)

    private class ClientSpec(
        val name: String,
        val id: String,
        val version: String,
        val ua: String,
        val extra: JSONObject.() -> Unit,
        val embed: Boolean = false,
        val useAuth: Boolean = false,
        /** Talks to the API host the native apps use, with a visitor id issued to this very client. */
        val gapis: Boolean = false,
    )

    private const val VISIONOS_VERSION = "1.04"
    private const val VISIONOS_DEVICE = "RealityDevice17,1"

    private val clients = listOf(
        // Same request NewPipeExtractor makes: direct links without a PO token, sound and picture.
        ClientSpec(
            "VISIONOS", "101", VISIONOS_VERSION,
            "com.google.visionos.youtube/$VISIONOS_VERSION($VISIONOS_DEVICE; U; CPU visionOS 26_6_0 like Mac OS X; US)",
            {
                put("clientScreen", "WATCH"); put("platform", "MOBILE"); put("deviceMake", "Apple")
                put("deviceModel", VISIONOS_DEVICE); put("osName", "visionOS"); put("osVersion", "26.6.0.23O770")
            },
            gapis = true,
        ),
        // Only client that still accepts the signed-in account without a PO token; skipped when logged out.
        ClientSpec(
            "TVHTML5", "7", "7.20250312.16.00",
            "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version",
            {},
            useAuth = true,
        ),
        ClientSpec(
            "ANDROID_VR", "28", "1.60.19",
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            { put("deviceMake", "Oculus"); put("deviceModel", "Quest 3"); put("androidSdkVersion", 32); put("osName", "Android"); put("osVersion", "12L") },
        ),
        ClientSpec(
            "ANDROID_MUSIC", "21", "7.27.52",
            "com.google.android.apps.youtube.music/7.27.52 (Linux; U; Android 11) gzip",
            { put("androidSdkVersion", 30); put("osName", "Android"); put("osVersion", "11") },
        ),
        ClientSpec(
            "IOS", "5", "20.10.4",
            "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            { put("deviceMake", "Apple"); put("deviceModel", "iPhone16,2"); put("osName", "iPhone"); put("osVersion", "18.3.2.22D82") },
        ),
        ClientSpec("TVHTML5_SIMPLY_EMBEDDED_PLAYER", "85", "2.0", FIREFOX_UA, {}, embed = true),
    )

    private const val COOLDOWN_MS = 10L * 60 * 1000
    private val locks = ConcurrentHashMap<String, Any>()
    /** Clients that were refused for the whole account/device (bot check, 4xx) are skipped for a while. */
    private val cooldown = ConcurrentHashMap<String, Long>()
    private val prefetcher = java.util.concurrent.Executors.newFixedThreadPool(2)

    /** A fresh link can be refused once and accepted on the next request, so ask again before moving on. */
    private const val PROBE_403 = "probe http 403"
    private const val PROBE_TRIES = 3

    private fun cooling(key: String) = (cooldown[key] ?: 0L) > System.currentTimeMillis()

    private fun coolDownIfRefused(key: String, why: String) {
        if (why.contains("LOGIN_REQUIRED") || why.contains("page needs to be reloaded") || why.startsWith("http 4")) {
            cooldown[key] = System.currentTimeMillis() + COOLDOWN_MS
        }
    }

    private fun cached(key: String): Resolved? =
        cache[key]?.takeIf { (_, at) -> System.currentTimeMillis() - at < TTL_MS }?.first

    /** Resolves in the background so the URL is ready when the song is reached. Errors are ignored. */
    fun prefetch(videoId: String, maxKbps: Int = UNCAPPED) {
        if (cached(keyOf(videoId, maxKbps)) != null) return
        prefetcher.execute { runCatching { resolve(videoId, maxKbps) } }
    }

    /**
     * One resolve per id at a time: playback waits for a running prefetch instead of repeating it.
     * [maxKbps] picks the best stream at or below that bitrate (the lowest one when none fits).
     * [m4aOnly] skips WebM streams, which MediaStore refuses to save as audio.
     */
    fun resolve(videoId: String, maxKbps: Int = UNCAPPED, m4aOnly: Boolean = false): Resolved {
        val key = keyOf(videoId, maxKbps, m4aOnly)
        cached(key)?.let { return it }
        synchronized(locks.getOrPut(key) { Any() }) {
            cached(key)?.let { return it }
            return resolveUncached(videoId, maxKbps, m4aOnly)
        }
    }

    private fun resolveUncached(videoId: String, maxKbps: Int, m4aOnly: Boolean): Resolved {
        val cacheKey = keyOf(videoId, maxKbps, m4aOnly)
        val reasons = StringBuilder()
        val loggedIn = auth?.cookie?.isNotEmpty() == true
        for (c in clients) {
            if (c.useAuth && !loggedIn) continue
            val key = "${c.name}:$loggedIn"
            if (cooling(key)) {
                Log.w(TAG, "${c.name} skipped for $videoId: cooling down")
                continue
            }
            var attempt = 1
            while (true) {
                lastReason.remove()
                val start = SystemClock.elapsedRealtime()
                val result = runCatching { resolveInnerTube(videoId, c, maxKbps, m4aOnly) }
                val fetched = SystemClock.elapsedRealtime()
                val r = result.getOrNull()?.takeIf { probe(it) }
                Log.i(TIMING, "$videoId ${c.name}: player ${fetched - start} ms, probe ${SystemClock.elapsedRealtime() - fetched} ms, ok=${r != null}")
                if (r != null) {
                    cache[cacheKey] = r to System.currentTimeMillis()
                    return r
                }
                val why = result.exceptionOrNull()?.toString() ?: lastReason.get() ?: "stream rejected (probe)"
                Log.w(TAG, "${c.name} failed for $videoId (try $attempt): $why")
                if (why == PROBE_403 && attempt++ < PROBE_TRIES) continue
                if (result.exceptionOrNull() == null) coolDownIfRefused(key, why)
                reasons.append(c.name).append(": ").append(why).append("; ")
                break
            }
        }
        val newPipeStart = SystemClock.elapsedRealtime()
        try {
            init()
            val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
            val all = info.audioStreams.filter { it.isUrl && (!m4aOnly || it.format?.suffix == "m4a") }
            // NewPipe reports the average bitrate in kbps. Under a cap: the best that fits, then the rest from the lowest up.
            val candidates = if (maxKbps == UNCAPPED) {
                all.sortedByDescending { it.averageBitrate }
            } else {
                val (fits, over) = all.partition { it.averageBitrate in 1..maxKbps }
                fits.sortedByDescending { it.averageBitrate } + over.sortedBy { it.averageBitrate }
            }
            if (candidates.isEmpty()) throw IOException("No audio stream for $videoId")
            var found: Resolved? = null
            for (a in candidates.take(4)) {
                val cand = Resolved(a.content, FIREFOX_UA, StreamFormat(codec = codecLabel(a.format?.suffix.orEmpty()), kbps = a.averageBitrate.takeIf { it > 0 }))
                if (probe(cand)) { found = cand; break }
                Log.w(TAG, "NewPipe stream rejected for $videoId: ${lastReason.get()}")
            }
            val r = found ?: throw IOException("stream rejected (probe)")
            Log.i(TIMING, "$videoId NewPipe: ${SystemClock.elapsedRealtime() - newPipeStart} ms")
            cache[cacheKey] = r to System.currentTimeMillis()
            return r
        } catch (e: Exception) {
            Log.w(TAG, "NewPipe failed for $videoId: $e")
            throw IOException("Cannot resolve $videoId. $reasons NewPipe: $e", e)
        }
    }

    private val lastReason = ThreadLocal<String>()

    private const val GAPIS = "https://youtubei.googleapis.com/youtubei/v1"
    private val appVisitors = ConcurrentHashMap<String, String>()

    private fun randomToken(length: Int): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        return (1..length).map { chars.random() }.joinToString("")
    }

    /** The visitor id YouTube issues to [spec] itself; null when that fails, and asked for again. */
    private fun appVisitorData(spec: ClientSpec): String? = appVisitors[spec.name] ?: runCatching {
        val client = JSONObject()
            .put("clientName", spec.name)
            .put("clientVersion", spec.version)
            .put("hl", "en")
            .put("gl", "US")
        spec.extra(client)
        val body = JSONObject().put("context", JSONObject().put("client", client))
        val c = URL("$GAPIS/visitor_id?prettyPrint=false").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 8_000
            c.readTimeout = 10_000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", spec.ua)
            c.setRequestProperty("X-Goog-Api-Format-Version", "2")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            JSONObject(c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8))
                .optJSONObject("responseContext")?.optString("visitorData")?.takeIf { it.isNotEmpty() }
        } finally {
            c.disconnect()
        }
    }.getOrNull()?.also { appVisitors[spec.name] = it }

    @Volatile private var visitorId: String? = null

    /** YouTube's anonymous visitor id, read once from the home page; null when that fails, and asked for again. */
    private fun visitorData(): String? = visitorId ?: synchronized(this) {
        visitorId ?: runCatching {
            val c = URL("https://www.youtube.com/").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8_000
                c.readTimeout = 10_000
                c.setRequestProperty("User-Agent", FIREFOX_UA)
                val page = c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
                Regex("\"VISITOR_DATA\":\"([^\"]+)\"").find(page)?.groupValues?.get(1)
            } finally {
                c.disconnect()
            }
        }.getOrNull().also {
            visitorId = it
            Log.i(TIMING, "visitor id found=${it != null}")
        }
    }

    /**
     * Many resolved URLs (no PO token) pass a tiny range request but are refused with 403 once the player
     * asks the way it really does ("bytes=0-"). Probe the same way so such URLs are rejected here and the
     * next client/stream is tried, instead of failing at playback time.
     */
    private fun probe(r: Resolved): Boolean = try {
        val c = URL(r.url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 8_000
            c.setRequestProperty("User-Agent", r.userAgent)
            c.setRequestProperty("Accept-Encoding", "identity")
            c.setRequestProperty("Range", "bytes=0-")
            val code = c.responseCode
            if (code !in 200..206) lastReason.set("probe http $code")
            code in 200..206
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        lastReason.set("probe ${e.javaClass.simpleName}")
        false
    }

    /** A music video's picture and sound; [audioUrl] is null when [videoUrl] carries both. */
    class Video(val videoUrl: String, val audioUrl: String?, val userAgent: String)

    /** Videos whose picture could not be loaded; they play as audio until the app restarts. */
    val videoBroken = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())

    /** Tallest picture to ask for, picked from the video's quality menu. */
    @Volatile var videoMaxHeight = MAX_VIDEO_HEIGHT

    /** Picture heights on offer per video id, filled in as videos are resolved. */
    val videoHeights = java.util.concurrent.ConcurrentHashMap<String, List<Int>>()

    /** Blocks. H.264 up to [videoMaxHeight], which any phone can decode; links are looked up fresh every time. */
    fun resolveVideo(videoId: String): Video {
        val start = SystemClock.elapsedRealtime()
        return try {
            findVideo(videoId)
        } catch (e: Exception) {
            throw NoVideo(videoId, e)
        } finally {
            Log.i(TIMING, "$videoId video link: ${SystemClock.elapsedRealtime() - start} ms")
        }
    }

    /** No usable picture link. The player gives up on it quickly and plays the sound alone. */
    class NoVideo(videoId: String, cause: Throwable) : IOException("No video stream for $videoId", cause)

    private fun findVideo(videoId: String): Video {
        val loggedIn = auth?.cookie?.isNotEmpty() == true
        fun JSONObject.list(key: String): List<JSONObject> {
            val rows = optJSONArray(key) ?: return emptyList()
            return (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.filter { it.optString("url").isNotEmpty() }
        }
        fun works(url: String, ua: String) = probe(Resolved(url, ua))
        for (c in clients) {
            if (c.useAuth && !loggedIn) continue
            val key = "${c.name}:$loggedIn"
            if (cooling(key)) continue
            lastReason.remove()
            val response = runCatching { streamingData(videoId, c) }
            val data = response.getOrNull()
            if (data == null) {
                val why = response.exceptionOrNull()?.toString() ?: lastReason.get() ?: "no streamingData"
                Log.w(TAG, "video ${c.name} failed for $videoId: $why")
                if (response.exceptionOrNull() == null) coolDownIfRefused(key, why)
                continue
            }
            val adaptive = data.list("adaptiveFormats")
            val pictures = adaptive.filter { it.optString("mimeType").startsWith("video/mp4") && "avc1" in it.optString("mimeType") }
            val heights = pictures.map { it.optInt("height") }.filter { it > 0 }.distinct().sortedDescending()
            if (heights.isNotEmpty()) videoHeights[videoId] = heights
            val picture = pictures
                .filter { it.optInt("height") <= videoMaxHeight }
                .maxByOrNull { it.optInt("height") }?.optString("url")
            val sound = pickFormat(adaptive.filter { it.optString("mimeType").startsWith("audio/") }, UNCAPPED)?.optString("url")
            if (picture != null && sound != null && works(picture, c.ua) && works(sound, c.ua)) return Video(picture, sound, c.ua)
            val both = data.list("formats").maxByOrNull { it.optInt("height") }?.optString("url")
            if (both != null && works(both, c.ua)) return Video(both, null, c.ua)
            Log.w(TAG, "video ${c.name} failed for $videoId: ${lastReason.get() ?: "no usable format"}")
        }
        init()
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        fun heightOf(resolution: String) = resolution.substringBefore('p').toIntOrNull() ?: 0
        val sound = info.audioStreams.filter { it.isUrl }
            .sortedByDescending { it.averageBitrate }.take(2)
            .firstOrNull { works(it.content, FIREFOX_UA) }
        if (sound != null) {
            val picture = info.videoOnlyStreams
                .filter { it.isUrl && it.codec.orEmpty().startsWith("avc") }
                .filter { heightOf(it.getResolution()) <= videoMaxHeight }
                .sortedByDescending { heightOf(it.getResolution()) }.take(2)
                .firstOrNull { works(it.content, FIREFOX_UA) }
            if (picture != null) return Video(picture.content, sound.content, FIREFOX_UA)
        }
        val both = info.videoStreams.filter { it.isUrl }
            .sortedByDescending { heightOf(it.getResolution()) }
            .firstOrNull { works(it.content, FIREFOX_UA) }
            ?: throw IOException("No video stream for $videoId")
        return Video(both.content, null, FIREFOX_UA)
    }

    private fun resolveInnerTube(videoId: String, spec: ClientSpec, maxKbps: Int, m4aOnly: Boolean): Resolved? {
        val formats = streamingData(videoId, spec)?.optJSONArray("adaptiveFormats")
        if (formats == null) {
            if (lastReason.get() == null) lastReason.set("no streamingData")
            return null
        }
        val audio = (0 until formats.length()).mapNotNull { formats.optJSONObject(it) }
            .filter { it.optString("mimeType").startsWith(if (m4aOnly) "audio/mp4" else "audio/") && it.optString("url").isNotEmpty() }
        val best = pickFormat(audio, maxKbps)
        if (best == null) {
            lastReason.set("no direct audio url (ciphered)")
            return null
        }
        return Resolved(best.optString("url"), spec.ua, formatOf(best))
    }

    /** The player response's stream list as [spec] gets it; null when refused, with the reason in [lastReason]. */
    private fun streamingData(videoId: String, spec: ClientSpec): JSONObject? {
        val client = JSONObject()
            .put("clientName", spec.name)
            .put("clientVersion", spec.version)
            .put("hl", "en")
            .put("gl", "US")
        spec.extra(client)
        // Without a visitor id the app-less clients tend to be answered with "confirm you're not a bot".
        // The signed-in client already has an identity in its cookie.
        val visitor = when {
            spec.useAuth -> null
            spec.gapis -> appVisitorData(spec)
            else -> visitorData()
        }
        visitor?.let { client.put("visitorData", it) }
        val context = JSONObject().put("client", client)
        if (spec.embed) context.put("thirdParty", JSONObject().put("embedUrl", "https://www.youtube.com/"))
        val body = JSONObject()
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
            .put("context", context)
        if (spec.gapis) body.put("cpn", randomToken(16))
        val url = if (spec.gapis) {
            "$GAPIS/player?prettyPrint=false&t=${randomToken(12)}&id=$videoId"
        } else {
            "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
        }
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", spec.ua)
            if (spec.gapis) c.setRequestProperty("X-Goog-Api-Format-Version", "2")
            c.setRequestProperty("X-YouTube-Client-Name", spec.id)
            c.setRequestProperty("X-YouTube-Client-Version", spec.version)
            visitor?.let { c.setRequestProperty("X-Goog-Visitor-Id", it) }
            if (spec.useAuth) {
                val a = auth
                if (a != null && a.cookie.isNotEmpty()) {
                    val origin = "https://www.youtube.com"
                    c.setRequestProperty("Cookie", a.cookie)
                    a.authorization(origin)?.let { c.setRequestProperty("Authorization", it) }
                    c.setRequestProperty("Origin", origin)
                    c.setRequestProperty("X-Origin", origin)
                    c.setRequestProperty("X-Goog-AuthUser", "0")
                }
            }
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) {
                lastReason.set("http $code")
                return null
            }
            val root = JSONObject(c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8))
            val status = root.optJSONObject("playabilityStatus")
            if (status?.optString("status") != "OK") {
                lastReason.set("${status?.optString("status")} ${status?.optString("reason")}")
                return null
            }
            return root.optJSONObject("streamingData")
        } finally {
            c.disconnect()
        }
    }

    /** Average bitrate in kbps; the peak `bitrate` stands in when YouTube states no average. */
    private fun kbpsOf(f: JSONObject): Int = (f.optInt("averageBitrate").takeIf { it > 0 } ?: f.optInt("bitrate")) / 1000

    /** Uncapped: the highest bitrate. Capped: the highest that fits, else the lowest there is. */
    private fun pickFormat(audio: List<JSONObject>, maxKbps: Int): JSONObject? {
        if (maxKbps == UNCAPPED) return audio.maxByOrNull { it.optInt("bitrate") }
        return audio.filter { kbpsOf(it) in 1..maxKbps }.maxByOrNull { kbpsOf(it) } ?: audio.minByOrNull { kbpsOf(it) }
    }

    private fun formatOf(f: JSONObject): StreamFormat = StreamFormat(
        codec = codecLabel(f.optString("mimeType")),
        kbps = kbpsOf(f).takeIf { it > 0 },
        sampleRateHz = f.optString("audioSampleRate").toIntOrNull(),
    )

    private fun codecLabel(raw: String): String? {
        val s = raw.lowercase()
        return when {
            s.isBlank() -> null
            "opus" in s -> "OPUS"
            "mp4a" in s || "aac" in s -> "AAC"
            "vorbis" in s -> "VORBIS"
            "flac" in s -> "FLAC"
            "m4a" in s -> "AAC"
            "webm" in s -> "OPUS"
            "mp3" in s || "mpeg" in s -> "MP3"
            else -> s.substringAfter("audio/").substringBefore(';').uppercase().ifEmpty { null }
        }
    }

    private object HttpDownloader : Downloader() {
        override fun execute(request: Request): Response {
            val c = URL(request.url()).openConnection() as HttpURLConnection
            try {
                c.requestMethod = request.httpMethod()
                c.connectTimeout = 15_000
                c.readTimeout = 20_000
                c.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0",
                )
                for ((k, values) in request.headers()) {
                    c.setRequestProperty(k, values.firstOrNull().orEmpty())
                    for (v in values.drop(1)) c.addRequestProperty(k, v)
                }
                StreamResolver.auth?.takeIf { it.cookie.isNotEmpty() && request.url().contains("youtube.com") }?.let {
                    c.setRequestProperty("Cookie", it.cookie)
                }
                request.dataToSend()?.let {
                    c.doOutput = true
                    c.outputStream.use { out -> out.write(it) }
                }
                val code = c.responseCode
                if (code == 429) throw ReCaptchaException("reCaptcha challenge requested", request.url())
                val stream = if (code in 200..399) c.inputStream else c.errorStream
                val body = stream?.use { it.readBytes() }?.toString(Charsets.UTF_8).orEmpty()
                return Response(code, c.responseMessage.orEmpty(), c.headerFields.filterKeys { it != null }, body, c.url.toString())
            } finally {
                c.disconnect()
            }
        }
    }
}
