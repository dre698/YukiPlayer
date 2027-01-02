package com.dre698.yuki.player.yt

import android.content.Context
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.playback.PlayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Ties the client to the remote store and the player's song registry. */
class YtRepo(context: Context, private val controller: PlayerController) {
    val auth = YtAuth(context)
    val remote = RemoteStore(context)
    val history = SearchHistory(context)
    private val client = YtClient(auth)

    init {
        StreamResolver.auth = auth
    }

    private fun register(list: List<Song>): List<Song> {
        val merged = remote.add(list)
        controller.addToLibrary(merged)
        return merged
    }

    /** Songs looked up since the app started, so ones that are on no album aren't asked for again. */
    private val lookedUp = HashSet<String>()

    /**
     * Replaces the placeholders of a song listed without album or length by what YouTube Music says
     * about it, and stores the result. Returns the updated song, or null when nothing changed.
     */
    suspend fun complete(song: Song): Song? {
        val videoId = song.videoId ?: return null
        val known = remote.byVideo(videoId) ?: song
        if (known.hasRealAlbum() && known.durationMs > 0) return null
        if (!lookedUp.add(videoId)) return null
        return try {
            val duration = if (known.durationMs > 0) known.durationMs else client.durationOf(videoId)
            val found = if (known.hasRealAlbum()) null else client.albumOf(known)
            val cover = found?.let { client.album(it.first).thumb }
            val full = known.copy(
                album = found?.second ?: known.album,
                albumBrowseId = found?.first ?: known.albumBrowseId,
                artUrl = cover ?: known.artUrl,
                durationMs = duration,
            )
            if (full == known) null else register(listOf(full)).first()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Probably offline: try again the next time the song plays.
            lookedUp.remove(videoId)
            null
        }
    }

    /** Feeds by chip params ("" = unfiltered), so switching tabs doesn't reload them. */
    private val feeds = HashMap<String, HomeFeed>()

    fun cachedHome(params: String?): HomeFeed? = feeds[params.orEmpty()]

    fun clearHome() = feeds.clear()

    suspend fun home(params: String?): HomeFeed = client.home(params).also { keep(params, it) }

    suspend fun homeMore(params: String?, feed: HomeFeed): HomeFeed {
        val more = client.homeMore(feed.continuation!!)
        return HomeFeed(feed.chips, feed.sections + more.sections, more.continuation).also { keep(params, it) }
    }

    private fun keep(params: String?, feed: HomeFeed) {
        register(feed.sections.flatMap { s -> s.items.filterIsInstance<HomeItem.Track>().map { it.song } })
        feeds[params.orEmpty()] = feed
    }

    suspend fun radio(videoId: String, withSeed: Boolean = false): List<Song> = register(client.radio(videoId, withSeed))

    suspend fun albumOf(song: Song): Pair<String, String>? = client.albumOf(song)

    suspend fun durationOf(videoId: String): Long = client.durationOf(videoId)

    suspend fun albumCover(browseId: String): String? = client.album(browseId).thumb

    suspend fun playlists(): List<YtPlaylist> = client.libraryPlaylists()
    suspend fun songs(playlistId: String): YtTracks = client.playlistSongs(playlistId).also { register(it.songs) }

    // ---- search -------------------------------------------------------------------------

    /** First pages and All-tab results seen so far, so switching tabs or coming back doesn't search again. */
    private val pages = HashMap<String, YtSearchPage>()
    private val alls = HashMap<String, YtAllResults>()

    private fun key(query: String, filter: YtFilter) = "${filter.name}|${query.trim().lowercase()}"

    fun cachedPage(query: String, filter: YtFilter): YtSearchPage? = pages[key(query, filter)]

    fun cachedAll(query: String): YtAllResults? = alls[key(query, YtFilter.ALL)]

    private fun tracks(rows: List<YtResult>) = rows.filterIsInstance<YtResult.Track>().map { it.song }

    suspend fun search(query: String, filter: YtFilter): YtSearchPage = client.search(query, filter).also {
        if (pages.size > 40) pages.clear()
        pages[key(query, filter)] = it
        register(tracks(it.rows))
    }

    suspend fun searchMore(token: String): YtSearchPage = client.searchMore(token).also { register(tracks(it.rows)) }

