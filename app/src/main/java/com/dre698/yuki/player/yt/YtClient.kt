package com.dre698.yuki.player.yt

import android.net.Uri
import com.dre698.yuki.player.data.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.Locale

data class YtPlaylist(val id: String, val title: String, val subtitle: String, val thumb: String?)

/**
 * Minimal YouTube Music "InnerTube" client. Library pages need the account cookie plus a
 * SAPISIDHASH header. Responses are walked generically (find every renderer of a kind) because the
 * page layout changes often, which is also why client version and API key are read from the site.
 */
class YtTracks(val songs: List<Song>, val unavailable: Int, val duplicate: Int)

class YtClient(private val auth: YtAuth) {

    private val origin = "https://music.youtube.com"
    private val ua = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    @Volatile private var clientVersion = "1.20251201.01.00"
    @Volatile private var apiKey = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
    @Volatile private var visitorData: String? = null
    @Volatile private var bootstrapped = false

    // ---- public API ---------------------------------------------------------------------

    suspend fun libraryPlaylists(): List<YtPlaylist> = withContext(Dispatchers.IO) {
        val out = ArrayList<YtPlaylist>()
        out += YtPlaylist("LM", "Liked music", "Songs you liked", null)
        var root = browse(JSONObject().put("browseId", "FEmusic_liked_playlists"))
        repeat(MAX_PAGES) {
            for (r in root.findAll("musicTwoRowItemRenderer")) {
                val id = r.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                if (!id.startsWith("VL")) continue
                val pid = id.removePrefix("VL")
                if (out.any { it.id == pid }) continue
                out += YtPlaylist(
                    pid,
                    r.runsText("title"),
                    r.runsText("subtitle"),
                    r.thumbnails().lastOrNull(),
                )
            }
            val token = root.continuation() ?: return@withContext out
            root = browse(JSONObject().put("continuation", token))
        }
        out
    }

    /** The home feed, optionally filtered by a mood chip. Works signed out too. */
    suspend fun home(params: String? = null): HomeFeed = withContext(Dispatchers.IO) {
        val body = JSONObject().put("browseId", "FEmusic_home")
        params?.let { body.put("params", it) }
        val root = browse(body)
        val chips = root.findAll("chipCloudChipRenderer").mapNotNull { c ->
            val p = c.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("params").orEmpty()
            val title = c.runsText("text")
            if (p.isEmpty() || title.isEmpty()) null else HomeChip(title, p)
        }
        HomeFeed(chips, parseSections(root), sectionToken(root))
    }

    suspend fun homeMore(token: String): HomeFeed = withContext(Dispatchers.IO) {
        // The token arrives already URL-encoded.
        val root = post("browse", JSONObject().put("browseId", "FEmusic_home"), "&ctoken=$token&continuation=$token&type=next")
        HomeFeed(emptyList(), parseSections(root), sectionToken(root))
    }

    /** Songs that follow [videoId] in its YouTube Music radio, without [videoId] itself. */
    suspend fun radio(videoId: String, withSeed: Boolean = false): List<Song> = withContext(Dispatchers.IO) {
        parsePanel(post("next", JSONObject().put("videoId", videoId).put("playlistId", "RDAMVM$videoId").put("isAudioOnly", true)))
            .filter { withSeed || it.videoId != videoId }
    }

    /** Length of a song that was listed without one (home cards), from its watch queue entry; 0 when unknown. */
    suspend fun durationOf(videoId: String): Long = withContext(Dispatchers.IO) {
        parsePanel(post("next", JSONObject().put("videoId", videoId).put("playlistId", "RDAMVM$videoId").put("isAudioOnly", true)))
            .firstOrNull { it.videoId == videoId }?.durationMs ?: 0L
    }

    /**
     * The album (browse id to title) of a song that was listed without one. Its watch queue entry usually
     * names it; if not, a song search for the same title and artist does. Null when it is on no album.
     */
    suspend fun albumOf(song: Song): Pair<String, String>? = withContext(Dispatchers.IO) {
        val videoId = song.videoId ?: return@withContext null
        fun Song.found() = albumBrowseId?.let { it to album }
        parsePanel(post("next", JSONObject().put("videoId", videoId).put("playlistId", "RDAMVM$videoId").put("isAudioOnly", true)))
            .firstOrNull { it.videoId == videoId }?.found()
            ?: search("${song.title} ${song.artist}", YtFilter.SONGS).rows
                .filterIsInstance<YtResult.Track>().map { it.song }
                .filter { hit ->
                    hit.videoId == videoId || (hit.title.equals(song.title, ignoreCase = true) &&
                        hit.artists.any { a -> song.artists.any { it.equals(a, ignoreCase = true) } })
                }
                .firstNotNullOfOrNull { it.found() }
    }

