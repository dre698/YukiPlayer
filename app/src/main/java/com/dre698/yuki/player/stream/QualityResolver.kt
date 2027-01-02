package com.dre698.yuki.player.stream

import android.net.ConnectivityManager
import android.os.SystemClock
import android.util.Log
import com.dre698.yuki.player.YukiApp
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.yt.StreamResolver
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Chooses where a streamed song comes from, by the audio quality in force on the connection in hand:
 * below Lossless it is YouTube Music (Low caps the Opus bitrate); at Lossless the user's addons are asked
 * first and YouTube Music answers when none of them has the song.
 */
object QualityResolver {
    private const val TAG = "QualityResolver"
    private const val GOOD_TTL_MS = 20L * 60 * 1000

    /** A fallback is asked again sooner: a slow or briefly down addon is the usual reason for one. */
    private const val FALLBACK_TTL_MS = 3L * 60 * 1000
    private const val ADDON_BUDGET_MS = 20_000L
    private const val MAX_STREAM_TRIES = 3

    /** A lossy addon rendition only beats YouTube's ~160 kbps Opus from here up. */
    private const val MIN_LOSSY_KBPS = 256

    private class Entry(val resolved: StreamResolver.Resolved, val at: Long, val ttl: Long)

    private val cache = ConcurrentHashMap<String, Entry>()
    private val locks = ConcurrentHashMap<String, Any>()
    private val lastFormat = ConcurrentHashMap<String, StreamFormat>()
    private val prefetcher = Executors.newFixedThreadPool(2)

    /** The quality for a stream started right now: the mobile-data setting on a metered connection, else Wi-Fi's. */
    fun qualityNow(app: YukiApp): AudioQuality {
        val s = app.settings
        val metered = runCatching { app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered }.getOrDefault(false)
        return if (metered) {
            AudioQuality.fromKey(s.qualityCellular.flow.value, AudioQuality.MEDIUM)
        } else {
            AudioQuality.fromKey(s.qualityWifi.flow.value, AudioQuality.LOSSLESS)
        }
    }

    /** What [videoId] last resolved to, for the info chip under the seek bar. */
    fun formatOf(videoId: String): StreamFormat? = lastFormat[videoId]

    fun clearCache() = cache.clear()

    /** Records the format of a stream that was served without a lookup. */
    fun note(videoId: String, format: StreamFormat) {
        lastFormat[videoId] = format
    }

    /** Resolves in the background so the stream is ready when the song is reached. Errors are ignored. */
    fun prefetch(app: YukiApp, videoId: String) {
        val key = "$videoId|${qualityNow(app).key}"
        if (fresh(key) != null) return
        prefetcher.execute { runCatching { resolve(app, videoId) } }
    }

    /** Blocks while looking up; runs on the player's loading thread. One lookup per song and quality at a time. */
    fun resolve(app: YukiApp, videoId: String): StreamResolver.Resolved {
        val quality = qualityNow(app)
        val key = "$videoId|${quality.key}"
        fresh(key)?.let { return remember(videoId, it) }
        synchronized(locks.getOrPut(key) { Any() }) {
            fresh(key)?.let { return remember(videoId, it) }
            val start = SystemClock.elapsedRealtime()
            val fromAddon = if (quality.asksAddons) fromAddons(app, videoId) else null
            val addonDone = SystemClock.elapsedRealtime()
            val resolved = fromAddon ?: StreamResolver.resolve(videoId, quality.maxKbps)
            Log.i(
                "YukiTiming",
                "$videoId link (${quality.key}): addons ${addonDone - start} ms (found=${fromAddon != null}), " +
                    "youtube ${SystemClock.elapsedRealtime() - addonDone} ms",
            )
            val ttl = if (fromAddon != null || !quality.asksAddons) GOOD_TTL_MS else FALLBACK_TTL_MS
            cache[key] = Entry(resolved, SystemClock.elapsedRealtime(), ttl)
            return remember(videoId, resolved)
        }
    }

    private fun fresh(key: String): StreamResolver.Resolved? =
        cache[key]?.takeIf { SystemClock.elapsedRealtime() - it.at < it.ttl }?.resolved

    private fun remember(videoId: String, r: StreamResolver.Resolved): StreamResolver.Resolved {
        r.format?.let { lastFormat[videoId] = it }
        return r
    }

    // ---- addons ------------------------------------------------------------------------------

