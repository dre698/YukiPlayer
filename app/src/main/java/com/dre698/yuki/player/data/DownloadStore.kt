package com.dre698.yuki.player.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What a downloaded file is, as YouTube Music described it; the file itself carries no tags. */
class DownloadMeta(
    val videoId: String,
    val mediaId: Long,
    val title: String,
    val artist: String,
    val artists: List<String>,
    val album: String,
    val artUrl: String?,
    val durationMs: Long,
    /** Position on the album; 0 when unknown. The file itself has no tag for it. */
    val track: Int = 0,
)

/** Songs saved to Music/Yuki Player, keyed by their MediaStore id, so the library can show real tags and covers. */
class DownloadStore(context: Context) {
    private val file = File(context.filesDir, "downloads.json")
    private val byMedia = LinkedHashMap<Long, DownloadMeta>()

    init {
        runCatching {
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val a = o.optJSONArray("artists")
                val artist = o.optString("artist")
                val m = DownloadMeta(
                    videoId = o.getString("v"),
                    mediaId = o.getLong("m"),
                    title = o.getString("t"),
                    artist = artist,
                    artists = if (a != null) List(a.length()) { a.getString(it) } else listOf(artist),
                    album = o.optString("al"),
                    artUrl = o.optString("u").ifEmpty { null },
                    durationMs = o.optLong("d"),
                    track = o.optInt("n"),
                )
                byMedia[m.mediaId] = m
            }
        }
    }

    @Synchronized fun meta(mediaId: Long): DownloadMeta? = byMedia[mediaId]

    @Synchronized fun byVideo(videoId: String): DownloadMeta? = byMedia.values.firstOrNull { it.videoId == videoId }

    @Synchronized fun ids(): List<Long> = byMedia.keys.toList()

    @Synchronized fun all(): List<DownloadMeta> = byMedia.values.toList()

    @Synchronized fun add(m: DownloadMeta) {
        byMedia[m.mediaId] = m
        save()
    }

    @Synchronized fun remove(mediaId: Long) {
        if (byMedia.remove(mediaId) != null) save()
    }

    private fun save() {
        val arr = JSONArray()
        for (m in byMedia.values) {
            arr.put(
                JSONObject()
                    .put("v", m.videoId).put("m", m.mediaId).put("t", m.title).put("artist", m.artist)
                    .put("artists", JSONArray(m.artists)).put("al", m.album).put("u", m.artUrl.orEmpty()).put("d", m.durationMs).put("n", m.track),
            )
        }
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) tmp.delete()
        }
    }
}
