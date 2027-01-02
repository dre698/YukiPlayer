package com.dre698.yuki.player.data

import android.net.Uri

data class Song(
    val id: Long,
    val title: String,
    /** Raw artist tag as stored in the file. */
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val uri: Uri,
    val path: String?,
    val trackNo: Int,
    /** [artist] split by the user's separators (plus featured artists found in the title). */
    val artists: List<String> = listOf(artist),
    /** Set for YouTube Music songs: cover URL and video id. */
    val artUrl: String? = null,
    val videoId: String? = null,
    /** Browse id of the song's album on YouTube Music ("MPRE..."); set for YouTube Music songs when known. */
    val albumBrowseId: String? = null,
    /** When the file was added to the device (epoch seconds); 0 for YouTube Music songs. */
    val addedAt: Long = 0L,
    /** Release year from the file tags; 0 when unknown. */
    val year: Int = 0,
    /** Genre tag from the file; blank when unknown (and always blank below Android 11). */
    val genre: String = "",
    /** Album artist tag (Android 11 and up); blank when the file has none. */
    val albumArtist: String = "",
    /** A YouTube music video: tapping it opens the video player. */
    val isVideo: Boolean = false,
)

/** The artist shown for an album: its album artist tag when asked for and present, else the artist of its first song. */
fun albumDisplayArtist(songs: List<Song>, preferAlbumArtist: Boolean): String {
    if (preferAlbumArtist) {
        songs.map { it.albumArtist }.filter { it.isNotBlank() }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key?.let { return it }
    }
    return songs.first().artist
}

data class Album(val id: Long, val name: String, val artist: String, val songs: List<Song>)

data class Artist(val name: String, val songs: List<Song>)

/** [name] is blank for songs without a genre tag. */
data class Genre(val name: String, val songs: List<Song>)

/** A folder that holds songs directly, with its full [path]. */
data class Folder(val path: String, val songs: List<Song>) {
    val name: String get() = path.substringAfterLast('/')
}

data class Playlist(val id: String, val name: String, val songIds: List<Long>)

fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000).toInt()
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
