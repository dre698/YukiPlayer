@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui

import androidx.compose.runtime.withFrameNanos
import com.dre698.yuki.player.ui.screens.AiPlaylistLab
import com.dre698.yuki.player.ui.screens.LyricsMorph
import com.dre698.yuki.player.ui.screens.MORPH_EASING
import com.dre698.yuki.player.ui.screens.MORPH_MS
import com.dre698.yuki.player.ui.screens.HANDOFF_EPS
import com.dre698.yuki.player.ui.screens.smooth
import com.dre698.yuki.player.ui.screens.MorphSpots
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.dre698.yuki.player.ui.screens.SongArt
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import com.dre698.yuki.player.ui.screens.QueueSheetState
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.CompositionLocalProvider
import com.dre698.yuki.player.ui.components.LocalBackBlocked
import com.dre698.yuki.player.ui.components.UpdateHost
import com.dre698.yuki.player.ui.components.PredictiveSeekBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Brush
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import com.dre698.yuki.player.ui.theme.AlbumTheme
import com.dre698.yuki.player.ui.screens.ArtistSeparatorsScreen
import com.dre698.yuki.player.ui.screens.EqualizerScreen
import com.dre698.yuki.player.ui.screens.DeviceCapabilitiesScreen
import com.dre698.yuki.player.ui.screens.ExcludedFoldersScreen
import com.dre698.yuki.player.ui.screens.LyricsSourceOrderScreen
import com.dre698.yuki.player.ui.screens.YtAlbumScreen
import com.dre698.yuki.player.ui.screens.YtArtistScreen
import com.dre698.yuki.player.ui.screens.YtPlaylistScreen
import com.dre698.yuki.player.ui.screens.VideoPlayerHost
import com.dre698.yuki.player.ui.screens.VideoRequest
import com.dre698.yuki.player.ui.screens.YtReleasesScreen
import com.dre698.yuki.player.yt.YtKind
import com.dre698.yuki.player.yt.YtRef
import com.dre698.yuki.player.ui.screens.YtTab
import kotlinx.coroutines.launch
import android.widget.Toast
import com.dre698.yuki.player.data.ArtCache
import com.dre698.yuki.player.data.SortSpec
import com.dre698.yuki.player.data.Sorts
import androidx.compose.runtime.produceState
import com.dre698.yuki.player.yt.YtPlaylist
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import com.dre698.yuki.player.Shortcuts
import com.dre698.yuki.player.data.PlaylistStore
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.Album
import com.dre698.yuki.player.data.albumDisplayArtist
import com.dre698.yuki.player.data.Artist
import com.dre698.yuki.player.data.Folder
import com.dre698.yuki.player.data.Genre
import com.dre698.yuki.player.data.folderOf
import com.dre698.yuki.player.data.Playlist
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.yuki
import com.dre698.yuki.player.ui.components.FloatingNavBar
import com.dre698.yuki.player.ui.components.cornerShape
import com.dre698.yuki.player.ui.components.navBarCorner
import com.dre698.yuki.player.ui.components.smoothCornersEnabled
import com.dre698.yuki.player.ui.components.translated
import com.dre698.yuki.player.ui.components.NavDestination
import com.dre698.yuki.player.ui.screens.AddToPlaylistDialog
import com.dre698.yuki.player.ui.screens.AlbumsTab
import com.dre698.yuki.player.ui.screens.ArtistDetailScreen
import com.dre698.yuki.player.ui.screens.ArtistsTab
import com.dre698.yuki.player.ui.screens.DailyMixScreen
import com.dre698.yuki.player.ui.screens.RecentlyPlayedScreen
import com.dre698.yuki.player.ui.components.SongInfoSheet
import com.dre698.yuki.player.ui.components.TagEditorDialog
import com.dre698.yuki.player.ui.screens.FoldersTab
import com.dre698.yuki.player.ui.screens.GenresTab
import com.dre698.yuki.player.ui.screens.folderLabel
import com.dre698.yuki.player.ui.screens.DetailScreen
import com.dre698.yuki.player.ui.screens.FullPlayer
import com.dre698.yuki.player.ui.screens.HomeTab
import com.dre698.yuki.player.ui.screens.LibraryScreen
import com.dre698.yuki.player.ui.screens.LibraryActions
import com.dre698.yuki.player.ui.screens.MiniPlayer
import com.dre698.yuki.player.ui.screens.PlaylistsTab
import com.dre698.yuki.player.ui.screens.SettingsCategory
import com.dre698.yuki.player.ui.screens.SettingsCategoryScreen
import com.dre698.yuki.player.ui.screens.SettingsScreen
import com.dre698.yuki.player.ui.screens.StatsScreen
import com.dre698.yuki.player.ui.screens.StreamingSourcesScreen
import com.dre698.yuki.player.ui.screens.SongsTab
import com.dre698.yuki.player.ui.components.ArtistAvatar
import com.dre698.yuki.player.i18n.tr

