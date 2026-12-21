package com.dre698.yuki.player.stream

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** The addon has no such track. A miss, not a fault. */
class AddonNotFound : IOException("not found")

/** What an addon says it is. Only the `quality` setting is read; other declared settings go back as their defaults. */
class AddonManifest(
    val name: String,
    val version: String,
    val resources: List<String>,
    val settings: List<Setting>,
) {
    class Setting(val key: String, val default: String?, val options: List<Option>)
    class Option(val value: String, val label: String)

    /** The renditions the listener can choose between; empty when there is nothing to choose. */
    val qualityOptions: List<Option>
        get() = settings.firstOrNull { it.key == "quality" }?.options.orEmpty().distinctBy { it.value }.takeIf { it.size > 1 }.orEmpty()

    /** Only `search` is required, and only when the addon declares anything at all. */
    val isPlayable: Boolean get() = resources.isEmpty() || resources.any { it.equals("search", ignoreCase = true) }
}

class AddonTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int?,
    val format: String,
    val audioQuality: String,
    val streamUrl: String?,
    private val modes: String,
) {
    /** The immersive mix is published as its own row by some catalogues; it is not lossless stereo. */
    val isAtmos: Boolean get() = ATMOS.containsMatchIn("$audioQuality $modes $format")
    val isHiRes: Boolean get() = HI_RES.containsMatchIn("$audioQuality $format")
    val looksLossless: Boolean get() = format.lowercase() in LOSSLESS_WORDS || LOSSLESS_TEXT.containsMatchIn(audioQuality)

    private companion object {
        val ATMOS = Regex("atmos|dolby|eac3[_-]?joc|ec-?3", RegexOption.IGNORE_CASE)
        val HI_RES = Regex("hi[-_ ]?res|24[-_ ]?bit", RegexOption.IGNORE_CASE)
        val LOSSLESS_WORDS = setOf("flac", "alac", "wav", "aiff")
        val LOSSLESS_TEXT = Regex("lossless|flac|hi[-_ ]?res", RegexOption.IGNORE_CASE)
    }
}

/** What is on the end of /stream/{id}. */
class AddonStreamAnswer(
    val url: String,
    val format: StreamFormat,
    /** hls or dash: a manifest this player cannot open, so the stream is refused. */
    val transport: String?,
    val encrypted: Boolean,
    val error: String?,
)

/** Talks to one addon over plain HTTP. Nothing the addon sends is ever executed. */
class AddonClient(private val config: AddonConfig) {

    private val base: String = normalizeBase(config.url)

    fun manifest(): AddonManifest {
        manifests[base]?.takeIf { System.currentTimeMillis() - it.second < MANIFEST_TTL_MS }?.let { return it.first }
        val o = JSONObject(get("$base/manifest.json"))
        val settings = o.optJSONArray("settings").objects().map { s ->
            AddonManifest.Setting(
                key = s.str("key"),
                default = s.scalar("default"),
                options = s.optJSONArray("options").objects().mapNotNull { opt ->
                    val value = opt.scalar("value") ?: return@mapNotNull null
                    AddonManifest.Option(value, opt.scalar("label") ?: value)
                },
            )
        }
        val resources = o.optJSONArray("resources")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
        val m = AddonManifest(o.str("name").ifEmpty { o.str("id") }, o.str("version"), resources, settings)
        manifests[base] = m to System.currentTimeMillis()
        return m
    }

    /** Null when the address answers like an addon (a manifest, or failing that a search returning tracks), else why not. */
    fun probe(): String? {
        runCatching { manifest() }.getOrNull()?.let { return if (it.isPlayable) null else "The addon does not offer search" }
        return runCatching {
            JSONObject(get(endpoint(listOf("search"), settingsFor(null) + ("q" to "music")))).has("tracks")
        }.fold(
            onSuccess = { if (it) null else "That is not an addon" },
            onFailure = { it.message ?: "Could not reach the addon" },
        )
    }

