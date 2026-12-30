package com.dre698.yuki.player.playback

import android.content.Context
import androidx.media3.datasource.cache.ContentMetadata
import com.dre698.yuki.player.YukiApp
import com.dre698.yuki.player.stream.QualityResolver
import com.dre698.yuki.player.stream.StreamFormat
import com.dre698.yuki.player.yt.StreamResolver
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps a song on one link and cache key while it plays, so seeking never looks it up again, and
 * remembers which cache entry holds a song so a fully cached one plays without any lookup.
 */
object StreamPins {
    class Pin(val resolved: StreamResolver.Resolved, val cacheKey: String, val offline: Boolean)

    /** Never contacted: a fully cached song is read from disk only. */
    private const val CACHED_URL = "https://cache.invalid/"

    private val pins = ConcurrentHashMap<String, Pin>()

    private fun index(app: YukiApp) = app.getSharedPreferences("stream_index", Context.MODE_PRIVATE)

    private fun indexKey(app: YukiApp, id: String) = "$id|${QualityResolver.qualityNow(app).key}"

    /** Blocks; runs on the player's loading thread. */
    fun resolve(app: YukiApp, id: String): Pin {
        pins[id]?.let { return it }
        val pin = cached(app, id) ?: lookup(app, id)
        pins[id] = pin
        return pin
    }

    private fun lookup(app: YukiApp, id: String): Pin {
        val r = QualityResolver.resolve(app, id)
        val key = StreamCache.keyOf(id, r)
        val f = r.format
        // A YouTube stand-in for a lossless request is not remembered, so the addons are asked again next time.
        val standIn = f?.source == "YouTube Music" &&
            QualityResolver.qualityNow(app).asksAddons && app.addons.active().isNotEmpty()
        if (f != null && !standIn) {
            val o = JSONObject()
                .put("key", key)
                .put("codec", f.codec)
                .put("kbps", f.kbps)
                .put("rate", f.sampleRateHz)
                .put("depth", f.bitDepth)
                .put("lossless", f.lossless)
                .put("source", f.source)
            index(app).edit().putString(indexKey(app, id), o.toString()).apply()
        }
        return Pin(r, key, false)
    }

    private fun cached(app: YukiApp, id: String): Pin? {
        if (app.settings.streamCacheMb.flow.value <= 0) return null
        val saved = index(app).getString(indexKey(app, id), null) ?: return null
        return runCatching {
            val o = JSONObject(saved)
            val key = o.getString("key")
            val cache = StreamCache.get(app)
            val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
            if (length <= 0 || !cache.isCached(key, 0, length)) return@runCatching null
            val format = StreamFormat(
                codec = if (o.has("codec")) o.getString("codec") else null,
                kbps = if (o.has("kbps")) o.getInt("kbps") else null,
                sampleRateHz = if (o.has("rate")) o.getInt("rate") else null,
                bitDepth = if (o.has("depth")) o.getInt("depth") else null,
                lossless = o.optBoolean("lossless"),
                source = o.getString("source"),
            )
            QualityResolver.note(id, format)
            Pin(StreamResolver.Resolved(CACHED_URL + id, "YukiPlayer", format), key, true)
        }.getOrNull()
    }

    fun isOffline(id: String): Boolean = pins[id]?.offline == true

    /** Drops the pins of songs no longer playing or up next, so they are looked up fresh later. */
    fun retain(ids: Set<String>) {
        pins.keys.retainAll(ids)
    }

    fun forget(app: YukiApp, id: String) {
        pins.remove(id)
        index(app).edit().remove(indexKey(app, id)).apply()
    }
}