private sealed interface Detail {
    data class OfAlbum(val id: Long) : Detail
    data class OfArtist(val name: String) : Detail
    /** [name] is blank for songs without a genre. */
    data class OfGenre(val name: String) : Detail
    data class OfFolder(val path: String) : Detail
    data class OfPlaylist(val id: String) : Detail
    data object Settings : Detail
    /** One page of settings, opened from the list on [Settings]. */
    data class SettingsPage(val category: SettingsCategory) : Detail
    data object Stats : Detail
    data object DailyMix : Detail
    data object Recent : Detail
    data object ArtistSeparators : Detail
    data object ExcludedFolders : Detail
    data object LyricsSourceOrder : Detail
    data object Equalizer : Detail
    data object PlaylistLab : Detail
    data object StreamingSources : Detail
    data object DeviceCapabilities : Detail
    /** The YouTube pages remember the page they were opened from, so back from an album returns to its artist. */
    data class OfYt(val id: String, val title: String, val from: Detail? = null, val video: Boolean = false) : Detail
    data class OfYtAlbum(val id: String, val title: String, val from: Detail? = null) : Detail
    data class OfYtArtist(val id: String, val name: String, val from: Detail? = null) : Detail
    data class OfYtReleases(val id: String, val params: String?, val title: String, val from: Detail? = null) : Detail
}

/** How deep a page sits: tabs, then detail pages, then settings pages, then the pages opened from those. */
private val Detail?.depth: Int
    get() = when (this) {
        null -> 0
        is Detail.SettingsPage -> 2
        Detail.ArtistSeparators, Detail.ExcludedFolders, Detail.LyricsSourceOrder, Detail.Equalizer, Detail.StreamingSources, Detail.DeviceCapabilities -> 3
        is Detail.OfYt -> 1 + from.depth
        is Detail.OfYtAlbum -> 1 + from.depth
        is Detail.OfYtArtist -> 1 + from.depth
        is Detail.OfYtReleases -> 1 + from.depth
        else -> 1
    }

private val Detail?.parent: Detail?
    get() = when (this) {
        is Detail.OfYt -> from
        is Detail.OfYtAlbum -> from
        is Detail.OfYtArtist -> from
        is Detail.OfYtReleases -> from
        is Detail.SettingsPage -> Detail.Settings
        Detail.ArtistSeparators, Detail.ExcludedFolders -> Detail.SettingsPage(SettingsCategory.LIBRARY)
        Detail.LyricsSourceOrder -> Detail.SettingsPage(SettingsCategory.LYRICS)
        Detail.Equalizer -> Detail.SettingsPage(SettingsCategory.PLAYBACK)
        Detail.StreamingSources -> Detail.SettingsPage(SettingsCategory.STREAMING)
        Detail.DeviceCapabilities -> Detail.SettingsPage(SettingsCategory.DEVELOPER)
        else -> null
    }

private val destinations = listOf(
    NavDestination("Home", Icons.Rounded.Home),
    NavDestination("Stream", Icons.Rounded.PlayCircle),
    NavDestination("Library", Icons.Rounded.LibraryMusic),
)

private val audioPermission: String
    get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

/** The song whose sheet is open, and what removes it from the playlist it was opened from, if any. */
private class InfoTarget(val song: Song, val onRemove: (() -> Unit)?)

@Composable
fun YukiRoot() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        RootContent()
    }
}

@Composable
private fun RootContent() {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
    }
    if (!granted) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(104.dp).clip(RoundedCornerShape(36.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.MusicNote, null, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(
                "Yuki Player",
                modifier = Modifier.padding(top = 24.dp),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                tr("Allow access to your audio files to build your library."),
                modifier = Modifier.padding(vertical = 16.dp),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(shapes = ButtonDefaults.shapes(), onClick = {
                val perms = buildList {
                    add(audioPermission)
                    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                }
                launcher.launch(perms.toTypedArray())
            }) { Text(tr("Grant access")) }
        }
        return
    }
    MainContent()
    UpdateHost()
}