    fun search(query: String, title: String, artist: String): List<AddonTrack> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val params = settingsFor(manifestOrNull()) +
            listOf("title" to title.trim(), "artist" to artist.trim()).filter { it.second.isNotEmpty() } +
            ("q" to q)
        val o = JSONObject(get(endpoint(listOf("search"), params)))
        return o.optJSONArray("tracks").objects().mapNotNull { t ->
            val id = t.scalar("id") ?: return@mapNotNull null
            AddonTrack(
                id = id,
                title = t.str("title"),
                artist = t.str("artist"),
                album = t.str("album"),
                durationSec = t.optDouble("duration", 0.0).takeIf { it > 0 }?.toInt(),
                format = t.str("format"),
                audioQuality = t.str("audioQuality"),
                streamUrl = t.str("streamURL").ifEmpty { null },
                modes = listOf(t.str("audioMode"), t.optJSONArray("audioModes")?.let { a -> List(a.length()) { a.optString(it) }.joinToString(" ") }.orEmpty(), if (t.optBoolean("atmos")) "atmos" else "")
                    .joinToString(" "),
            )
        }
    }

    /** The stream of one of this addon's own track ids. Throws [AddonNotFound] on a 404. */
    fun stream(trackId: String): AddonStreamAnswer {
        val o = JSONObject(get(endpoint(listOf("stream", trackId), settingsFor(manifestOrNull()))))
        val text = listOf("quality", "streamQuality", "audioQuality", "format").joinToString(" ") { o.str(it) }
        val codec = (o.str("codec").ifEmpty { o.str("fileCodec") }).lowercase().ifEmpty { null }
        val container = (o.str("container").ifEmpty { o.str("containerFormat") }).lowercase().ifEmpty { null }
        val stated = codec ?: container ?: o.str("format").lowercase().ifEmpty { null }
        val transport = listOf(o.str("manifest"), o.str("mediaType"), o.str("format")).firstOrNull { it.isNotBlank() }
            ?.lowercase()
            ?.let {
                when (it) {
                    "hls", "m3u8", "application/x-mpegurl", "application/vnd.apple.mpegurl" -> "hls"
                    "dash", "mpd", "application/dash+xml" -> "dash"
                    else -> null
                }
            }
        val url = o.str("url")
        val name = codecName(stated) ?: codecFromUrl(url) ?: if (FLAC_TEXT.containsMatchIn(text)) "FLAC" else null
        val rate = o.optDouble("sampleRate", 0.0).takeIf { it > 0 }?.let { if (it < 1000) (it * 1000).toInt() else it.toInt() }
            ?: KHZ.find(text)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 }?.let { (it * 1000).toInt() }
        val depth = o.optDouble("bitDepth", 0.0).takeIf { it > 0 }?.toInt()
            ?: BITS.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 8..32 }
        val kbps = o.optDouble("bitrate", 0.0).takeIf { it > 0 }?.let { if (it > 3000) (it / 1000).toInt() else it.toInt() }
            ?: KBPS.find(text)?.groupValues?.get(1)?.toIntOrNull()
        val flag: Any? = o.opt("encrypted")
        val encrypted = if (flag == null || flag == JSONObject.NULL) {
            false
        } else if (flag is Boolean) {
            flag
        } else {
            flag.toString().let { it.isNotBlank() && !it.equals("false", true) && !it.equals("none", true) }
        }
        return AddonStreamAnswer(
            url = url,
            format = StreamFormat(
                codec = name,
                kbps = kbps,
                sampleRateHz = rate,
                bitDepth = depth,
                lossless = name != null && name in LOSSLESS_CODECS,
                source = config.name.ifBlank { hostOf(config.url) },
            ),
            transport = transport,
            encrypted = encrypted,
            error = o.str("error").ifEmpty { null },
        )
    }

    // ---- request parameters ------------------------------------------------------------

    private fun manifestOrNull(): AddonManifest? = runCatching { manifest() }.getOrNull()

    /**
     * The query parameters that travel with every request: the addon's own declared defaults, then `quality`
     * set to the best rendition. The value comes from the addon's own list: a `quality` select of
     * high|normal|low understands nothing called LOSSLESS, and sending it there lands on the addon's fallback.
     */
    private fun settingsFor(manifest: AddonManifest?): Map<String, String> {
        val params = LinkedHashMap<String, String>()
        manifest?.settings.orEmpty().forEach { s -> if (s.key.isNotBlank()) s.default?.let { params[s.key] = it } }
        val options = manifest?.settings?.firstOrNull { it.key == "quality" }?.options.orEmpty().map { it.value }
        params["quality"] = when {
            manifest == null -> config.quality ?: "LOSSLESS"
            else -> config.quality?.takeIf { it in options } ?: options.firstOrNull() ?: "LOSSLESS"
        }
        return params
    }

    private fun endpoint(segments: List<String>, params: Map<String, String>): String {
        val path = segments.joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val query = params.entries.joinToString("&") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        return "$base/$path" + if (query.isEmpty()) "" else "?$query"
    }

    // ---- transport ------------------------------------------------------------------------

    private fun get(url: String): String {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            val c = URL(current).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8_000
                c.readTimeout = 15_000
                c.instanceFollowRedirects = false
                c.setRequestProperty("Accept", "application/json")
                c.setRequestProperty("User-Agent", USER_AGENT)
                val code = c.responseCode
                when {
                    code in 300..399 -> {
                        val location = c.getHeaderField("Location") ?: throw IOException("redirect without a location")
                        current = URL(URL(current), location).toString()
                    }
                    code == 404 -> throw AddonNotFound()
                    code == 401 || code == 403 -> throw IOException("The addon refused the request (HTTP $code). Addons that only serve one specific app are not supported.")
                    code !in 200..299 -> throw IOException("HTTP $code")
                    else -> return c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
                }
            } finally {
                c.disconnect()
            }
        }
        throw IOException("too many redirects")
    }

    companion object {
        private const val MANIFEST_TTL_MS = 10 * 60 * 1000L
        private const val MAX_REDIRECTS = 3
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
        private val manifests = ConcurrentHashMap<String, Pair<AddonManifest, Long>>()
        private val KBPS = Regex("""(\d{2,4})\s*kbps""", RegexOption.IGNORE_CASE)
        private val KHZ = Regex("""([\d.]+)\s*kHz""", RegexOption.IGNORE_CASE)
        private val BITS = Regex("""(\d{1,2})\s*-?\s*bit""", RegexOption.IGNORE_CASE)
        private val FLAC_TEXT = Regex("flac", RegexOption.IGNORE_CASE)
        private val LOSSLESS_CODECS = setOf("FLAC", "ALAC", "WAV", "AIFF")

        fun clearCache() = manifests.clear()

        /** The address as people copy it: with or without /manifest.json, with or without a trailing slash. */
        fun normalizeBase(raw: String): String {
            var s = raw.trim()
            if (!s.contains("://")) s = "https://$s"
            s = s.removeSuffix("/")
            if (s.endsWith("/manifest.json", ignoreCase = true)) s = s.dropLast("/manifest.json".length)
            return s.removeSuffix("/")
        }

        /** Host only, so a token in the path never shows on screen or in a log. */
        fun hostOf(url: String): String = runCatching { URL(normalizeBase(url)).host }.getOrDefault(url)

        private fun codecName(stated: String?): String? = when (stated?.lowercase()) {
            null, "" -> null
            "flac" -> "FLAC"
            "alac" -> "ALAC"
            "wav", "wave" -> "WAV"
            "aiff" -> "AIFF"
            "mp3", "mpeg" -> "MP3"
            "aac", "m4a", "mp4", "mp4a" -> "AAC"
            "opus" -> "OPUS"
            "ogg", "vorbis" -> "VORBIS"
            else -> null
        }

        private fun codecFromUrl(url: String): String? =
            codecName(url.substringBefore('?').substringAfterLast('.', "").lowercase().takeIf { it.length in 2..5 })
    }
}

private fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")

/** A scalar as the text that would go in a query parameter: `320` stays `320`. Null for null, arrays and objects. */
private fun JSONObject.scalar(key: String): String? {
    if (isNull(key)) return null
    val v: Any? = opt(key)
    if (v is String) return v.ifBlank { null }
    return if (v is Number || v is Boolean) v.toString().removeSuffix(".0") else null
}

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