    suspend fun playlistSongs(playlistId: String): YtTracks = withContext(Dispatchers.IO) {
        // Mixes have no browse page; their tracks only come from the watch queue.
        if (playlistId.startsWith("RD")) {
            val songs = parsePanel(post("next", JSONObject().put("playlistId", playlistId).put("isAudioOnly", true)))
            return@withContext YtTracks(songs, 0, 0)
        }
        // Albums opened from the feed carry a page id; the track list lives in the matching playlist.
        val playlistId = if (playlistId.startsWith("MPRE")) albumPlaylist(playlistId) else playlistId
        val out = ArrayList<Song>()
        val skipped = Skipped()
        var root = browse(JSONObject().put("browseId", "VL$playlistId"))
        val seen = HashSet<String>()
        repeat(MAX_PAGES) {
            parsePlaylistPage(root, out, skipped)
            val token = root.continuation()?.takeIf { seen.add(it) } ?: return@withContext YtTracks(out, skipped.unavailable, skipped.duplicate)
            root = browse(JSONObject().put("continuation", token))
        }
        YtTracks(out, skipped.unavailable, skipped.duplicate)
    }

    /** Puts [videoId] in the signed-in account's listening history, the way the web player reports a play. */
    suspend fun addToHistory(videoId: String): Unit = withContext(Dispatchers.IO) {
        // The player page expects the day number of its script; yesterday's is always accepted.
        val day = System.currentTimeMillis() / 86_400_000L - 1
        val playback = JSONObject().put("contentPlaybackContext", JSONObject().put("signatureTimestamp", day))
        val url = post("player", JSONObject().put("videoId", videoId).put("playbackContext", playback))
            .optJSONObject("playbackTracking")?.optJSONObject("videostatsPlaybackUrl")?.optString("baseUrl").orEmpty()
        // The account cookie only goes to YouTube itself.
        val host = Uri.parse(url).host.orEmpty()
        if (host != "youtube.com" && !host.endsWith(".youtube.com")) throw java.io.IOException("No tracking link")
        val cpn = (1..16).map { CPN_CHARS.random() }.joinToString("")
        val c = URL("$url&ver=2&c=WEB_REMIX&cpn=$cpn").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", ua)
            c.setRequestProperty("Origin", origin)
            c.setRequestProperty("X-Origin", origin)
            c.setRequestProperty("X-Goog-AuthUser", "0")
            visitorData?.let { c.setRequestProperty("X-Goog-Visitor-Id", it) }
            c.setRequestProperty("Cookie", auth.cookie)
            auth.authorization(origin)?.let { c.setRequestProperty("Authorization", it) }
            if (c.responseCode !in 200..299) throw java.io.IOException("History http ${c.responseCode}")
        } finally {
            c.disconnect()
        }
    }

    // ---- search -------------------------------------------------------------------------

    /** First page of a search. [YtFilter.ALL] also carries the promoted top result. */
    suspend fun search(query: String, filter: YtFilter): YtSearchPage = withContext(Dispatchers.IO) {
        val body = JSONObject().put("query", query)
        filter.params?.let { body.put("params", it) }
        parseSearch(post("search", body), withTop = filter == YtFilter.ALL)
    }

    /** The page after one that returned a continuation token. */
    suspend fun searchMore(token: String): YtSearchPage = withContext(Dispatchers.IO) {
        // Tokens come back either already escaped or raw; keep existing %xx and escape the rest.
        val q = Uri.encode(token, "%")
        parseSearch(
            post("search", JSONObject().put("continuation", token), "&ctoken=$q&continuation=$q&type=next"),
            withTop = false,
        )
    }

    /** What YouTube Music's search box would complete [input] to. */
    suspend fun suggestions(input: String): List<String> = withContext(Dispatchers.IO) {
        val root = post("music/get_search_suggestions", JSONObject().put("input", input))
        root.findAll("searchSuggestionRenderer").mapNotNull { r ->
            val q = r.optJSONObject("navigationEndpoint")?.optJSONObject("searchEndpoint")?.optString("query").orEmpty()
                .ifEmpty { r.runsText("suggestion") }
            q.trim().takeIf { it.isNotEmpty() }
        }.distinct()
    }

    /** The queue behind an artist's Mix or Shuffle button. */
    suspend fun watchQueue(w: YtWatch): List<Song> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("playlistId", w.playlistId).put("isAudioOnly", true)
        w.videoId?.let { body.put("videoId", it) }
        w.params?.let { body.put("params", it) }
        parsePanel(post("next", body))
    }

    // ---- artist and album pages ---------------------------------------------------------

    suspend fun artist(id: String): YtArtist = withContext(Dispatchers.IO) {
        val root = browse(JSONObject().put("browseId", id))
        val header = root.optJSONObject("header")
        val h = header?.optJSONObject("musicImmersiveHeaderRenderer") ?: header?.optJSONObject("musicVisualHeaderRenderer")
        val name = h?.runsText("title").orEmpty()
        val thumb = (h?.optJSONObject("thumbnail") ?: h?.optJSONObject("foregroundThumbnail"))?.thumbnails()?.lastOrNull()
        val button = h?.findAll("subscribeButtonRenderer")?.firstOrNull()
        val subs = SUBSCRIBER_KEYS.firstNotNullOfOrNull { button?.firstRun(it) }
        val stats = listOfNotNull(h?.firstRun("monthlyListenerCount"), subs).joinToString(" · ")
        val about = root.findAll("musicDescriptionShelfRenderer").firstOrNull()?.runsText("description").orEmpty()
            .ifEmpty { h?.runsText("description").orEmpty() }
        // The first shelf of rows is "Top songs"; its title links to the playlist with all of them.
        val shelf = root.findAll("musicShelfRenderer").firstOrNull()
        val songs = ArrayList<Song>()
        if (shelf != null) parseSongs(shelf, songs, defaults = Defaults(listOf(name.ifEmpty { UNKNOWN_ARTIST }), null, null))
        val more = shelf?.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)
            ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
            .removePrefix("VL").ifEmpty { null }
        val sections = parseSections(root)
        if (name.isEmpty() && songs.isEmpty() && sections.isEmpty()) throw java.io.IOException("Artist page is empty")
        YtArtist(
            id = id, name = name, thumb = thumb, stats = stats, about = about, songs = songs, moreSongsId = more,
            sections = sections, radio = h?.watchOf("startRadioButton"), shuffle = h?.watchOf("playButton"),
        )
    }

    /** Every album or single behind an artist shelf's "More" button. */
    suspend fun releases(browseId: String, params: String?): List<HomeItem.Collection> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("browseId", browseId)
        params?.let { body.put("params", it) }
        var root = browse(body)
        val out = LinkedHashMap<String, HomeItem.Collection>()
        val seen = HashSet<String>()
        var pages = 0
        while (true) {
            for (card in root.findAll("musicTwoRowItemRenderer")) {
                val item = parseCard(card) as? HomeItem.Collection ?: continue
                if (item.kind == YtKind.ALBUM) out[item.id] = item
            }
            val token = root.continuation()?.takeIf { seen.add(it) }
            if (token == null || ++pages >= MAX_PAGES) break
            // A failing later page still leaves what has been listed so far.
            root = runCatching { browse(JSONObject().put("continuation", token)) }.getOrNull() ?: break
        }
        if (out.isEmpty()) throw java.io.IOException("No releases found")
        out.values.toList()
    }

    suspend fun album(browseId: String): YtAlbum = withContext(Dispatchers.IO) {
        val root = browse(JSONObject().put("browseId", browseId))
        val h = ALBUM_HEADERS.firstNotNullOfOrNull { root.findAll(it).firstOrNull() }
            ?: throw java.io.IOException("Album has no header")
        val title = h.runsText("title")
        val subtitle = h.runsText("subtitle")
        // The current header names the artist in a strapline above the title, the older one inside the subtitle.
        val credit = listOf("straplineTextOne", "subtitle").flatMap { h.optJSONObject(it)?.optJSONArray("runs").objs() }
        val parts = subtitle.split(" • ", " · ").map { it.trim() }
        val artists = credit.filter { it.browseId().startsWith("UC") }
            .map { YtLink(it.optString("text"), it.browseId()) }
            .distinctBy { it.id }
            .ifEmpty {
                // An artist YouTube Music has no page for is named without a link.
                val plain = h.runsText("straplineTextOne").ifEmpty {
                    parts.firstOrNull { it.isNotEmpty() && it.lowercase() !in TYPE_WORDS && !YEAR.matches(it) && !TALLY.matches(it) }.orEmpty()
                }
                if (plain.isEmpty()) emptyList() else listOf(YtLink(plain, null))
            }
        val year = YEAR_IN.find(subtitle)?.value?.toIntOrNull() ?: 0
        val info = listOfNotNull(
            parts.firstOrNull { it.lowercase() in TYPE_WORDS },
            year.takeIf { it > 0 }?.toString(),
            h.runsText("secondSubtitle").takeIf { it.isNotBlank() },
        ).joinToString(" • ")
        val thumb = (h.optJSONObject("thumbnail")?.thumbnails() ?: h.thumbnails()).lastOrNull()?.let(::upscale)

        val names = artists.map { it.name }.ifEmpty { listOf(UNKNOWN_ARTIST) }
        val rows = ArrayList<Song>()
        root.findAll("musicShelfRenderer").firstOrNull()?.let { parseSongs(it, rows, defaults = Defaults(names, title, thumb)) }
        // The page itself can list only a preview; the playlist behind the play button has every track.
        val playlistId = (h.findAll("watchPlaylistEndpoint") + h.findAll("watchEndpoint"))
            .map { it.optString("playlistId") }.firstOrNull { it.startsWith("OLAK") }
        val full = if (playlistId == null) emptyList() else try {
            playlistSongs(playlistId).songs
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val songs = (if (full.isNotEmpty() && full.size >= rows.size) full else rows)
            .mapIndexed { i, s -> s.inAlbum(names, title, browseId, thumb, year, i + 1) }
        if (songs.isEmpty()) throw java.io.IOException("Album has no tracks")
        YtAlbum(browseId, title, artists, info, thumb, songs)
    }

    /** Likes or un-likes a song on the signed-in account, like the heart in YouTube Music. */
    suspend fun setLiked(videoId: String, liked: Boolean): Unit = withContext(Dispatchers.IO) {
        post(
            if (liked) "like/like" else "like/removelike",
            JSONObject().put("target", JSONObject().put("videoId", videoId)),
        )
    }

    /** Adds a song to one of the account's own playlists; a song already in it is skipped, not duplicated. */
    suspend fun addToPlaylist(playlistId: String, videoId: String): Unit = withContext(Dispatchers.IO) {
        val action = JSONObject()
            .put("action", "ACTION_ADD_VIDEO")
            .put("addedVideoId", videoId)
            .put("dedupeOption", "DEDUPE_OPTION_SKIP")
        val r = post(
            "browse/edit_playlist",
            JSONObject().put("playlistId", playlistId).put("actions", JSONArray().put(action)),
        )
        if (r.optString("status") != "STATUS_SUCCEEDED") throw java.io.IOException("Playlist edit refused")
    }

    // ---- parsing ------------------------------------------------------------------------

    private fun albumPlaylist(browseId: String): String {
        val root = browse(JSONObject().put("browseId", browseId))
        return (root.findAll("watchPlaylistEndpoint") + root.findAll("watchEndpoint"))
            .map { it.optString("playlistId") }.firstOrNull { it.startsWith("OLAK") }
            ?: throw java.io.IOException("Album has no track list")
    }

    /** Token for the next batch of home sections (not one belonging to a single shelf). */
    private fun sectionToken(root: JSONObject): String? =
        (root.findAll("sectionListRenderer") + root.findAll("sectionListContinuation")).firstNotNullOfOrNull { list ->
            list.optJSONArray("continuations")?.optJSONObject(0)?.optJSONObject("nextContinuationData")
                ?.optString("continuation")?.takeIf { it.isNotEmpty() }
        }

    private fun parseSections(root: JSONObject): List<HomeSection> =
        root.findAll("musicCarouselShelfRenderer").mapNotNull { shelf ->
            val title = shelf.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")?.runsText("title").orEmpty()
            val contents = shelf.optJSONArray("contents") ?: return@mapNotNull null
            val items = (0 until contents.length()).mapNotNull { i ->
                val o = contents.optJSONObject(i) ?: return@mapNotNull null
                val card = o.optJSONObject("musicTwoRowItemRenderer")
                if (card != null) {
                    parseCard(card)
                } else {
                    val songs = ArrayList<Song>()
                    parseSongs(o, songs)
                    songs.firstOrNull()?.let { HomeItem.Track(it) }
                }
            }
            if (title.isEmpty() || items.isEmpty()) return@mapNotNull null
            val more = shelf.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                ?.optJSONObject("moreContentButton")?.optJSONObject("buttonRenderer")
                ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                ?.let { e ->
                    e.optString("browseId").takeIf { it.isNotEmpty() }?.let { YtMore(it, e.optString("params").ifEmpty { null }) }
                }
            HomeSection(title, items, more)
        }

    private fun parseCard(r: JSONObject): HomeItem? {
        val title = r.runsText("title")
        if (title.isEmpty()) return null
        val thumb = r.optJSONObject("thumbnailRenderer")?.thumbnails()?.lastOrNull()?.let(::upscale)
        val nav = r.optJSONObject("navigationEndpoint") ?: return null
        val videoId = nav.optJSONObject("watchEndpoint")?.optString("videoId").orEmpty()
        if (videoId.isNotEmpty()) {
            val runs = r.optJSONObject("subtitle")?.optJSONArray("runs")
            val sub = if (runs == null) emptyList() else List(runs.length()) { runs.getJSONObject(it) }
            val artists = sub.filter { it.browseId().startsWith("UC") }.map { it.optString("text") }
                .ifEmpty {
                    sub.map { it.optString("text").trim() }
                        .filter { it.isNotEmpty() && it != "Song" && it != "Video" && it != "•" }.take(1)
                }
            return HomeItem.Track(remoteSong(videoId, title, artists.ifEmpty { listOf("Unknown artist") }, "YouTube Music", 0L, thumb, isVideo = r.isMusicVideo(videoId)))
        }
        val browse = nav.optJSONObject("browseEndpoint")
        val browseId = browse?.optString("browseId").orEmpty()
        val subtitle = r.runsText("subtitle")
        if (browseId.isEmpty()) {
            // Mixes and radios have no page of their own, only the queue their play button starts.
            val id = nav.optJSONObject("watchPlaylistEndpoint")?.optString("playlistId").orEmpty()
            return if (id.isEmpty()) null else HomeItem.Collection(id, title, subtitle, thumb, YtKind.PLAYLIST)
        }
        return when (kindOf(browseId, browse?.pageType().orEmpty())) {
            YtKind.ALBUM -> HomeItem.Collection(browseId, title, subtitle, thumb, YtKind.ALBUM)
            YtKind.ARTIST -> HomeItem.Collection(browseId, title, subtitle, thumb, YtKind.ARTIST)
            YtKind.PLAYLIST -> HomeItem.Collection(browseId.removePrefix("VL"), title, subtitle, thumb, YtKind.PLAYLIST)
            YtKind.RELEASES, null -> null
        }
    }

    private fun parsePanel(root: JSONObject): List<Song> {
        // A wrapper also lists the video version of the same track; keep only the primary one.
        root.findAll("playlistPanelVideoWrapperRenderer").forEach { it.remove("counterpart") }
        val out = ArrayList<Song>()
        for (r in root.findAll("playlistPanelVideoRenderer")) {
            val videoId = r.optString("videoId")
            val title = r.runsText("title")
            if (videoId.isEmpty() || title.isEmpty() || out.any { it.videoId == videoId }) continue
            val runs = r.optJSONObject("longBylineText")?.optJSONArray("runs")
            val sub = if (runs == null) emptyList() else List(runs.length()) { runs.getJSONObject(it) }
            val artists = sub.filter { it.browseId().startsWith("UC") }.map { it.optString("text") }
                .ifEmpty { listOfNotNull(sub.firstOrNull()?.optString("text")?.takeIf { it.isNotBlank() }) }
            val albumRun = sub.firstOrNull { it.browseId().startsWith("MPRE") }
            val album = albumRun?.optString("text").orEmpty()
            val thumb = r.thumbnails().lastOrNull()?.let(::upscale)
            out += remoteSong(
                videoId, title, artists.ifEmpty { listOf("Unknown artist") }, album.ifEmpty { "YouTube Music" },
                parseDuration(r.runsText("lengthText")), thumb, albumRun?.browseId()?.ifEmpty { null },
                r.isMusicVideo(videoId),
            )
        }
        return out
    }

    /** What a page says about all of its rows, for rows that don't say it themselves. */
    private class Defaults(val artists: List<String>, val album: String?, val thumb: String?)

    private fun kindOf(id: String, pageType: String): YtKind? = when {
        "ARTIST" in pageType || (pageType.isEmpty() && id.startsWith("UC")) -> YtKind.ARTIST
        "ALBUM" in pageType || (pageType.isEmpty() && id.startsWith("MPRE")) -> YtKind.ALBUM
        "PLAYLIST" in pageType || (pageType.isEmpty() && id.startsWith("VL")) -> YtKind.PLAYLIST
        else -> null // podcasts, channels, audiobooks
    }

    private fun JSONObject.pageType(): String =
        optJSONObject("browseEndpointContextSupportedConfigs")?.optJSONObject("browseEndpointContextMusicConfig")
            ?.optString("pageType").orEmpty()

    private fun JSONArray?.objs(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }

    private fun JSONObject.firstRun(key: String): String? =
        optJSONObject(key)?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")?.takeIf { it.isNotBlank() }

    private fun JSONObject.watchOf(button: String): YtWatch? {
        val ep = optJSONObject(button)?.optJSONObject("buttonRenderer")?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("watchEndpoint") ?: return null
        val playlistId = ep.optString("playlistId").ifEmpty { return null }
        // The params arrive percent-encoded and the next request wants them as plain base64.
        val params = ep.optString("params").ifEmpty { null }?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        return YtWatch(playlistId, ep.optString("videoId").ifEmpty { null }, params)
    }

    /** A track of an album page: credit, album, cover and number come from the page when the row has none. */
    private fun Song.inAlbum(artists: List<String>, album: String, albumBrowseId: String, thumb: String?, year: Int, no: Int): Song {
        val own = this.artists.takeUnless { it.isEmpty() || it == listOf(UNKNOWN_ARTIST) } ?: artists
        return copy(artists = own, artist = own.joinToString(", "), album = album, albumBrowseId = albumBrowseId, artUrl = artUrl ?: thumb, year = year, trackNo = no)
    }

    private fun parseSearch(root: JSONObject, withTop: Boolean): YtSearchPage {
        val rows = ArrayList<YtResult>()
        val seen = HashSet<String>()
        for (r in root.findAll("musicResponsiveListItemRenderer")) {
            // A row that links to a page is an album, artist or playlist. Its play overlay also holds a
            // video id, so it has to be told apart first or every album would read as a song.
            if (r.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint") != null) {
                entityFrom(r)?.let { if (seen.add("e:${it.kind}:${it.id}")) rows += YtResult.Entity(it) }
                continue
            }
            if (r.isVideoRow()) continue
            val song = songFrom(r) ?: continue
            if (seen.add("v:${song.videoId}")) rows += YtResult.Track(song)
        }
        return YtSearchPage(rows, root.continuation(), if (withTop) parseTop(root) else null)
    }

    private fun songFrom(row: JSONObject): Song? {
        val out = ArrayList<Song>(1)
        parseSongs(JSONObject().put("musicResponsiveListItemRenderer", row), out)
        return out.firstOrNull()
    }

    private fun JSONObject.isVideoRow(): Boolean =
        optJSONArray("flexColumns").columnRuns(1).firstOrNull()?.optString("text") == "Video"

    private fun entityFrom(r: JSONObject): YtEntity? {
        val be = r.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint") ?: return null
        val id = be.optString("browseId").ifEmpty { return null }
        val kind = kindOf(id, be.pageType()) ?: return null
        val cols = r.optJSONArray("flexColumns")
        val title = cols.columnRuns(0).joinToString("") { it.optString("text") }
        if (title.isEmpty()) return null
        val subtitle = cols.columnRuns(1).joinToString("") { it.optString("text") }
        val thumb = r.thumbnails().lastOrNull()?.let(::upscale)
        return YtEntity(kind, if (kind == YtKind.PLAYLIST) id.removePrefix("VL") else id, title, subtitle, thumb)
    }

    /** The promoted card above the rows of an unfiltered search: a song, artist, album or playlist. */
    private fun parseTop(root: JSONObject): YtResult? {
        val card = root.findAll("musicCardShelfRenderer").firstOrNull() ?: return null
        val title = card.runsText("title")
        if (title.isEmpty()) return null
        val thumb = card.optJSONObject("thumbnail")?.thumbnails()?.lastOrNull()?.let(::upscale)
        val sub = card.optJSONObject("subtitle")?.optJSONArray("runs").objs()
        val subtitle = sub.joinToString("") { it.optString("text") }
        val titleNav = card.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optJSONObject("navigationEndpoint")
        val tap = card.optJSONObject("onTap")
        val videoId = (titleNav?.optJSONObject("watchEndpoint") ?: tap?.optJSONObject("watchEndpoint"))?.optString("videoId").orEmpty()
        if (videoId.isNotEmpty()) {
            val artists = sub.filter { it.browseId().startsWith("UC") }.map { it.optString("text") }
                .ifEmpty {
                    sub.map { it.optString("text").trim() }
                        .filter { it.isNotEmpty() && it !in TOP_LABELS && it != "•" && !DURATION.matches(it) }.take(1)
                }
            val albumRun = sub.firstOrNull { it.browseId().startsWith("MPRE") }
            val album = albumRun?.optString("text").orEmpty()
            val duration = sub.asReversed().map { it.optString("text").trim() }.firstOrNull { DURATION.matches(it) }
                ?.let(::parseDuration) ?: 0L
            return YtResult.Track(
                remoteSong(videoId, title, artists.ifEmpty { listOf(UNKNOWN_ARTIST) }, album.ifEmpty { "YouTube Music" }, duration, thumb, albumRun?.browseId()?.ifEmpty { null }, card.isMusicVideo(videoId)),
            )
        }
        val be = titleNav?.optJSONObject("browseEndpoint") ?: tap?.optJSONObject("browseEndpoint") ?: return null
        val id = be.optString("browseId").ifEmpty { return null }
        val kind = kindOf(id, be.pageType()) ?: return null
        return YtResult.Entity(YtEntity(kind, if (kind == YtKind.PLAYLIST) id.removePrefix("VL") else id, title, subtitle, thumb))
    }

    private class Skipped(var unavailable: Int = 0, var duplicate: Int = 0)

    private fun parseSongs(root: JSONObject, out: MutableList<Song>, skipped: Skipped? = null, defaults: Defaults? = null) {
        for (r in root.findAll("musicResponsiveListItemRenderer")) {
            val videoId = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotEmpty() }
                ?: r.findAll("watchEndpoint").firstOrNull()?.optString("videoId")?.takeIf { it.isNotEmpty() }
                
            if (videoId == null) {
                skipped?.let { it.unavailable++ }
                continue
            }
            if (out.any { it.videoId == videoId }) {
                skipped?.let { it.duplicate++ }
                continue
            }
            val cols = r.optJSONArray("flexColumns")
            val title = cols.columnRuns(0).firstOrNull()?.optString("text").orEmpty()
            if (title.isEmpty()) {
                skipped?.let { it.unavailable++ }
                continue
            }
            val subRuns = cols.columnRuns(1)
            val artists = subRuns.filter { it.browseId().startsWith("UC") }.map { it.optString("text") }
                .ifEmpty {
                    defaults?.artists
                        ?: subRuns.firstOrNull()?.optString("text")?.takeIf { it.isNotBlank() && it != "Song" }?.let { listOf(it) }
                        ?: emptyList()
                }
            val albumRun = subRuns.firstOrNull { it.browseId().startsWith("MPRE") }
            val album = albumRun?.optString("text").orEmpty()
            val fixedText = r.optJSONArray("fixedColumns")?.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")?.optJSONObject("text")
            // Playlist rows carry the length as simpleText, older layouts as runs.
            var duration = (fixedText?.optString("simpleText")?.takeIf { it.isNotEmpty() }
                ?: fixedText?.optJSONArray("runs")?.optJSONObject(0)?.optString("text"))
                ?.let(::parseDuration) ?: 0L
            // Search rows put it last in the subtitle ("Song • Artist • Album • 3:45").
            if (duration == 0L) {
                duration = subRuns.asReversed().map { it.optString("text").trim() }
                    .firstOrNull { DURATION.matches(it) }?.let(::parseDuration) ?: 0L
            }
            // Last resort for layouts that move the length elsewhere in the row.
            if (duration == 0L) duration = findDuration(r)
            val thumb = r.thumbnails().lastOrNull()?.let(::upscale) ?: defaults?.thumb
            out += remoteSong(
                videoId, title, artists.ifEmpty { listOf(UNKNOWN_ARTIST) },
                album.ifEmpty { defaults?.album ?: "YouTube Music" }, duration, thumb,
                albumRun?.browseId()?.ifEmpty { null },
                r.isMusicVideo(videoId),
            )
        }
    }

    /** True for official and user-uploaded videos; album tracks are typed ATV. */
    private fun JSONObject.isMusicVideo(videoId: String): Boolean =
        findAll("watchEndpoint").filter { it.optString("videoId") == videoId }
            .flatMap { it.findAll("watchEndpointMusicConfig") }
            .any { it.optString("musicVideoType").let { t -> t == "MUSIC_VIDEO_TYPE_OMV" || t == "MUSIC_VIDEO_TYPE_UGC" } }

    private fun JSONArray?.columnRuns(i: Int, fixed: Boolean = false): List<JSONObject> {
        val col = this?.optJSONObject(i)?.optJSONObject(
            if (fixed) "musicResponsiveListItemFixedColumnRenderer" else "musicResponsiveListItemFlexColumnRenderer"
        ) ?: return emptyList()
        val runs = col.optJSONObject("text")?.optJSONArray("runs") ?: return emptyList()
        return List(runs.length()) { runs.getJSONObject(it) }
    }

    private fun JSONObject.browseId() =
        optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()

    private fun JSONObject.runsText(key: String): String {
        val runs = optJSONObject(key)?.optJSONArray("runs") ?: return ""
        return (0 until runs.length()).joinToString("") { runs.getJSONObject(it).optString("text") }
    }

    private fun JSONObject.thumbnails(): List<String> {
        val urls = ArrayList<String>()
        val arr = findArrays("thumbnails").firstOrNull() ?: return urls
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.optString("url")?.takeIf { it.isNotEmpty() }?.let { urls += it }
        return urls
    }

    private fun upscale(url: String) = url.replace(Regex("=w\\d+-h\\d+"), "=w544-h544")

    private fun parseDuration(s: String): Long {
        if (!DURATION.matches(s.trim())) return 0L
        var sec = 0L
        for (p in s.trim().split(':')) sec = sec * 60 + (p.toLongOrNull() ?: return 0L)
        return sec * 1000
    }

    /** First "m:ss" text anywhere in the row, skipping the title column (a song can be named like a time). */
    private fun findDuration(row: JSONObject): Long {
        fun walk(v: Any?, key: String): Long {
            when (v) {
                is String -> if (key == "text" || key == "simpleText") return parseDuration(v)
                is JSONObject -> for (k in v.keys()) walk(v.opt(k), k).let { if (it > 0) return it }
                is JSONArray -> for (i in (if (key == "flexColumns") 1 else 0) until v.length()) {
                    walk(v.opt(i), key).let { if (it > 0) return it }
                }
            }
            return 0L
        }
        return walk(row, "")
    }

    private fun JSONObject.tokenIn(): String? =
        findAll("nextContinuationData").firstOrNull()?.optString("continuation")?.takeIf { it.isNotEmpty() }
            ?: findAll("continuationCommand").firstOrNull()?.optString("token")?.takeIf { it.isNotEmpty() }

    /** Page scopes that hold the actual track list; suggestion/related shelves on the same page are ignored. */
    private fun JSONObject.songScopes(): List<JSONObject> =
        findAll("musicPlaylistShelfRenderer") + findAll("musicPlaylistShelfContinuation") + findAll("appendContinuationItemsAction")

    private fun JSONObject.continuation(): String? {
        for (scope in songScopes()) scope.tokenIn()?.let { return it }
        return tokenIn()
    }

    private fun parsePlaylistPage(root: JSONObject, out: MutableList<Song>, skipped: Skipped) {
        val scopes = root.songScopes()
        if (scopes.isEmpty()) parseSongs(root, out, skipped) else scopes.forEach { parseSongs(it, out, skipped) }
    }

    private fun JSONObject.findAll(key: String): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        fun walk(v: Any?) {
            when (v) {
                is JSONObject -> {
                    val keys = v.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val child = v.opt(k)
                        if (k == key && child is JSONObject) out += child
                        walk(child)
                    }
                }
                is JSONArray -> for (i in 0 until v.length()) walk(v.opt(i))
            }
        }
        walk(this)
        return out
    }

    private fun JSONObject.findArrays(key: String): List<JSONArray> {
        val out = ArrayList<JSONArray>()
        fun walk(v: Any?) {
            when (v) {
                is JSONObject -> {
                    val keys = v.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val child = v.opt(k)
                        if (k == key && child is JSONArray) out += child
                        walk(child)
                    }
                }
                is JSONArray -> for (i in 0 until v.length()) walk(v.opt(i))
            }
        }
        walk(this)
        return out
    }

    // ---- transport ----------------------------------------------------------------------

    private fun browse(body: JSONObject): JSONObject = post("browse", body)

    private fun bootstrap() {
        if (bootstrapped) return
        runCatching {
            val c = URL("$origin/").openConnection() as HttpURLConnection
            try {
                c.setRequestProperty("User-Agent", ua)
                if (auth.cookie.isNotEmpty()) c.setRequestProperty("Cookie", auth.cookie)
                c.connectTimeout = 10_000
                c.readTimeout = 15_000
                val html = c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
                Regex("\"INNERTUBE_CLIENT_VERSION\":\"([^\"]+)\"").find(html)?.let { clientVersion = it.groupValues[1] }
                Regex("\"INNERTUBE_API_KEY\":\"([^\"]+)\"").find(html)?.let { apiKey = it.groupValues[1] }
                Regex("\"VISITOR_DATA\":\"([^\"]+)\"").find(html)?.let { visitorData = it.groupValues[1] }
            } finally {
                c.disconnect()
            }
        }
        bootstrapped = true
    }

    private fun post(endpoint: String, extra: JSONObject, query: String = ""): JSONObject {
        bootstrap()
        val client = JSONObject()
            .put("clientName", "WEB_REMIX")
            .put("clientVersion", clientVersion)
            .put("hl", "en")
            .put("gl", Locale.getDefault().country.takeIf { it.length == 2 } ?: "US")
        visitorData?.let { client.put("visitorData", it) }
        val body = JSONObject(extra.toString()).put("context", JSONObject().put("client", client))
        val c = URL("$origin/youtubei/v1/$endpoint?prettyPrint=false&key=$apiKey$query").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", ua)
            c.setRequestProperty("Origin", origin)
            c.setRequestProperty("Referer", "$origin/")
            c.setRequestProperty("X-Origin", origin)
            c.setRequestProperty("X-Goog-AuthUser", "0")
            visitorData?.let { c.setRequestProperty("X-Goog-Visitor-Id", it) }
            if (auth.cookie.isNotEmpty()) {
                c.setRequestProperty("Cookie", auth.cookie)
                auth.authorization(origin)?.let { c.setRequestProperty("Authorization", it) }
            }
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code == 401 || code == 403) throw IllegalStateException("Not signed in or session expired ($code)")
            if (code !in 200..299) throw java.io.IOException("YouTube Music http $code")
            return JSONObject(c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8))
        } finally {
            c.disconnect()
        }
    }

    companion object {
        private const val MAX_PAGES = 15
        private const val CPN_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"
        private val DURATION = Regex("""\d{1,2}(:\d{2}){1,2}""")
        private const val UNKNOWN_ARTIST = "Unknown artist"
        private val ALBUM_HEADERS = listOf("musicResponsiveHeaderRenderer", "musicDetailHeaderRenderer")
        private val SUBSCRIBER_KEYS = listOf(
            "subscriberCountWithSubscribeText", "longSubscriberCountText", "shortSubscriberCountText", "subscriberCountText",
        )
        private val TYPE_WORDS = setOf("song", "video", "album", "single", "ep", "artist", "playlist", "podcast", "episode")
        private val TOP_LABELS = TYPE_WORDS.map { it.replaceFirstChar(Char::uppercase) }.toSet() + "EP"
        private val YEAR = Regex("""(19|20)\d{2}""")
        private val YEAR_IN = Regex("""\b(19|20)\d{2}\b""")
        private val TALLY = Regex("""[\d.,]+\s*[KMB]?\s+(plays|views|likes|songs|tracks|subscribers|hours?|minutes?|seconds?)\b.*""", RegexOption.IGNORE_CASE)
    }
}
