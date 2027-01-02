package com.dre698.yuki.player.yt

import android.content.Context
import android.net.Uri
import com.dre698.yuki.player.data.Song
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Negative, stable id derived from the video id, so remote songs fit the Long ids used everywhere else. */
fun ytId(videoId: String): Long {
    val d = MessageDigest.getInstance("MD5").digest(videoId.toByteArray())
    var v = 0L
    for (i in 0 until 7) v = (v shl 8) or (d[i].toLong() and 0xFF)
    return -(v + 1)
}

fun remoteSong(videoId: String, title: String, artists: List<String>, album: String, durationMs: Long, artUrl: String?, albumBrowseId: String? = null, isVideo: Boolean = false) = Song(
    id = ytId(videoId),
    title = title,
    artist = artists.joinToString(", "),
    album = album,
    albumId = 0,
    durationMs = durationMs,
    uri = Uri.parse("ytm://v/$videoId"),
    path = null,
    trackNo = 0,
    artists = artists,
    artUrl = artUrl,
    videoId = videoId,
    albumBrowseId = albumBrowseId,
    isVideo = isVideo,
)

/** False when the album is only the "YouTube Music" placeholder of a song listed without one. */
fun Song.hasRealAlbum(): Boolean = album.isNotBlank() && album != "YouTube Music"

/** Remote songs seen so far, so queues, playlists and the restored last queue still resolve after a restart. */
class RemoteStore(context: Context) {
    private val file = File(context.filesDir, "remote_songs.json")
    private val songs = LinkedHashMap<Long, Song>()

    init { reload() }

    /** Reads the file again, after a restore wrote it. */
    @Synchronized
    fun reload() {
        songs.clear()
        runCatching {
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val a = o.getJSONArray("artists")
                val s = remoteSong(
                    o.getString("v"), o.getString("t"), List(a.length()) { a.getString(it) },
                    o.optString("al"), o.optLong("d"), o.optString("u").ifEmpty { null },
                    o.optString("ab").ifEmpty { null },
                    o.optBoolean("mv"),
                )
                songs[s.id] = s
            }
        }
    }

    @Synchronized
    fun all(): List<Song> = songs.values.toList()

    /** The remote song with this video id, for looking its title and artists up when a stream is resolved. */
    @Synchronized
    fun byVideo(videoId: String): Song? = songs[ytId(videoId)]

    @Synchronized
    fun add(list: List<Song>): List<Song> {
        for (s in list) {
            val old = songs.remove(s.id)
            // A card listed without album or length must not wipe what was looked up before.
            val keepAlbum = old != null && !s.hasRealAlbum() && old.hasRealAlbum()
            songs[s.id] = s.copy(
                album = if (keepAlbum) old.album else s.album,
                artUrl = if (keepAlbum) old.artUrl else s.artUrl,
                albumBrowseId = s.albumBrowseId ?: old?.albumBrowseId,
                isVideo = s.isVideo || old?.isVideo == true,
                durationMs = if (s.durationMs > 0) s.durationMs else old?.durationMs ?: 0L,
            )
        }
        val merged = list.map { songs[it.id] ?: it }
        while (songs.size > MAX) songs.remove(songs.keys.first())
        runCatching {
            val arr = JSONArray()
            songs.values.forEach { s ->
                arr.put(
                    JSONObject().put("v", s.videoId).put("t", s.title).put("artists", JSONArray(s.artists))
                        .put("al", s.album).put("d", s.durationMs).put("u", s.artUrl ?: "")
                        .put("ab", s.albumBrowseId ?: "")
                        .put("mv", s.isVideo)
                )
            }
            file.writeText(arr.toString())
        }
        return merged
    }

    private companion object { const val MAX = 3000 }
}
