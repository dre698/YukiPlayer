package com.dre698.yuki.player.yt

import android.util.Log
import org.json.JSONObject
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Test only, plays nothing: asks the Safari web client for an HLS stream and logs how far it gets
 * (manifest, playlist, first segment), to see whether HLS is usable before the player is built around it.
 */
internal object HlsProbe {
    private const val TAG = "YukiHls"
    private const val ORIGIN = "https://www.youtube.com"
    private const val UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 " +
        "(KHTML, like Gecko) Version/15.5 Safari/605.1.15,gzip(gfe)"

    private val done = ConcurrentHashMap.newKeySet<String>()
    private val worker = Executors.newSingleThreadExecutor()

    fun run(videoId: String) {
        if (!done.add(videoId)) return
        worker.execute {
            runCatching { probe(videoId) }.onFailure { Log.w(TAG, "$videoId: $it") }
        }
    }

    private fun probe(videoId: String) {
        StreamResolver.init()
        val page = request(ORIGIN)
        val version = Regex("\"INNERTUBE_CLIENT_VERSION\":\"([^\"]+)\"").find(page.second)?.groupValues?.get(1)
            ?: run {
                Log.w(TAG, "$videoId: no client version, page http ${page.first}")
                return
            }
        val visitor = Regex("\"VISITOR_DATA\":\"([^\"]+)\"").find(page.second)?.groupValues?.get(1)

        val client = JSONObject()
            .put("clientName", "WEB")
            .put("clientVersion", version)
            .put("userAgent", UA)
            .put("hl", "en")
            .put("gl", "US")
        visitor?.let { client.put("visitorData", it) }
        val timestamp = YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId)
        val body = JSONObject()
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
            .put("context", JSONObject().put("client", client))
            .put("playbackContext", JSONObject().put("contentPlaybackContext", JSONObject().put("signatureTimestamp", timestamp)))
        val headers = mutableMapOf(
            "Content-Type" to "application/json",
            "Origin" to ORIGIN,
            "X-YouTube-Client-Name" to "1",
            "X-YouTube-Client-Version" to version,
        )
        visitor?.let { headers["X-Goog-Visitor-Id"] = it }
        val answer = request("$ORIGIN/youtubei/v1/player?prettyPrint=false", headers, body.toString())
        if (answer.first != 200) {
            Log.w(TAG, "$videoId: player http ${answer.first}")
            return
        }
        val root = JSONObject(answer.second)
        val status = root.optJSONObject("playabilityStatus")
        var manifest = root.optJSONObject("streamingData")?.optString("hlsManifestUrl").orEmpty()
        Log.i(TAG, "$videoId: ${status?.optString("status")} ${status?.optString("reason")}, hls=${manifest.isNotEmpty()}")
        if (manifest.isEmpty()) return

        Regex("/n/([^/]+)/").find(manifest)?.groupValues?.get(1)?.let { n ->
            runCatching {
                val solved = YoutubeJavaScriptPlayerManager
                    .getUrlWithThrottlingParameterDeobfuscated(videoId, "$ORIGIN/videoplayback?n=$n")
                    .substringAfter("n=").substringBefore('&')
                manifest = manifest.replace("/n/$n/", "/n/$solved/")
                Log.i(TAG, "$videoId: n solved=${solved != n}")
            }.onFailure { Log.w(TAG, "$videoId: n not solved: $it") }
        }

        val master = request(manifest)
        Log.i(TAG, "$videoId: manifest http ${master.first}")
        val playlist = firstLink(manifest, master.second) ?: return
        val media = request(playlist)
        Log.i(TAG, "$videoId: playlist http ${media.first}")
        val segment = firstLink(playlist, media.second) ?: return
        Log.i(TAG, "$videoId: segment http ${request(segment, readBody = false).first}")
    }

    private fun firstLink(base: String, text: String): String? =
        text.lineSequence().firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.let { URL(URL(base), it.trim()).toString() }

    /** Status code and, for a successful request with [readBody], the text. */
    private fun request(
        url: String,
        headers: Map<String, String> = emptyMap(),
        post: String? = null,
        readBody: Boolean = true,
    ): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", UA)
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            // The account goes to youtube.com only, never to the video servers.
            val auth = StreamResolver.auth
            if (url.startsWith(ORIGIN) && auth != null && auth.cookie.isNotEmpty()) {
                c.setRequestProperty("Cookie", auth.cookie)
                auth.authorization(ORIGIN)?.let { c.setRequestProperty("Authorization", it) }
                c.setRequestProperty("X-Origin", ORIGIN)
                c.setRequestProperty("X-Goog-AuthUser", "0")
            }
            if (post != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.outputStream.use { it.write(post.toByteArray()) }
            }
            val code = c.responseCode
            val text = if (readBody && code in 200..299) c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8) else ""
            return code to text
        } finally {
            c.disconnect()
        }
    }
}