    private fun fromAddons(app: YukiApp, videoId: String): StreamResolver.Resolved? {
        val song = app.yt.remote.byVideo(videoId) ?: return null
        val addons = app.addons.active()
        if (addons.isEmpty()) return null
        val deadline = SystemClock.elapsedRealtime() + ADDON_BUDGET_MS
        for (cfg in addons) {
            if (SystemClock.elapsedRealtime() >= deadline) break
            val found = runCatching { fromAddon(cfg, song, deadline) }
                .onFailure { Log.w(TAG, "${AddonClient.hostOf(cfg.url)}: ${it.message}") }
                .getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun fromAddon(cfg: AddonConfig, song: Song, deadline: Long): StreamResolver.Resolved? {
        val client = AddonClient(cfg)
        val artists = song.artists.ifEmpty { listOf(song.artist) }
        val durationSec = (song.durationMs / 1000).toInt().takeIf { it > 0 }
        val candidates = LinkedHashMap<String, AddonTrack>()
        for (query in listOf("${artists.first()} ${song.title}".trim(), song.title).distinct()) {
            if (SystemClock.elapsedRealtime() >= deadline) break
            val rows = client.search(query, song.title, artists.first())
            TrackMatcher.rank(rows, song.title, artists, durationSec).forEach { candidates.putIfAbsent(it.id, it) }
            if (candidates.isNotEmpty()) break
        }
        for (row in candidates.values.take(MAX_STREAM_TRIES)) {
            if (SystemClock.elapsedRealtime() >= deadline) break
            streamOf(client, cfg, row, durationSec ?: row.durationSec)?.let { return it }
        }
        return null
    }

    private fun streamOf(client: AddonClient, cfg: AddonConfig, row: AddonTrack, durationSec: Int?): StreamResolver.Resolved? {
        val sourceName = cfg.name.ifBlank { AddonClient.hostOf(cfg.url) }
        val answer = try {
            client.stream(row.id)
        } catch (e: AddonNotFound) {
            null
        }
        val url: String
        var format: StreamFormat
        if (answer != null && answer.url.isNotBlank()) {
            if (answer.encrypted) {
                Log.w(TAG, "$sourceName: ${row.id} is encrypted")
                return null
            }
            if (answer.transport != null) {
                Log.w(TAG, "$sourceName: ${row.id} is a ${answer.transport} manifest, which this player cannot open")
                return null
            }
            url = answer.url
            format = answer.format
        } else {
            if (answer?.error != null) Log.w(TAG, "$sourceName: no stream for ${row.id}: ${answer.error}")
            // A search row may carry its own link.
            url = row.streamUrl ?: return null
            format = StreamFormat(source = sourceName)
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null

        // The row only decides when the stream names no codec of its own; a stream that says AAC is not lossless
        // because the row it came from was filed under a lossless tier.
        val lossless = if (format.codec != null) format.lossless else row.looksLossless
        format = format.copy(
            codec = format.codec ?: row.format.uppercase().ifEmpty { null },
            lossless = lossless,
        )
        if (!lossless && (format.kbps ?: 0) < MIN_LOSSY_KBPS) {
            Log.d(TAG, "$sourceName: ${row.id} is not lossless and not above $MIN_LOSSY_KBPS kbps; keeping YouTube")
            return null
        }

        val opened = probe(url)
        if (!opened.ok) {
            Log.w(TAG, "$sourceName: the stream of ${row.id} does not open")
            return null
        }
        // A lossless file declares its bitrate rarely or nominally: file size over length is what it really costs.
        val measured = opened.length?.let { len -> durationSec?.takeIf { it > 0 }?.let { (len * 8 / 1000 / it).toInt() } }
            ?.takeIf { it in 100..20_000 }
        format = format.copy(kbps = if (lossless) measured ?: format.kbps else format.kbps ?: measured)
        return StreamResolver.Resolved(url, AddonClient.USER_AGENT, format)
    }

    private class Probe(val ok: Boolean, val length: Long?)

    /** Asks for one byte, which both proves the link opens and, through Content-Range, gives the file size. */
    private fun probe(url: String): Probe = try {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 8_000
            c.setRequestProperty("User-Agent", AddonClient.USER_AGENT)
            c.setRequestProperty("Accept-Encoding", "identity")
            c.setRequestProperty("Range", "bytes=0-0")
            val code = c.responseCode
            val total = c.getHeaderField("Content-Range")?.substringAfter('/', "")?.toLongOrNull()
                ?: if (code == 200) c.contentLengthLong.takeIf { it > 0 } else null
            Probe(code in 200..299, total)
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        Probe(false, null)
    }
}
