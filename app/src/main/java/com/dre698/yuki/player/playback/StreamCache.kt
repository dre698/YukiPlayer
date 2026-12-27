package com.dre698.yuki.player.playback

import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import com.dre698.yuki.player.YukiApp
import com.dre698.yuki.player.yt.StreamResolver
import java.io.File
import java.util.TreeSet

/** Disk cache of streamed songs, so a replayed song is not downloaded again. */
object StreamCache {
    private var cache: SimpleCache? = null
    private var evictor: Evictor? = null

    @Synchronized
    fun get(app: YukiApp): SimpleCache = cache ?: run {
        val e = Evictor { app.settings.streamCacheMb.flow.value * 1024L * 1024L }
        evictor = e
        SimpleCache(File(app.cacheDir, "stream"), e, StandaloneDatabaseProvider(app)).also { cache = it }
    }

    /**
     * Names the bytes by the exact rendition, not only the song: the same song can resolve to another
     * codec or source next time, and mixing two files would corrupt playback.
     */
    fun keyOf(videoId: String, r: StreamResolver.Resolved): String {
        val uri = Uri.parse(r.url)
        val itag = uri.getQueryParameter("itag")
        if (itag != null) return "$videoId|$itag|${uri.getQueryParameter("clen")}"
        val f = r.format
        return "$videoId|${f?.source}|${f?.codec}|${f?.kbps}|${f?.lossless}"
    }

    fun size(app: YukiApp): Long = get(app).cacheSpace

    fun clear(app: YukiApp) {
        val c = get(app)
        c.keys.toList().forEach { c.removeResource(it) }
    }

    /** Applies a lowered limit right away. */
    fun trim(app: YukiApp) {
        val c = get(app)
        synchronized(c) { evictor?.evict(c, 0L) }
    }

    /** Least recently used eviction with a limit that can change while the cache is open. */
    private class Evictor(private val maxBytes: () -> Long) : CacheEvictor {
        private val spans = TreeSet<CacheSpan> { a, b ->
            if (a.lastTouchTimestamp != b.lastTouchTimestamp) a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
            else a.compareTo(b)
        }
        private var total = 0L

        override fun requiresCacheSpanTouches() = true
        override fun onCacheInitialized() = Unit

        override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
            if (length > 0) evict(cache, length)
        }

        override fun onSpanAdded(cache: Cache, span: CacheSpan) {
            spans.add(span)
            total += span.length
            evict(cache, 0L)
        }

        override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
            if (spans.remove(span)) total -= span.length
        }

        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
            onSpanRemoved(cache, oldSpan)
            onSpanAdded(cache, newSpan)
        }

        fun evict(cache: Cache, incoming: Long) {
            while (total + incoming > maxBytes() && spans.isNotEmpty()) cache.removeSpan(spans.first())
        }
    }
}
