package com.dre698.yuki.player.playback

import android.content.Context
import android.net.Uri
import com.kyant.taglib.TagLib
import kotlin.math.min
import kotlin.math.pow

/**
 * Reads the ReplayGain tags of a song and turns them into a linear gain.
 *
 * Understands REPLAYGAIN_TRACK_GAIN / REPLAYGAIN_ALBUM_GAIN (and their peaks), and the R128 gains of Opus files.
 * Tags are read once per song and kept in a small LRU cache, so skipping back and forth costs nothing.
 */
class ReplayGainReader(private val context: Context) {

    class Gains(val trackDb: Float?, val albumDb: Float?, val trackPeak: Float?, val albumPeak: Float?) {
        companion object {
            val NONE = Gains(null, null, null, null)
        }
    }

    private val cache = object : LinkedHashMap<String, Gains>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Gains>) = size > 300
    }

    /** The gains if this song was read before, without touching the file. */
    fun cached(uri: Uri): Gains? = synchronized(cache) { cache[uri.toString()] }

    /** Reads the file's tags (blocking, call off the main thread). Songs without tags, and streams, give [Gains.NONE]. */
    fun read(uri: Uri): Gains {
        cached(uri)?.let { return it }
        val gains = if (uri.scheme == "content" || uri.scheme == "file") load(uri) else Gains.NONE
        synchronized(cache) { cache[uri.toString()] = gains }
        return gains
    }

    private fun load(uri: Uri): Gains = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
            val raw = TagLib.getMetadata(fd.dup().detachFd(), readPictures = false)?.propertyMap
            if (raw == null) Gains.NONE else {
                val map = raw.entries.associate { it.key.uppercase() to it.value }
                fun first(key: String) = map[key]?.firstOrNull()
                Gains(
                    trackDb = gainOf(first("REPLAYGAIN_TRACK_GAIN"), first("R128_TRACK_GAIN")),
                    albumDb = gainOf(first("REPLAYGAIN_ALBUM_GAIN"), first("R128_ALBUM_GAIN")),
                    trackPeak = number(first("REPLAYGAIN_TRACK_PEAK")),
                    albumPeak = number(first("REPLAYGAIN_ALBUM_PEAK")),
                )
            }
        } ?: Gains.NONE
    } catch (e: Exception) {
        Gains.NONE
    }

    /** "-6.54 dB" is dB; an R128 gain is Q7.8 against -23 LUFS, which is 5 dB below the ReplayGain reference. */
    private fun gainOf(replayGain: String?, r128: String?): Float? {
        number(replayGain?.replace("dB", "", ignoreCase = true))?.let { return it }
        return r128?.trim()?.toIntOrNull()?.let { it / 256f + 5f }
    }

    private fun number(text: String?): Float? = text?.trim()?.toFloatOrNull()

    /**
     * The linear gain for a song: track gain (album gain as the fallback) in track mode, the other way round in
     * album mode. A boost is capped so the song's own peak does not clip; without a peak tag there is no boost.
     */
    fun linear(gains: Gains, album: Boolean): Float {
        val useAlbum = if (album) gains.albumDb != null else gains.trackDb == null
        val db = (if (useAlbum) gains.albumDb else gains.trackDb) ?: return 1f
        val peak = if (useAlbum) gains.albumPeak else gains.trackPeak
        val gain = 10f.pow(db / 20f).coerceAtLeast(MIN_GAIN)
        if (gain <= 1f) return gain
        val room = if (peak != null && peak > 0f) maxOf(1f / peak, 1f) else 1f
        return min(gain, room)
    }

    private companion object {
        /** About -30 dB; a broken tag should not mute a song. */
        const val MIN_GAIN = 0.03f
    }
}