@Composable
private fun MainContent() {
    val app = LocalContext.current.yuki
    val context = LocalContext.current
    LaunchedEffect(Unit) { app.reloadLibrary() }

    val songs by app.repo.songs.collectAsStateWithLifecycle()
    val playlists by app.playlists.playlists.collectAsStateWithLifecycle()
    val current by app.controller.currentSong.collectAsStateWithLifecycle()
    val playing by app.controller.isPlaying.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableIntStateOf(app.settings.startTab.flow.value.coerceIn(0, destinations.lastIndex)) }
    // The list shown inside Library: songs, albums, artists or playlists.
    var libTab by rememberSaveable { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<Detail?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    // Seekable, so the back gesture can drag a page transition by hand.
    val pageState = remember { SeekableTransitionState(tab to detail) }
    var draggingBack by remember { mutableStateOf(false) }
    LaunchedEffect(tab, detail) {
        pageState.animateTo(tab to detail)
        draggingBack = false
    }
    val scope = rememberCoroutineScope()
    // A tiny stop threshold: by default a spring stops when 1% is left and the pieces jump that last bit in one frame, which shows up as a snap at the end.
    val expansion = remember { Animatable(if (expanded) 1f else 0f, visibilityThreshold = 0.0002f) }
    // The mini player's card and the full player swap in one frame, like the lyrics page's pieces do (lyricsHandover): the full player is
    // opaque from its first frame and starts exactly on the mini card (same rectangle, corners, colour, and every shared piece at its
    // mini spot, size and colour), so the mini card is hidden the moment the player moves. Fading both over a slice of the morph made them
    // add up to less than solid (the library showed through) and drew every title, artist and bar twice at two different places.
    // Only the mini card's drop shadow is eased out over this slice of the morph, since the full player has none of its own.
    val handoffWidth = 0.08f
    val backAnim = remember { Animatable(0f) }
    var containerH by remember { mutableFloatStateOf(1f) }
    val sheetVisible by remember { derivedStateOf { expansion.value > 0.001f } }
    // The full player is composed a couple of frames before it opens, so the first frames of the morph are not spent building it.
    var warm by remember { mutableStateOf(false) }
    // Stays true from the tap (or the start of a drag) until the close has fully landed, so it does not flip at the moment the mini card and the
    // full player swap. Reading `sheetVisible` in composition made the whole root recompose in that very frame (the mini card's marquees were
    // rebuilt, the back-blocking local changed under every screen, ...), and the late frame showed up as a snap right at the end of the close.
    // The swap itself is now only graphicsLayer work, like the lyrics page's. [sheetVisible] stays for draw-time and non-composition checks.
    val playerActive by remember { derivedStateOf { warm || sheetVisible } }
    // [gesture] is true when the player is let go after a drag: then a spring carries on at the finger's speed. Taps, the back gesture and buttons use the same slow-start tween as the lyrics page (a spring is at its fastest in the first frames, which made every piece snap off).
    fun setExpanded(target: Boolean, velocity: Float = 0f, gesture: Boolean = false) {
        expanded = target
        scope.launch {
            if (target && !sheetVisible) {
                warm = true
                withFrameNanos { }
                withFrameNanos { }
            }
            val end = if (target) 1f else 0f
            if (gesture || target) {
                // Opening is a spring: quick off the mark, a touch under critical damping and softer stiffness so it settles instead of stopping rigidly. (The slow-start tween made opening feel sluggish.)
                expansion.animateTo(end, spring(dampingRatio = 0.88f, stiffness = 300f), initialVelocity = velocity)
            } else {
                // A shorter way (picked up half way) takes proportionally less time.
                val left = kotlin.math.abs(end - expansion.value).coerceIn(0.4f, 1f)
                expansion.animateTo(end, tween((MORPH_MS * left).toInt(), easing = MORPH_EASING))
            }
            if (!target) warm = false
        }
    }
    val sheetDrag = rememberDraggableState { delta ->
        scope.launch { expansion.snapTo((expansion.value - delta / containerH).coerceIn(0f, 1f)) }
    }
    val sheetDragModifier = Modifier.draggable(
        state = sheetDrag,
        orientation = Orientation.Vertical,
        onDragStarted = { warm = true },
        onDragStopped = { v ->
            val f = -v / containerH
            val target = when {
                f > 1.2f -> true
                f < -1.2f -> false
                else -> expansion.value > 0.5f
            }
            setExpanded(target, f, gesture = true)
        },
    )
    // The open player has its own drag: pulling up past fully expanded drags the queue sheet in under the finger.
    val queue = remember { QueueSheetState(scope) }
    // Where the mini player and its cover sit, and where the full player's cover will land: the morph runs between them.
    val spots = remember { MorphSpots() }
    val lyricsMorph = remember { LyricsMorph() }
    var miniRect by remember { mutableStateOf(Rect.Zero) }
    var miniArt by remember { mutableStateOf(Rect.Zero) }
    var fullBox by remember { mutableStateOf(Rect.Zero) }
    val playingNow by app.controller.isPlaying.collectAsStateWithLifecycle()
    // The flying cover is solid from its first frame, so the big picture has to be in memory before the player opens (else it would show the placeholder for a moment).
    val artContext = LocalContext.current.applicationContext
    val artPx by app.settings.artQuality.flow.collectAsStateWithLifecycle()
    LaunchedEffect(current?.id, artPx) { current?.let { ArtCache.load(artContext, it, artPx) } }
    SideEffect { if (queue.heightPx <= 0f) queue.heightPx = containerH }
    LaunchedEffect(Unit) { snapshotFlow { expansion.value >= 0.999f }.collect { queue.armed = it } }
    LaunchedEffect(playerActive) { if (!playerActive) queue.reset() }
    val queueVisible by remember { derivedStateOf { queue.open > 0f } }
    // The lyrics page owns vertical drags, so pulling up there must not open the queue.
    var lyricsOpen by remember { mutableStateOf(false) }
    val queueDrag = remember { booleanArrayOf(false) }
    val draggedDown = remember { booleanArrayOf(false) }
    val playerDrag = rememberDraggableState { delta ->
        when {
            queueDrag[0] -> queue.dragByPx(-delta)
            !draggedDown[0] && !lyricsOpen && expansion.value >= 0.999f && delta < 0f -> {
                queueDrag[0] = true
                queue.dragByPx(-delta)
            }
            !draggedDown[0] && expansion.value >= 0.999f && delta < 0f -> Unit
            else -> {
                draggedDown[0] = true
                scope.launch { expansion.snapTo((expansion.value - delta / containerH).coerceIn(0f, 1f)) }
            }
        }
    }
    val playerDragModifier = Modifier.draggable(
        state = playerDrag,
        orientation = Orientation.Vertical,
        onDragStarted = {
            queueDrag[0] = false
            draggedDown[0] = false
        },
        onDragStopped = { v ->
            if (queueDrag[0]) {
                queueDrag[0] = false
                queue.settle(v, fromOpen = false)
            } else if (draggedDown[0]) {
                val f = -v / containerH
                val target = when {
                    f > 1.2f -> true
                    f < -1.2f -> false
                    else -> expansion.value > 0.5f
                }
                setExpanded(target, f, gesture = true)
            }
        },
    )
    var addTarget by remember { mutableStateOf<Song?>(null) }
    var addBatch by remember { mutableStateOf<List<Song>?>(null) }
    var tagTarget by remember { mutableStateOf<Song?>(null) }
    var infoTarget by remember { mutableStateOf<InfoTarget?>(null) }

    val minTracks by app.settings.minTracksPerAlbum.flow.collectAsStateWithLifecycle()
    val groupByAlbumArtist by app.settings.groupByAlbumArtist.flow.collectAsStateWithLifecycle()
    val albums = remember(songs, minTracks, groupByAlbumArtist) {
        songs.groupBy { it.albumId }
            .filterValues { it.size >= minTracks }
            .map { (id, list) -> Album(id, list.first().album, albumDisplayArtist(list, groupByAlbumArtist), list.sortedBy { it.trackNo }) }
            .sortedBy { it.name.lowercase() }
    }
    val artists = remember(songs) {
        val byKey = LinkedHashMap<String, Pair<String, MutableList<Song>>>()
        for (song in songs) {
            for (name in song.artists.distinctBy { it.lowercase() }) {
                byKey.getOrPut(name.lowercase()) { name to mutableListOf() }.second += song
            }
        }
        byKey.values.map { (n, l) -> Artist(n, l) }.sortedBy { it.name.lowercase() }
    }
    val genres = remember(songs) {
        songs.groupBy { it.genre }
            .map { (name, list) -> Genre(name, list) }
            .sortedWith(compareBy<Genre>({ it.name.isBlank() }, { it.name.lowercase() }))
    }
    val folders = remember(songs) {
        songs.mapNotNull { s -> folderOf(s.path)?.let { it to s } }
            .groupBy({ it.first }, { it.second })
            .map { (path, list) -> Folder(path, list) }
            .sortedBy { it.name.lowercase() }
    }
    val songsById = remember(songs) { songs.associateBy { it.id } }
    // Songs for the playlist covers: on the device, and the YouTube Music ones kept in playlists.
    val coverSongs = remember(songsById, playlists) { songsById + app.yt.remote.all().associateBy { it.id } }

    // Each library tab keeps its own order, saved across launches.
    val songSortRaw by app.settings.songSort.flow.collectAsStateWithLifecycle()
    val albumSortRaw by app.settings.albumSort.flow.collectAsStateWithLifecycle()
    val artistSortRaw by app.settings.artistSort.flow.collectAsStateWithLifecycle()
    val playlistSortRaw by app.settings.playlistSort.flow.collectAsStateWithLifecycle()
    val songSort = SortSpec.parse(songSortRaw, Sorts.songs)
    val albumSort = SortSpec.parse(albumSortRaw, Sorts.albums)
    val artistSort = SortSpec.parse(artistSortRaw, Sorts.artists)
    val playlistSort = SortSpec.parse(playlistSortRaw, Sorts.playlists)
    val sortedSongs = remember(songs, songSortRaw) { Sorts.sortSongs(songs, songSort) }
    val sortedAlbums = remember(albums, albumSortRaw) { Sorts.sortAlbums(albums, albumSort) }
    val sortedArtists = remember(artists, artistSortRaw) { Sorts.sortArtists(artists, artistSort) }
    val sortedPlaylists = remember(playlists, playlistSortRaw) { Sorts.sortPlaylists(playlists, playlistSort) }

    val favoritesRequested by Shortcuts.favoritesRequested.collectAsStateWithLifecycle()
    LaunchedEffect(favoritesRequested) {
        if (!favoritesRequested) return@LaunchedEffect
        if (playlists.any { it.id == PlaylistStore.FAVORITES_ID }) {
            if (expanded) setExpanded(false)
            tab = destinations.lastIndex
            detail = Detail.OfPlaylist(PlaylistStore.FAVORITES_ID)
        } else {
            Toast.makeText(context, tr("No favorites yet"), Toast.LENGTH_SHORT).show()
        }
        Shortcuts.favoritesRequested.value = false
    }

    /** Opens a YouTube album, artist or playlist on top of the page that is showing. */
    fun openYt(ref: YtRef) {
        val from = detail
        detail = when (ref.kind) {
            YtKind.ALBUM -> Detail.OfYtAlbum(ref.id, ref.title, from)
            YtKind.ARTIST -> Detail.OfYtArtist(ref.id, ref.title, from)
            YtKind.PLAYLIST -> Detail.OfYt(ref.id, ref.title, from, ref.video)
            YtKind.RELEASES -> Detail.OfYtReleases(ref.id, ref.params, ref.title, from)
        }
    }

    val actions = remember(app) {
        LibraryActions(
            onPlay = { list, i ->
                val song = list.getOrNull(i)
                if (song?.isVideo == true) VideoRequest.song = song else app.controller.play(list, i)
            },
            onShuffle = { list -> app.controller.playShuffled(list) },
            onPlayNext = { app.controller.playNext(it) },
            onEnqueue = { app.controller.enqueue(it) },
            onAddToPlaylist = { addTarget = it },
            onPlayNextAll = { app.controller.playNextAll(it) },
            onEnqueueAll = { app.controller.enqueueAll(it) },
            onAddAllToPlaylist = { addBatch = it },
            onSongsDeleted = { scope.launch { app.repo.refresh() } },
            onEditTags = { tagTarget = it },
            onSongInfo = { song, remove -> infoTarget = InfoTarget(song, remove) },
            onDownload = { app.downloads.enqueue(it) },
            onOpenYtArtist = { name ->
                scope.launch {
                    val id = runCatching { app.yt.findArtist(name) }.getOrNull()
                    if (id == null) {
                        Toast.makeText(context, tr("Couldn't find this artist"), Toast.LENGTH_SHORT).show()
                    } else {
                        tab = 1
                        openYt(YtRef(YtKind.ARTIST, id, name))
                    }
                }
            },
            onOpenYtAlbum = { id, title ->
                tab = 1
                openYt(YtRef(YtKind.ALBUM, id, title))
            },
        )
    }

    // The floating bar and mini player sit on top of the content, so lists need room below them.
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val compactBars by app.settings.compactBars.flow.collectAsStateWithLifecycle()
    val smoothCorners = smoothCornersEnabled()
    val navCorner = navBarCorner(compactBars)
    val fullWidthNav by app.settings.navFullWidth.flow.collectAsStateWithLifecycle()
    // A floating bar keeps a gap under it; a full width one sits on the screen edge.
    val barGap = if (fullWidthNav) 0.dp else 12.dp
    val barEdge = if (fullWidthNav) 0.dp else 12.dp
    val barBlock = navInset + barGap + if (compactBars) 56.dp else 64.dp
    val bottomPadding = barBlock + if (current != null) (if (compactBars) 84.dp else 100.dp) else 16.dp

    // Back from another tab drags the page transition to Home. Declared before the pages so a search bar
    // inside them keeps the gesture while it is open.
    PredictiveSeekBack(
        state = pageState,
        enabled = !playerActive && detail == null && tab != 0,
        from = tab to detail,
        to = 0 to detail,
        onDragging = { draggingBack = it },
        onBack = { tab = 0 },
    )

    Box(Modifier.fillMaxSize().onSizeChanged { containerH = it.height.toFloat().coerceAtLeast(1f) }) {
        CompositionLocalProvider(LocalBackBlocked provides playerActive) {
        rememberTransition(pageState, label = "menu").AnimatedContent(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            transitionSpec = {
                // Tabs slide by their order in the bar; detail pages come in from the right and leave back to it.
                val back = if (targetState.first != initialState.first) {
                    targetState.first < initialState.first
                } else {
                    targetState.second.depth < initialState.second.depth
                }
                val transform = if (back && draggingBack) {
                    // Linear, so the page stays under the finger: it shrinks away and uncovers the one before.
                    val drag = tween<IntOffset>(300, easing = LinearEasing)
                    slideInHorizontally(drag) { -it / 4 } togetherWith
                        slideOutHorizontally(drag) { it } + scaleOut(tween(300, easing = LinearEasing), targetScale = 0.85f)
                } else {
                    val dir = if (back) -1 else 1
                    // Same spring as the YukiSU pager: it starts fast and settles without bouncing.
                    val slide = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, IntOffset.VisibilityThreshold)
                    slideInHorizontally(slide) { it * dir } togetherWith slideOutHorizontally(slide) { -it * dir }
                }
                transform.apply { targetContentZIndex = targetState.second.depth.toFloat() }
            },
        ) { (shownTab, d) ->
            val corner by transition.animateDp({ tween(100) }, label = "corner") {
                if (it == EnterExitState.PostExit && draggingBack) 32.dp else 0.dp
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        shape = RoundedCornerShape(corner)
                        clip = corner > 0.dp
                    }
                    .background(MaterialTheme.colorScheme.background),
            ) {
            when {
                d is Detail.OfAlbum -> {
                    val a = albums.firstOrNull { it.id == d.id }
                    DetailScreen(a?.name.orEmpty(), a?.artist.orEmpty(), a?.songs.orEmpty(), current?.id, playing, actions, bottomPadding, { detail = null })
                }
                d is Detail.OfGenre -> {
                    val g = genres.firstOrNull { it.name == d.name }
                    val list = g?.songs.orEmpty()
                    DetailScreen(
                        d.name.ifBlank { tr("Unknown genre") }, "${list.size} ${tr("songs")}", list,
                        current?.id, playing, actions, bottomPadding, { detail = null },
                    )
                }
                d is Detail.OfFolder -> {
                    val f = folders.firstOrNull { it.path == d.path }
                    val list = f?.songs.orEmpty()
                    DetailScreen(
                        f?.name.orEmpty(), folderLabel(d.path), list,
                        current?.id, playing, actions, bottomPadding, { detail = null },
                    )
                }
                d is Detail.OfArtist -> {
                    val a = artists.firstOrNull { it.name.equals(d.name, ignoreCase = true) }
                    ArtistDetailScreen(
                        name = d.name,
                        songs = a?.songs.orEmpty(),
                        currentId = current?.id,
                        isPlaying = playing,
                        actions = actions,
                        bottomPadding = bottomPadding,
                        onBack = { detail = null },
                    )
                }
                d is Detail.OfYt -> YtPlaylistScreen(d.id, d.title, current?.id, playing, actions, bottomPadding, d.video) { detail = d.from }
                d is Detail.OfYtAlbum -> YtAlbumScreen(d.id, d.title, current?.id, playing, actions, bottomPadding, { openYt(it) }) { detail = d.from }
                d is Detail.OfYtArtist -> YtArtistScreen(d.id, d.name, current?.id, playing, actions, bottomPadding, { openYt(it) }) { detail = d.from }
                d is Detail.OfYtReleases -> YtReleasesScreen(d.id, d.params, d.title, bottomPadding, { openYt(it) }) { detail = d.from }
                d is Detail.DailyMix -> DailyMixScreen(songs, current?.id, playing, actions, bottomPadding) { detail = null }
                d is Detail.Recent -> RecentlyPlayedScreen(songs, current?.id, playing, actions, bottomPadding) { detail = null }
                d is Detail.Stats -> StatsScreen(songs, current?.id, actions, bottomPadding) { detail = null }
                d is Detail.Settings -> SettingsScreen(
                    bottomPadding,
                    onOpenCategory = { detail = Detail.SettingsPage(it) },
                    onBack = { detail = null },
                )
                d is Detail.SettingsPage -> SettingsCategoryScreen(
                    d.category,
                    bottomPadding,
                    onOpenArtistSeparators = { detail = Detail.ArtistSeparators },
                    onOpenExcludedFolders = { detail = Detail.ExcludedFolders },
                    onOpenLyricsSourceOrder = { detail = Detail.LyricsSourceOrder },
                    onOpenEqualizer = { detail = Detail.Equalizer },
                    onOpenStreamingSources = { detail = Detail.StreamingSources },
                    onOpenDeviceCapabilities = { detail = Detail.DeviceCapabilities },
                    onBack = { detail = Detail.Settings },
                )
                d is Detail.ArtistSeparators -> ArtistSeparatorsScreen(bottomPadding) { detail = d.parent }
                d is Detail.ExcludedFolders -> ExcludedFoldersScreen(bottomPadding) { detail = d.parent }
                d is Detail.LyricsSourceOrder -> LyricsSourceOrderScreen(bottomPadding) { detail = d.parent }
                d is Detail.Equalizer -> EqualizerScreen(bottomPadding) { detail = d.parent }
                d is Detail.PlaylistLab -> AiPlaylistLab(
                    pool = remember(coverSongs) { coverSongs.values.filter { it.videoId == null } },
                    bottomPadding = bottomPadding,
                    onBack = { detail = null },
                ) { name, songs ->
                    detail = Detail.OfPlaylist(app.playlists.create(name, songs.map { it.id }).id)
                }
                d is Detail.StreamingSources -> StreamingSourcesScreen(bottomPadding) { detail = d.parent }
                d is Detail.DeviceCapabilities -> DeviceCapabilitiesScreen(bottomPadding) { detail = d.parent }
                d is Detail.OfPlaylist -> {
                    val p = playlists.firstOrNull { it.id == d.id }
                    val remoteById = app.yt.remote.all().associateBy { it.id }
                    val list = p?.songIds.orEmpty().mapNotNull { songsById[it] ?: remoteById[it] }
                    DetailScreen(
                        p?.name.orEmpty(), "${list.size} ${tr("songs")}", list, current?.id, playing, actions, bottomPadding,
                        onBack = { detail = null },
                        onRemove = { s -> p?.let { app.playlists.removeSong(it.id, s.id) } },
                    )
                }
                shownTab == 0 -> HomeTab(
                    songs, current?.id, playing, actions, bottomPadding,
                    onOpenStats = { detail = Detail.Stats },
                    onOpenDailyMix = { detail = Detail.DailyMix },
                    onOpenRecent = { detail = Detail.Recent },
                ) { detail = Detail.Settings }
                shownTab == 1 -> YtTab(bottomPadding, current?.id, playing, actions) { openYt(it) }
                else -> LibraryScreen(
                    initialTab = libTab,
                    onTabChange = { libTab = it },
                    onOpenSettings = { detail = Detail.Settings },
                    pages = listOf<@Composable () -> Unit>(
                        {
                            SongsTab(
                                sortedSongs, current?.id, playing, actions, bottomPadding,
                                sort = songSort,
                                onSort = { app.settings.songSort.set(it.encode()) },
                                compact = true,
                            )
                        },
                        {
                            AlbumsTab(
                                sortedAlbums, bottomPadding,
                                sort = albumSort,
                                onSort = { app.settings.albumSort.set(it.encode()) },
                                compact = true,
                            ) { detail = Detail.OfAlbum(it.id) }
                        },
                        {
                            ArtistsTab(
                                sortedArtists, bottomPadding,
                                sort = artistSort,
                                onSort = { app.settings.artistSort.set(it.encode()) },
                                compact = true,
                            ) { detail = Detail.OfArtist(it.name) }
                        },
                        {
                            PlaylistsTab(
                                playlists = sortedPlaylists,
                                sort = playlistSort,
                                onSort = { app.settings.playlistSort.set(it.encode()) },
                                bottomPadding = bottomPadding,
                                onOpen = { detail = Detail.OfPlaylist(it.id) },
                                onCreate = { app.playlists.create(it) },
                                onDelete = { app.playlists.delete(it.id) },
                                compact = true,
                                songsById = coverSongs,
                                onCreateWithAi = { detail = Detail.PlaylistLab },
                            )
                        },
                        { GenresTab(genres, bottomPadding) { detail = Detail.OfGenre(it.name) } },
                        { FoldersTab(folders, bottomPadding) { detail = Detail.OfFolder(it.path) } },
                    ),
                )
            }
            }
        }
        }

        // Lists fade out behind the docked bars instead of showing through between them.
        val background = MaterialTheme.colorScheme.background
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(bottomPadding + 24.dp)
                .background(Brush.verticalGradient(0f to background.copy(alpha = 0f), 0.6f to background)),
        )

        current?.let { s ->
            AlbumTheme(s) {
                MiniPlayer(
                    s,
                    onExpand = { setExpanded(true) },
                    compact = compactBars,
                    onArtBounds = { miniArt = it },
                    spots = spots,
                    morphing = playerActive,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = barEdge, end = barEdge, bottom = barBlock + 2.dp)
                        .then(if (fullWidthNav) Modifier else Modifier.widthIn(max = 400.dp))
                        .onGloballyPositioned { miniRect = it.boundsInRoot() }
                        // The full player takes over from the first frame: its title, artist, bar, buttons and cover are the mini player's own pieces moved, so the mini one must not show next to them.
                        // Switched, not faded: the full player already sits on it, solid and identical, so there is nothing to blend.
                        .graphicsLayer { alpha = if (expansion.value > HANDOFF_EPS) 0f else 1f }
                        .then(sheetDragModifier),
                )
            }
        }

        FloatingNavBar(
            destinations = destinations,
            selectedIndex = tab.coerceIn(0, destinations.lastIndex),
            onSelect = {
                tab = it
                detail = null
            },
            attached = current != null,
            compact = compactBars,
            fullWidth = fullWidthNav,
            bottomInset = navInset,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = barEdge, end = barEdge, bottom = if (fullWidthNav) 0.dp else navInset + 12.dp)
                .graphicsLayer { translationY = expansion.value * (navInset.toPx() + 100.dp.toPx()) },
        )

        if (playerActive && current != null) {
            AlbumTheme(current) {
                FullPlayer(
                    onCollapse = { setExpanded(false) },
                    queue = queue,
                    onSongInfo = { infoTarget = InfoTarget(it, null) },
                    onLyricsOpenChange = { lyricsOpen = it },
                    onOpenArtist = { name ->
                        setExpanded(false)
                        if (current?.videoId != null) {
                            // A YouTube song's artist has no entry in the offline library.
                            actions.onOpenYtArtist(name)
                        } else {
                            tab = 2
                            libTab = 2
                            detail = Detail.OfArtist(name)
                        }
                    },
                    onOpenAlbum = { s ->
                        setExpanded(false)
                        if (s.videoId != null) {
                            val id = s.albumBrowseId
                            if (id == null) {
                                scope.launch {
                                    val found = runCatching { app.yt.albumOf(s) }.getOrNull()
                                    if (found == null) {
                                        Toast.makeText(context, tr("Couldn't find this album"), Toast.LENGTH_SHORT).show()
                                    } else {
                                        actions.onOpenYtAlbum(found.first, found.second)
                                    }
                                }
                            } else {
                                actions.onOpenYtAlbum(id, s.album)
                            }
                        } else if (s.albumId != 0L) {
                            tab = 2
                            libTab = 1
                            detail = Detail.OfAlbum(s.albumId)
                        }
                    },
                    expansion = { expansion.value },
                    hideArt = { expansion.value < 0.999f && !miniArt.isEmpty && !fullBox.isEmpty },
                    onArtBox = { fullBox = it },
                    spots = spots,
                    lyricsMorph = lyricsMorph,
                    modifier = Modifier
                        .graphicsLayer {
                            val f = expansion.value
                            val b = backAnim.value
                            val sc = 1f - 0.1f * b
                            translationY = b * 24.dp.toPx()
                            scaleX = sc
                            scaleY = sc
                            // The player is laid out full size and only revealed through a rectangle that grows from the mini player.
                            val m = miniRect
                            val w = size.width
                            val h = size.height
                            val l0 = if (m.isEmpty) 0f else m.left
                            val t0 = if (m.isEmpty) h else m.top
                            val r0 = if (m.isEmpty) w else m.right
                            val b0 = if (m.isEmpty) h else m.bottom
                            val miniCorner = navCorner.toPx()
                            // At 0 it is only being warmed up: nothing is drawn and nothing takes touches.
                            shape = if (f <= HANDOFF_EPS) RevealShape(0f, 0f, 0f, 0f, 0f, 0f, false) else RevealShape(
                                mix(l0, 0f, f), mix(t0, 0f, f), mix(r0, w, f), mix(b0, h, f),
                                top = (mix(miniCorner, 0f, f) + b * 32.dp.toPx()).coerceAtLeast(0f),
                                bottom = b * 32.dp.toPx(),
                                smooth = smoothCorners,
                            )
                            // Solid from the first frame (see handoffWidth); only the mini card's shadow is carried over and eased out.
                            alpha = 1f
                            shadowElevation = 6.dp.toPx() * (1f - smooth((f / handoffWidth).coerceIn(0f, 1f)))
                            clip = true
                        }
                        .then(playerDragModifier),
                )
            }
        }
        // The cover flies from the mini player to its place in the full player and back, instead of fading twice.
        if (current != null && playerActive && !miniArt.isEmpty && !fullBox.isEmpty) {
            val d = LocalDensity.current
            val artScale = if (playingNow) 1f else 0.94f
            val side = minOf(fullBox.width, fullBox.height) * artScale
            val fullLeft = fullBox.center.x - side / 2f
            val fullTop = fullBox.center.y - side / 2f
            val miniSide = miniArt.width
            val miniR = if (playingNow) miniSide / 2f else with(d) { (if (compactBars) 14.dp else 16.dp).toPx() }
            val fullR = with(d) { (if (playingNow) 28.dp else 20.dp).toPx() }
            // With the lyrics page open the cover rests in its small round spot instead of the big one.
            val pill = lyricsMorph.pillArt
            AlbumTheme(current) {
                SongArt(
                    current,
                    Modifier
                        .align(Alignment.TopStart)
                        .size(with(d) { side.toDp() })
                        .graphicsLayer {
                            val f = expansion.value
                            val q = if (pill.isEmpty) 0f else lyricsMorph.source().coerceIn(0f, 1f)
                            val endLeft = mix(fullLeft, pill.left, q)
                            val endTop = mix(fullTop, pill.top, q)
                            val endK = mix(1f, if (pill.isEmpty) 1f else pill.width / side, q)
                            val endR = mix(fullR, if (pill.isEmpty) fullR else pill.width / 2f, q)
                            val k = mix(miniSide / side, endK, f)
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = mix(miniArt.left, endLeft, f)
                            translationY = mix(miniArt.top, endTop, f)
                            scaleX = k
                            scaleY = k
                            // The corner is set before scaling, so it is divided by the scale to land on the right size.
                            shape = RoundedCornerShape(mix(miniR, endR, f.coerceIn(0f, 1f)) / k)
                            clip = true
                            // The same shadow the carousel's cover has at rest, grown in as the player opens and faded out as the cover moves to the lyrics page, so the hand-over does not pop it in or out.
                            shadowElevation = 16.dp.toPx() * f.coerceIn(0f, 1f) * (1f - q)
                            // At rest the carousel (q = 0) or the lyrics page's own cover (q = 1) is what shows.
                            // Near the mini player it is solid and sits on the mini cover's own spot, so the swap with the mini player's cover is invisible.
                            alpha = if (f <= HANDOFF_EPS || (f >= 0.999f && (q <= 0.001f || q >= 0.999f))) 0f else 1f
                        },
                    RectangleShape,
                    px = artPx,
                )
            }
        }
        addTarget?.let { song ->
            val ctx = LocalContext.current
            val loggedIn by app.yt.auth.loggedIn.collectAsStateWithLifecycle()
            val videoId = song.videoId
            val showYt = videoId != null && loggedIn
            val ytLists by produceState<List<YtPlaylist>?>(null, song.id, showYt) {
                value = if (showYt) {
                    runCatching { app.yt.playlists().filter { it.id != "LM" } }.getOrDefault(emptyList())
                } else null
            }
            AddToPlaylistDialog(
                playlists = playlists,
                onDismiss = { addTarget = null },
                onPick = { p: Playlist -> app.playlists.addSong(p.id, song.id); addTarget = null },
                onCreate = { name -> app.playlists.addSong(app.playlists.create(name).id, song.id); addTarget = null },
                showYt = showYt,
                ytPlaylists = ytLists,
                onPickYt = { p ->
                    addTarget = null
                    if (videoId != null) scope.launch {
                        runCatching { app.yt.addToPlaylist(p.id, videoId) }
                            .onSuccess { Toast.makeText(ctx, tr("Added to the YouTube Music playlist"), Toast.LENGTH_SHORT).show() }
                            .onFailure { Toast.makeText(ctx, tr("Couldn't add to that YouTube Music playlist"), Toast.LENGTH_SHORT).show() }
                    }
                },
            )
        }
    }

    addBatch?.let { songs ->
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { addBatch = null },
            onPick = { p: Playlist -> songs.forEach { app.playlists.addSong(p.id, it.id) }; addBatch = null },
            onCreate = { name ->
                val created = app.playlists.create(name)
                songs.forEach { app.playlists.addSong(created.id, it.id) }
                addBatch = null
            },
        )
    }

    VideoPlayerHost()

    infoTarget?.let { target ->
        val song = target.song
        SongInfoSheet(
            song = song,
            onDismiss = { infoTarget = null },
            onEditTags = { infoTarget = null; tagTarget = it },
            onPlay = { if (it.isVideo) VideoRequest.song = it else app.controller.play(listOf(it), 0) },
            onPlayNext = { actions.onPlayNext(it) },
            onEnqueue = { actions.onEnqueue(it) },
            onAddToPlaylist = { addTarget = it },
            onDeleted = {
                infoTarget = null
                scope.launch { app.repo.refresh() }
            },
            onGoToArtist = if (song.videoId != null) {
                { infoTarget = null; actions.onOpenYtArtist(song.artists.firstOrNull() ?: song.artist) }
            } else null,
            onDownload = if (song.videoId != null) {
                { infoTarget = null; actions.onDownload(song) }
            } else null,
            onRemoveFromPlaylist = target.onRemove?.let { remove -> { infoTarget = null; remove() } },
        )
    }

    tagTarget?.let { song ->
        TagEditorDialog(
            song = song,
            onDismiss = { tagTarget = null },
            onSaved = { scope.launch { app.repo.refresh() } },
        )
    }

    PredictiveSeekBack(
        state = pageState,
        enabled = !playerActive && detail != null,
        from = tab to detail,
        to = tab to detail.parent,
        onDragging = { draggingBack = it },
        onBack = { detail = detail.parent },
    )
    PredictiveBackHandler(enabled = playerActive && !queueVisible) { progress ->
        try {
            progress.collect { backAnim.snapTo(it.progress) }
            setExpanded(false)
            scope.launch { backAnim.animateTo(0f, tween(250)) }
        } catch (e: CancellationException) {
            scope.launch { backAnim.animateTo(0f, tween(200)) }
        }
    }

}

private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** A rounded rectangle at any position inside the layer; the morph uses it to reveal the player from the mini player's bounds. */
private class RevealShape(
    private val l: Float,
    private val t: Float,
    private val r: Float,
    private val b: Float,
    private val top: Float,
    private val bottom: Float,
    private val smooth: Boolean,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = r - l
        val h = b - t
        if (!smooth || w <= 0f || h <= 0f) {
            return Outline.Rounded(RoundRect(l, t, r, b, CornerRadius(top), CornerRadius(top), CornerRadius(bottom), CornerRadius(bottom)))
        }
        // The squircle is built for a rectangle at the origin and then moved into place.
        val limit = minOf(w, h) / 2f
        val topDp = with(density) { top.coerceAtMost(limit).toDp() }
        val bottomDp = with(density) { bottom.coerceAtMost(limit).toDp() }
        return cornerShape(true, topDp, topDp, bottomDp, bottomDp)
            .createOutline(Size(w, h), layoutDirection, density)
            .translated(l, t)
    }
}
