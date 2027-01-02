package com.dre698.yuki.player.yt

import com.dre698.yuki.player.data.Song

/** What a non-song card or search hit opens: its own page. */
enum class YtKind {
    ALBUM, ARTIST, PLAYLIST,

    /** The full list of an artist's albums or singles. */
    RELEASES,
}

/** Where a tap on an album, artist or playlist leads. [id] is a browse id (album, artist) or a playlist id. */
data class YtRef(val kind: YtKind, val id: String, val title: String, val params: String? = null, val video: Boolean = false)

/** An album, artist or playlist as a search hit. */
data class YtEntity(val kind: YtKind, val id: String, val title: String, val subtitle: String, val thumb: String?)

sealed interface YtResult {
    data class Track(val song: Song) : YtResult
    data class Entity(val item: YtEntity) : YtResult

    /** Stable identity, used to drop repeats between pages. */
    val key: String
        get() = when (this) {
            is Track -> "v:${song.videoId}"
            is Entity -> "e:${item.kind}:${item.id}"
        }
}

/** The tabs of YouTube Music's search. [params] is the filter it sends along with the query. */
enum class YtFilter(val label: String, val params: String?) {
    ALL("All", null),
    SONGS("Songs", "EgWKAQIIAWoKEAkQChAFEAMQBA=="),
    ALBUMS("Albums", "EgWKAQIYAWoKEAkQChAFEAMQBA=="),
    ARTISTS("Artists", "EgWKAQIgAWoKEAkQChAFEAMQBA=="),
    PLAYLISTS("Playlists", "EgWKAQIoAWoKEAkQChAFEAMQBA=="),
}

/** One page of search rows; [top] is the promoted "top result" card, only present on the All tab. */
class YtSearchPage(val rows: List<YtResult>, val continuation: String?, val top: YtResult? = null)

/** The All tab: the top result plus a first batch of every kind, fetched side by side. */
class YtAllResults(
    val top: YtResult?,
    val songs: List<Song>,
    val albums: List<YtEntity>,
    val artists: List<YtEntity>,
    val playlists: List<YtEntity>,
) {
    val isEmpty: Boolean
        get() = top == null && songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && playlists.isEmpty()
}

/** A queue YouTube Music builds from a seed (an artist's Mix or Shuffle button). */
data class YtWatch(val playlistId: String, val videoId: String?, val params: String?)

/** A credited artist; [id] is null when YouTube Music has no page for them. */
data class YtLink(val name: String, val id: String?)

class YtArtist(
    val id: String,
    val name: String,
    val thumb: String?,
    /** "3.4M monthly listeners · 1.2M subscribers", whatever the page shows. */
    val stats: String,
    val about: String,
    val songs: List<Song>,
    /** Playlist holding all of the artist's songs; the page itself lists only a few. */
    val moreSongsId: String?,
    /** Albums, singles, videos, "fans might also like"... in page order. */
    val sections: List<HomeSection>,
    val radio: YtWatch?,
    val shuffle: YtWatch?,
)

class YtAlbum(
    val id: String,
    val title: String,
    val artists: List<YtLink>,
    /** "Album • 2024 • 12 songs • 45 minutes". */
    val info: String,
    val thumb: String?,
    val songs: List<Song>,
)