    /**
     * The All tab: the unfiltered search (for its top result) and one filtered search per kind, run side by
     * side, so every kind gets a full first batch instead of the few rows the mixed page lists.
     */
    suspend fun searchAll(query: String): YtAllResults = coroutineScope {
        val jobs = YtFilter.values().associateWith { f -> async { runCatching { client.search(query, f) } } }
        val res = jobs.mapValues { it.value.await() }
        if (res.values.all { it.isFailure }) throw res.values.first().exceptionOrNull() ?: java.io.IOException("Search failed")
        val mixed = res[YtFilter.ALL]?.getOrNull()
        fun rows(f: YtFilter): List<YtResult> = res[f]?.getOrNull()?.rows ?: mixed?.rows.orEmpty()
        fun entities(f: YtFilter, kind: YtKind) =
            rows(f).filterIsInstance<YtResult.Entity>().map { it.item }.filter { it.kind == kind }
        val songs = tracks(rows(YtFilter.SONGS))
        val all = YtAllResults(
            top = mixed?.top,
            songs = songs,
            albums = entities(YtFilter.ALBUMS, YtKind.ALBUM),
            artists = entities(YtFilter.ARTISTS, YtKind.ARTIST),
            playlists = entities(YtFilter.PLAYLISTS, YtKind.PLAYLIST),
        )
        register(songs + listOfNotNull((all.top as? YtResult.Track)?.song))
        if (alls.size > 20) alls.clear()
        alls[key(query, YtFilter.ALL)] = all
        all
    }

    /** Song results for [query] that are not kept; pass the ones that get used to [adopt]. */
    suspend fun findTracks(query: String): List<Song> = tracks(client.search(query, YtFilter.SONGS).rows)

    fun adopt(songs: List<Song>) {
        register(songs)
    }

    suspend fun suggestions(input: String): List<String> = client.suggestions(input)

    // ---- artist and album pages ---------------------------------------------------------

    suspend fun artist(id: String): YtArtist = client.artist(id).also { a ->
        register(a.songs + a.sections.flatMap { s -> s.items.filterIsInstance<HomeItem.Track>().map { it.song } })
    }

    suspend fun album(id: String): YtAlbum = client.album(id).also { register(it.songs) }

    private val releaseLists = HashMap<YtMore, List<HomeItem.Collection>>()

    /** Kept after the first load, so coming back from an album shows the list at once. */
    suspend fun releases(more: YtMore): List<HomeItem.Collection> =
        releaseLists[more] ?: client.releases(more.browseId, more.params).also { releaseLists[more] = it }

    suspend fun watchQueue(w: YtWatch): List<Song> = register(client.watchQueue(w))

    private val artistIds = HashMap<String, String?>()

    /** The artist page for a name read off a song, which carries no channel id of its own. */
    suspend fun findArtist(name: String): String? {
        val k = name.trim().lowercase()
        if (artistIds.containsKey(k)) return artistIds[k]
        val hits = client.search(name, YtFilter.ARTISTS).rows
            .filterIsInstance<YtResult.Entity>().map { it.item }.filter { it.kind == YtKind.ARTIST }
        val id = (hits.firstOrNull { it.title.equals(name.trim(), ignoreCase = true) } ?: hits.firstOrNull())?.id
        artistIds[k] = id
        return id
    }

    private val _liked = MutableStateFlow<Set<String>>(emptySet())

    /** Video ids liked on the signed-in account; filled by [ensureLiked] and kept current by [setLiked]. */
    val liked: StateFlow<Set<String>> = _liked
    private var likedFor: String? = null

    /** Loads the account's liked songs once per signed-in session. */
    suspend fun ensureLiked() {
        val cookie = auth.cookie
        if (cookie.isEmpty() || likedFor == cookie) return
        _liked.value = client.playlistSongs("LM").songs.mapNotNull { it.videoId }.toSet()
        likedFor = cookie
    }

    suspend fun setLiked(videoId: String, liked: Boolean) {
        check(auth.loggedIn.value) { "Not signed in" }
        client.setLiked(videoId, liked)
        _liked.value = if (liked) _liked.value + videoId else _liked.value - videoId
    }

    suspend fun addToHistory(videoId: String) {
        check(auth.loggedIn.value) { "Not signed in" }
        client.addToHistory(videoId)
    }

    suspend fun addToPlaylist(playlistId: String, videoId: String) {
        check(auth.loggedIn.value) { "Not signed in" }
        client.addToPlaylist(playlistId, videoId)
    }
}
