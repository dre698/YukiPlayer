package com.dre698.yuki.player.playback

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import com.dre698.yuki.player.stream.QualityResolver
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * Skips the parts of a streamed video that SponsorBlock users marked as not being music. Only the first four
 * characters of the video id's hash are sent. Used from the main thread.
 */
class SponsorBlock(private val scope: CoroutineScope) {
    /** [videoMs] is the length of the video the times were marked on; 0 when unknown. */
    private class Segment(val startMs: Long, val endMs: Long, val videoMs: Long)

    private val segments = HashMap<String, List<Segment>>()
    private val loading = HashSet<String>()
    private val failedAt = HashMap<String, Long>()

    /** Jumps over the marked part the playing position is in, if any. */
    fun tick(player: Player) {
        if (!player.isPlaying) return
        val uri = player.currentMediaItem?.localConfiguration?.uri?.takeIf { it.scheme == "ytm" } ?: return
        val id = uri.lastPathSegment ?: return
        // Addon audio can be another edit of the song, where these times do not fit.
        if (QualityResolver.formatOf(id)?.source != "YouTube Music") return
        val list = segments[id] ?: return load(id)
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: return
        val position = player.currentPosition
        val hit = list.firstOrNull {
            position >= it.startMs && position < it.endMs - MIN_LEFT_MS &&
                (it.videoMs <= 0 || abs(it.videoMs - duration) <= DURATION_SLACK_MS)
        } ?: return
        if (hit.endMs >= duration - END_SLACK_MS && player.hasNextMediaItem()) player.seekToNextMediaItem()
        else player.seekTo(hit.endMs.coerceAtMost(duration))
    }

    private fun load(id: String) {
        val failed = failedAt[id]
        if (failed != null && System.currentTimeMillis() - failed < RETRY_MS) return
        if (!loading.add(id)) return
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { fetch(id) } }
                .onSuccess { segments[id] = it }
                .onFailure {
                    failedAt[id] = System.currentTimeMillis()
                    Log.w("SponsorBlock", "lookup failed: ${it.message}")
                }
            loading.remove(id)
        }
    }

    private fun fetch(id: String): List<Segment> {
        val hash = MessageDigest.getInstance("SHA-256").digest(id.toByteArray())
            .take(2).joinToString("") { "%02x".format(it) }
        val c = URL("$API$hash?category=$CATEGORY&actionType=skip").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = TIMEOUT_MS
            c.readTimeout = TIMEOUT_MS
            // 404 means nothing is marked for any video with this hash prefix.
            if (c.responseCode == HttpURLConnection.HTTP_NOT_FOUND) return emptyList()
            if (c.responseCode != HttpURLConnection.HTTP_OK) throw java.io.IOException("HTTP ${c.responseCode}")
            val videos = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
            for (i in 0 until videos.length()) {
                val video = videos.getJSONObject(i)
                if (video.optString("videoID") != id) continue
                val rows = video.getJSONArray("segments")
                return (0 until rows.length()).mapNotNull { n ->
                    val row = rows.getJSONObject(n)
                    if (row.optString("category") != CATEGORY) return@mapNotNull null
                    val times = row.getJSONArray("segment")
                    Segment(
                        (times.getDouble(0) * 1000).toLong(),
                        (times.getDouble(1) * 1000).toLong(),
                        (row.optDouble("videoDuration", 0.0) * 1000).toLong(),
                    )
                }
            }
            return emptyList()
        } finally {
            c.disconnect()
        }
    }

    private companion object {
        const val API = "https://sponsor.ajay.app/api/skipSegments/"
        const val CATEGORY = "music_offtopic"
        const val TIMEOUT_MS = 8_000
        const val RETRY_MS = 60_000L
        const val MIN_LEFT_MS = 500L
        const val END_SLACK_MS = 1_000L
        const val DURATION_SLACK_MS = 3_000L
    }
}
