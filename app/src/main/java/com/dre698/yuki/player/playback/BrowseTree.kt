package com.dre698.yuki.player.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.dre698.yuki.player.YukiApp
import com.dre698.yuki.player.data.DailyMix
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.data.albumDisplayArtist
import com.dre698.yuki.player.i18n.tr

/**
 * The library as Android Auto (or any media browser) sees it: a root with a few lists, each holding songs.
 * A song's media id is `song:<id>@<list id>`, so playing it can queue the whole list it was picked from.
 */
class BrowseTree(private val app: YukiApp) {

    private val songs: List<Song> get() = app.repo.songs.value

    fun root(): MediaItem = folder(ROOT, "Yuki Player")

    /** The items under [parent], or null when [parent] is not a list. */
    fun children(parent: String): List<MediaItem>? = when {
        parent == ROOT -> listOf(
            folder(MIX, tr("Daily mix")),
            folder(RECENT, tr("Recently played")),
            folder(SONGS, tr("Songs")),
            folder(ALBUMS, tr("Albums")),
            folder(ARTISTS, tr("Artists")),
            folder(PLAYLISTS, tr("Playlists")),
        )
        parent == ALBUMS -> songs.groupBy { it.albumId }.values
            .filter { it.size >= app.settings.minTracksPerAlbum.flow.value }
            .sortedBy { it.first().album.lowercase() }
            .map { list ->
                val first = list.first()
                folder("$ALBUM_PREFIX${first.albumId}", first.album, albumDisplayArtist(list, app.settings.groupByAlbumArtist.flow.value), art = artOf(first))
            }
        parent == ARTISTS -> artistNames().map { folder("$ARTIST_PREFIX$it", it) }
        parent == PLAYLISTS -> app.playlists.playlists.value
            .map { folder("$PLAYLIST_PREFIX${it.id}", it.name, "${it.songIds.size} ${tr("songs")}") }
        else -> songsOf(parent)?.map { songItem(it, parent) }
    }

    /** The songs of a list, in the order they play; null when [parent] is not a list of songs. */
    fun songsOf(parent: String): List<Song>? = when {
        parent == SONGS -> songs
        parent == MIX -> DailyMix.get(app, songs, app.history.plays.value, app.history.today())
        parent == RECENT -> {
            val byId = songs.associateBy { it.id }
            app.history.plays.value.sortedByDescending { it.at }.mapNotNull { byId[it.id] }.take(50)
        }
        parent.startsWith(ALBUM_PREFIX) -> {
            val id = parent.removePrefix(ALBUM_PREFIX).toLongOrNull()
            songs.filter { it.albumId == id }.sortedBy { it.trackNo }
        }
        parent.startsWith(ARTIST_PREFIX) -> {
            val name = parent.removePrefix(ARTIST_PREFIX).lowercase()
            songs.filter { s -> s.artists.any { it.lowercase() == name } }
        }
        parent.startsWith(PLAYLIST_PREFIX) -> {
            val id = parent.removePrefix(PLAYLIST_PREFIX)
            val byId = songs.associateBy { it.id }
            app.playlists.playlists.value.firstOrNull { it.id == id }?.songIds?.mapNotNull { byId[it] }.orEmpty()
        }
        else -> null
    }

    /** A single item by id: the root, a list or a song. */
    fun item(mediaId: String): MediaItem? = when {
        mediaId == ROOT -> root()
        mediaId.startsWith(SONG_PREFIX) -> parseSong(mediaId)?.let { (id, parent) ->
            songs.firstOrNull { it.id == id }?.let { songItem(it, parent) }
        }
        mediaId == MIX -> folder(MIX, tr("Daily mix"))
        mediaId == RECENT -> folder(RECENT, tr("Recently played"))
        mediaId == SONGS -> folder(SONGS, tr("Songs"))
        mediaId == ALBUMS -> folder(ALBUMS, tr("Albums"))
        mediaId == ARTISTS -> folder(ARTISTS, tr("Artists"))
        mediaId == PLAYLISTS -> folder(PLAYLISTS, tr("Playlists"))
        mediaId.startsWith(ALBUM_PREFIX) -> songsOf(mediaId)?.firstOrNull()?.let { folder(mediaId, it.album, it.artist, art = artOf(it)) }
        mediaId.startsWith(ARTIST_PREFIX) -> folder(mediaId, mediaId.removePrefix(ARTIST_PREFIX))
        mediaId.startsWith(PLAYLIST_PREFIX) -> app.playlists.playlists.value
            .firstOrNull { "$PLAYLIST_PREFIX${it.id}" == mediaId }?.let { folder(mediaId, it.name) }
        else -> null
    }

    fun search(query: String): List<Song> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return songs.filter { s ->
            s.title.lowercase().contains(q) || s.artist.lowercase().contains(q) || s.album.lowercase().contains(q)
        }.take(50)
    }

    fun songItem(song: Song, parent: String): MediaItem = MediaItem.Builder()
        .setMediaId("$SONG_PREFIX${song.id}@$parent")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artist)
                .setAlbumTitle(song.album)
                .setArtworkUri(artOf(song))
                .setDurationMs(song.durationMs)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build()
        )
        .build()

    private fun folder(id: String, title: String, subtitle: String? = null, art: Uri? = null): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(art)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()

    private fun artOf(song: Song): Uri = Uri.parse(song.artUrl ?: "content://media/external/audio/albumart/${song.albumId}")

    private fun artistNames(): List<String> {
        val byKey = LinkedHashMap<String, String>()
        for (song in songs) for (name in song.artists) byKey.getOrPut(name.lowercase()) { name }
        return byKey.values.sortedBy { it.lowercase() }
    }

    companion object {
        const val ROOT = "root"
        const val SONGS = "songs"
        const val MIX = "mix"
        const val RECENT = "recent"
        const val ALBUMS = "albums"
        const val ARTISTS = "artists"
        const val PLAYLISTS = "playlists"
        const val SONG_PREFIX = "song:"
        const val ALBUM_PREFIX = "album/"
        const val ARTIST_PREFIX = "artist/"
        const val PLAYLIST_PREFIX = "playlist/"

        /** Splits `song:<id>@<list id>` into the song id and the list it was picked from. */
        fun parseSong(mediaId: String): Pair<Long, String>? {
            if (!mediaId.startsWith(SONG_PREFIX)) return null
            val body = mediaId.removePrefix(SONG_PREFIX)
            val at = body.indexOf('@')
            if (at < 0) return null
            val id = body.substring(0, at).toLongOrNull() ?: return null
            return id to body.substring(at + 1)
        }
    }
}
