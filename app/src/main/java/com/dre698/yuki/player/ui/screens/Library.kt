@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.screens

import androidx.compose.material.icons.rounded.FileOpen
import com.dre698.yuki.player.ui.components.ExpressiveTextField
import com.dre698.yuki.player.ui.components.LocalBackBlocked
import com.dre698.yuki.player.ui.components.PredictiveAlertDialog
import com.dre698.yuki.player.ui.components.predictiveShrink
import com.dre698.yuki.player.ui.components.rememberBackProgress
import com.dre698.yuki.player.ui.components.segment
import com.dre698.yuki.player.ui.components.ExpressiveSearchField
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import com.dre698.yuki.player.ui.components.ExpressiveMenuItem
import com.dre698.yuki.player.ui.components.ExpressiveMenu
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.foundation.Image
import androidx.compose.material.icons.rounded.Close
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.platform.LocalContext
import com.dre698.yuki.player.ui.components.MarqueeText
import com.dre698.yuki.player.ui.components.PlaylistCover
import com.dre698.yuki.player.ui.components.MultiSelectionSheet
import com.dre698.yuki.player.ui.components.SelectionActionRow
import com.dre698.yuki.player.ui.components.SelectionCountPill
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.ui.draw.scale
import com.dre698.yuki.player.ui.components.SongSelection
import com.dre698.yuki.player.ui.components.rememberSongSelection
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.dre698.yuki.player.yt.YtPlaylist
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Favorite
import com.dre698.yuki.player.data.PlaylistStore
import com.dre698.yuki.player.data.SortSpec
import com.dre698.yuki.player.data.Sorts
import com.dre698.yuki.player.ui.components.FastScrollLazyColumn
import com.dre698.yuki.player.ui.components.FastScrollLazyGrid
import com.dre698.yuki.player.ui.components.SortButton
import androidx.compose.material.icons.rounded.MoreVert
import com.dre698.yuki.player.ui.components.shareSong
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dre698.yuki.player.data.Album
import com.dre698.yuki.player.data.Artist
import com.dre698.yuki.player.data.Folder
import com.dre698.yuki.player.data.Genre
import com.dre698.yuki.player.data.Playlist
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.yuki
import com.dre698.yuki.player.data.formatTime
import com.dre698.yuki.player.data.rememberSongArt
import com.dre698.yuki.player.ui.components.ArtistAvatar
import com.dre698.yuki.player.i18n.tr

class LibraryActions(
    val onPlay: (List<Song>, Int) -> Unit,
    val onShuffle: (List<Song>) -> Unit,
    val onPlayNext: (Song) -> Unit,
    val onEnqueue: (Song) -> Unit,
    val onAddToPlaylist: (Song) -> Unit,
    val onDownload: (Song) -> Unit = {},
    /** Opens the YouTube Music page of an artist, by name; used from the menu of YouTube songs. */
    val onOpenYtArtist: (String) -> Unit = {},
    /** Opens the YouTube Music page of an album, by its browse id and title. */
    val onOpenYtAlbum: (String, String) -> Unit = { _, _ -> },
    /** Opens the tag editor; only offered for songs stored on the phone. */
    val onEditTags: (Song) -> Unit = {},
    /** Opens the sheet of a song (its actions and details); [onRemove] adds "remove from playlist" to it. */
    val onSongInfo: (Song, (() -> Unit)?) -> Unit = { _, _ -> },
    /** Batch versions used when several songs are picked; the lists are in the order they were picked. */
    val onPlayNextAll: (List<Song>) -> Unit = {},
    val onEnqueueAll: (List<Song>) -> Unit = {},
    val onAddAllToPlaylist: (List<Song>) -> Unit = {},
    /** Called after several songs were deleted from the device, so the library can reload. */
    val onSongsDeleted: () -> Unit = {},
)

@Composable
fun SongArt(
    song: Song?,
    modifier: Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    px: Int = 192,
) {
    val art by rememberSongArt(song, px)
    Box(
        modifier.clip(shape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = art
        if (bmp != null) {
            Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Bold,
    )
}

/** Scroll bar bubble that shows the first letter of the text at an item index. */
private fun letterLabel(text: (Int) -> String?): (Int) -> String? = { i -> text(i)?.let { Sorts.letterOf(it) } }

/** Big title with a count underneath, the same header the Songs tab uses. */
@Composable
fun ScreenHeader(title: String, subtitle: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(start = 20.dp, top = 16.dp, bottom = 12.dp)) {
            Text(title, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

/** Slim row used by the tabs inside the Library screen, where the screen itself carries the title. */
@Composable
private fun CompactHeader(label: String, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        trailing()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    actions: LibraryActions,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(24.dp),
    /** Off where the cover is already shown by a header, like the songs of an album. */
    showArt: Boolean = true,
    /** When given, a long press picks the song and, once any song is picked, a tap picks or drops it. */
    selection: SongSelection? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val selecting = selection?.active == true
    val selected = selection?.isSelected(song.id) == true
    // Picked songs look like PixelPlayer's: a secondary container with a primary border, shrunk a little, and the cover covered by the number.
    val pickProgress by animateFloatAsState(if (selected) 1f else 0f, tween(250), label = "pick")
    val pickScale by animateFloatAsState(if (selected) 0.98f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow), label = "pick scale")
    val baseContainer = if (isCurrent) scheme.secondaryContainer else scheme.surfaceContainer
    val container by animateColorAsState(if (selected) scheme.secondaryContainer else baseContainer, tween(250), label = "container")
    val tint by animateColorAsState(if (selected || isCurrent) scheme.onSecondaryContainer else scheme.onSurface, tween(250), label = "tint")
    val rowShape = if (isCurrent) RoundedCornerShape(36.dp) else shape
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp)
            .scale(pickScale)
            // The playing song breaks out of its group as a pill.
            .clip(rowShape)
            .background(container)
            .then(if (pickProgress > 0.001f) Modifier.border(2.5.dp * pickProgress, scheme.primary.copy(alpha = pickProgress), rowShape) else Modifier)
            .combinedClickable(
                onClick = { if (selecting) selection.toggle(song.id) else onClick() },
                onLongClick = selection?.let { s -> { s.toggle(song.id) } },
            )
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showArt) {
            val artShape = RoundedCornerShape(if (isCurrent && isPlaying) 26.dp else 16.dp)
            Box(contentAlignment = Alignment.Center) {
                SongArt(song, Modifier.size(52.dp), artShape)
                if (pickProgress > 0.001f) {
                    // The number is the place of the song in the order it was picked.
                    Box(
                        Modifier.size(52.dp).clip(artShape).background(scheme.primary.copy(alpha = 0.7f * pickProgress)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${selection?.position(song.id) ?: 0}",
                            color = scheme.onPrimary.copy(alpha = pickProgress),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
        } else {
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            // The playing song scrolls its title and artists when they are too long, like PixelPlayer's.
            if (isCurrent && !selecting) {
                MarqueeText(song.title, color = tint, fontWeight = FontWeight.SemiBold)
                MarqueeText(
                    song.artists.joinToString(", ") + if (song.durationMs > 0) " · ${formatTime(song.durationMs)}" else "",
                    color = tint.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text(song.title, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(
                    song.artists.joinToString(", ") + if (song.durationMs > 0) " · ${formatTime(song.durationMs)}" else "",
                    color = if (selected || isCurrent) tint.copy(alpha = 0.75f) else scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selecting) {
            Spacer(Modifier.width(16.dp))
        } else {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { actions.onSongInfo(song, onRemove) }) {
                Icon(Icons.Rounded.MoreVert, tr("More"))
            }
        }
    }
}

/** Rows of a list read as one card: round at both ends, nearly square in between. */
internal fun groupShape(index: Int, count: Int): Shape {
    val top = if (index == 0) 24.dp else 6.dp
    val bottom = if (index == count - 1) 24.dp else 6.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun SongList(
    songs: List<Song>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: LibraryActions,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    listModifier: Modifier = Modifier,
    onRemove: ((Song) -> Unit)? = null,
    /** Text for the scroll bar bubble of a song, or null to show its position instead. */
    label: ((Song) -> String?)? = null,
    selection: SongSelection? = null,
    onRowClick: ((Song) -> Unit)? = null,
) {
    val headerItems = if (header != null) 1 else 0
    FastScrollLazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding),
        bottomInset = bottomPadding,
        headerItems = headerItems,
        listModifier = listModifier,
        label = label?.let { f -> { i: Int -> songs.getOrNull(i - headerItems)?.let(f) } },
    ) {
        if (header != null) item { header() }
        itemsIndexed(songs, key = { _, s -> s.id }) { i, song ->
            SongRow(
                song = song,
                isCurrent = song.id == currentId,
                isPlaying = isPlaying,
                actions = actions,
                onClick = { onRowClick?.invoke(song) ?: actions.onPlay(songs, i) },
                onRemove = onRemove?.let { r -> { r(song) } },
                shape = groupShape(i, songs.size),
                selection = selection,
            )
        }
    }
}

@Composable
fun SongsTab(
    songs: List<Song>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: LibraryActions,
    bottomPadding: Dp,
    sort: SortSpec,
    onSort: (SortSpec) -> Unit,
    compact: Boolean = false,
) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val selection = rememberSongSelection()
    val context = LocalContext.current
    val filtered = remember(songs, query) {
        if (query.isBlank()) songs else songs.filter {
            it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)
        }
    }
    fun closeSearch() {
        query = ""
        searching = false
        focusManager.clearFocus()
    }
    val selectBack = rememberBackProgress(selection.active && !LocalBackBlocked.current) { selection.clear() }
    val searchBack = rememberBackProgress(searching && !selection.active && !LocalBackBlocked.current) { closeSearch() }
    // The songs the sheet works on, fixed when it opens.
    var showPicked by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<List<Song>>(emptyList()) }
    val finishPicking = { showPicked = false; selection.clear() }
    Column(Modifier.fillMaxSize()) {
        Column {
            if (selection.active) {
                SelectionActionRow(
                    onSelectAll = { selection.selectAll(filtered) },
                    onDeselect = { selection.clear() },
                    onOptions = { picked = selection.songs(songs); showPicked = true },
                    modifier = Modifier.predictiveShrink(selectBack),
                )
            } else if (searching) {
                LaunchedEffect(Unit) { focusRequester.requestFocus() }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).predictiveShrink(searchBack),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExpressiveSearchField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "${tr("Search")} ${songs.size} ${tr("songs")}",
                        modifier = Modifier.weight(1f),
                        focusRequester = focusRequester,
                        onSearch = { focusManager.clearFocus() },
                    )
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = { closeSearch() }) { Icon(Icons.Rounded.Close, tr("Close search")) }
                }
            } else if (compact) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { actions.onPlay(filtered, 0) },
                        modifier = Modifier.height(48.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        enabled = filtered.isNotEmpty(),
                    ) { Icon(Icons.Rounded.PlayArrow, tr("Play all")) }
                    FilledTonalButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { actions.onShuffle(filtered) },
                        modifier = Modifier.weight(1f).height(48.dp),
                        enabled = filtered.isNotEmpty(),
                    ) {
                        Icon(Icons.Rounded.Shuffle, null)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Shuffle all"), maxLines = 1)
                    }
                    SortButton(Sorts.songs, sort, onSort)
                    FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = { searching = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Search, tr("Search"))
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(start = 20.dp, top = 16.dp, bottom = 12.dp)) {
                        Text(tr("Songs"), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${songs.size} ${tr("songs")}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SortButton(Sorts.songs, sort, onSort)
                    Spacer(Modifier.width(8.dp))
                    FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = { searching = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Search, tr("Search"))
                    }
                }
            }
            if (!compact && !selection.active) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(shapes = ButtonDefaults.shapes(),
                        onClick = { actions.onPlay(filtered, 0) },
                        modifier = Modifier.weight(1f).height(56.dp),
                        enabled = filtered.isNotEmpty(),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Play all"), maxLines = 1)
                    }
                    FilledTonalButton(shapes = ButtonDefaults.shapes(),
                        onClick = { actions.onShuffle(filtered) },
                        modifier = Modifier.weight(1f).height(56.dp),
                        enabled = filtered.isNotEmpty(),
                    ) {
                        Icon(Icons.Rounded.Shuffle, null)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Shuffle all"), maxLines = 1)
                    }
                }
            }
            if (!compact && !selection.active) Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.weight(1f)) {
            SongList(
                songs = filtered,
                currentId = currentId,
                isPlaying = isPlaying,
                actions = actions,
                bottomPadding = bottomPadding,
                modifier = Modifier.fillMaxSize(),
                listModifier = Modifier.clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)),
                label = Sorts.songLabeler(sort.key),
                selection = selection,
            )
            SelectionCountPill(selection.count, Modifier.align(Alignment.TopCenter))
        }
    }
    if (showPicked) {
        MultiSelectionSheet(
            songs = picked,
            onDismiss = { showPicked = false },
            onDone = finishPicking,
            onPlayAll = { if (picked.isNotEmpty()) actions.onPlay(picked, 0) },
            onEnqueueAll = {
                actions.onEnqueueAll(picked)
                Toast.makeText(context, "${tr("Added to queue")} (${picked.size})", Toast.LENGTH_SHORT).show()
            },
            onPlayNextAll = {
                actions.onPlayNextAll(picked)
                Toast.makeText(context, "${tr("Playing next")} (${picked.size})", Toast.LENGTH_SHORT).show()
            },
            onAddAllToPlaylist = { actions.onAddAllToPlaylist(picked) },
            onDeleted = actions.onSongsDeleted,
        )
    }
}

@Composable
fun AlbumsTab(albums: List<Album>, bottomPadding: Dp, sort: SortSpec, onSort: (SortSpec) -> Unit, compact: Boolean = false, onOpen: (Album) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (compact) CompactHeader("${albums.size} ${tr("albums")}") { SortButton(Sorts.albums, sort, onSort) }
        else ScreenHeader(tr("Albums"), "${albums.size} ${tr("albums")}", trailing = { SortButton(Sorts.albums, sort, onSort) })
        FastScrollLazyGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottomPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            bottomInset = bottomPadding,
            label = when (sort.key) {
                "name" -> letterLabel { albums.getOrNull(it)?.name }
                "artist" -> letterLabel { albums.getOrNull(it)?.artist }
                else -> null
            },
        ) {
            items(albums, key = { it.id }) { album ->
                Column(
                    Modifier
                        .clip(RoundedCornerShape(32.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { onOpen(album) }
                        .padding(8.dp),
                ) {
                    SongArt(album.songs.first(), Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(24.dp), px = 384)
                    Column(Modifier.padding(horizontal = 6.dp, vertical = 10.dp)) {
                        Text(album.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text(
                            album.artist,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ArtistsTab(artists: List<Artist>, bottomPadding: Dp, sort: SortSpec, onSort: (SortSpec) -> Unit, compact: Boolean = false, onOpen: (Artist) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (compact) CompactHeader("${artists.size} ${tr("artists")}") { SortButton(Sorts.artists, sort, onSort) }
        else ScreenHeader(tr("Artists"), "${artists.size} ${tr("artists")}", trailing = { SortButton(Sorts.artists, sort, onSort) })
        FastScrollLazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding),
            bottomInset = bottomPadding,
            label = if (sort.key == "name") letterLabel { artists.getOrNull(it)?.name } else null,
        ) {
            itemsIndexed(artists, key = { _, a -> a.name }) { i, artist ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 1.dp)
                        .clip(groupShape(i, artists.size))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { onOpen(artist) }
                        .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtistAvatar(artist.name, 52.dp)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(artist.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${artist.songs.size} ${tr("songs")}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IconBadge(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
fun GenresTab(genres: List<Genre>, bottomPadding: Dp, onOpen: (Genre) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        CompactHeader("${genres.size} ${tr("genres")}") {}
        if (genres.isEmpty()) {
            Text(
                tr("No genres found. Genre tags need Android 11 or newer."),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FastScrollLazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding),
            bottomInset = bottomPadding,
            label = letterLabel { genres.getOrNull(it)?.name?.ifBlank { null } },
        ) {
            itemsIndexed(genres, key = { _, g -> g.name }) { i, genre ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 1.dp)
                        .clip(groupShape(i, genres.size))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { onOpen(genre) }
                        .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(Icons.Rounded.Category)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            genre.name.ifBlank { tr("Unknown genre") },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${genre.songs.size} ${tr("songs")}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

/** Folders as the phone stores them, shown without the internal storage prefix. */
internal fun folderLabel(path: String): String = path.removePrefix("/storage/emulated/0").trimStart('/').ifEmpty { "/" }

@Composable
fun FoldersTab(folders: List<Folder>, bottomPadding: Dp, onOpen: (Folder) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        CompactHeader("${folders.size} ${tr("folders")}") {}
        FastScrollLazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding),
            bottomInset = bottomPadding,
            label = letterLabel { folders.getOrNull(it)?.name },
        ) {
            itemsIndexed(folders, key = { _, f -> f.path }) { i, folder ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 1.dp)
                        .clip(groupShape(i, folders.size))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { onOpen(folder) }
                        .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(Icons.Rounded.Folder)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(folder.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${folder.songs.size} ${tr("songs")} · ${folderLabel(folder.path)}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistsTab(
    playlists: List<Playlist>,
    bottomPadding: Dp,
    onOpen: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
    onDelete: (Playlist) -> Unit,
    sort: SortSpec,
    onSort: (SortSpec) -> Unit,
    compact: Boolean = false,
    /** The songs by id, to draw the cover of a playlist from its first songs. */
    songsById: Map<Long, Song> = emptyMap(),
    /** Opens the AI Playlist Lab, a page of its own. */
    onCreateWithAi: () -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    val files = rememberPlaylistFiles()
    val actions: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = files.import) {
                Icon(Icons.Rounded.FileOpen, tr("Import playlist"))
            }
            Spacer(Modifier.width(8.dp))
            SortButton(Sorts.playlists, sort, onSort)
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (compact) CompactHeader("${playlists.size} ${tr("playlists")}", actions)
        else ScreenHeader(tr("Playlists"), "${playlists.size} ${tr("playlists")}", trailing = actions)
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { creating = true }, modifier = Modifier.height(56.dp)) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.width(8.dp))
                Text(tr("New playlist"))
            }
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onCreateWithAi, modifier = Modifier.height(56.dp)) {
                Icon(Icons.Rounded.AutoAwesome, null)
                Spacer(Modifier.width(8.dp))
                Text(tr("Create with AI"))
            }
        }
        Spacer(Modifier.height(12.dp))
        FastScrollLazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding), bottomInset = bottomPadding) {
            itemsIndexed(playlists, key = { _, p -> p.id }) { i, p ->
                var menu by remember { mutableStateOf(false) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 1.dp)
                        .clip(groupShape(i, playlists.size))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { onOpen(p) }
                        .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val covers = remember(p.songIds, songsById) { p.songIds.asSequence().mapNotNull { songsById[it] }.take(4).toList() }
                    PlaylistCover(covers, p.id == PlaylistStore.FAVORITES_ID, Modifier.size(52.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${p.songIds.size} ${tr("songs")}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Box {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, tr("More")) }
                        ExpressiveMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            ExpressiveMenuItem(text = { Text(tr("Export as M3U")) }, onClick = { menu = false; files.export(p) })
                            ExpressiveMenuItem(text = { Text(tr("Delete")) }, onClick = { menu = false; onDelete(p) })
                        }
                    }
                }
            }
        }
    }
    if (creating) NewPlaylistDialog(onDismiss = { creating = false }, onCreate = { creating = false; onCreate(it) })
}

@Composable
fun DetailScreen(
    title: String,
    subtitle: String,
    songs: List<Song>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: LibraryActions,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onRemove: ((Song) -> Unit)? = null,
    hero: (@Composable () -> Unit)? = null,
    /** Extra buttons after Play and Shuffle. */
    extraActions: (@Composable () -> Unit)? = null,
    /** Replaces playing the list when a row is tapped. */
    onRowClick: ((Song) -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back")) }
            if (hero != null) {
                hero()
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(shapes = ButtonDefaults.shapes(), onClick = { actions.onPlay(songs, 0) }, enabled = songs.isNotEmpty()) {
                Icon(Icons.Rounded.PlayArrow, null)
                Spacer(Modifier.width(6.dp))
                Text(tr("Play"))
            }
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { actions.onShuffle(songs) }, enabled = songs.isNotEmpty()) {
                Icon(Icons.Rounded.Shuffle, null)
                Spacer(Modifier.width(6.dp))
                Text(tr("Shuffle"))
            }
            extraActions?.invoke()
        }
        Spacer(Modifier.height(8.dp))
        SongList(
            songs = songs,
            currentId = currentId,
            isPlaying = isPlaying,
            actions = actions,
            bottomPadding = bottomPadding,
            onRemove = onRemove,
            onRowClick = onRowClick,
        )
    }
}

@Composable
fun NewPlaylistDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    PredictiveAlertDialog(
        onDismiss = onDismiss,
        title = tr("New playlist"),
        confirmButton = { Button(shapes = ButtonDefaults.shapes(), onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text(tr("Create")) } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(tr("Cancel")) } },
    ) {
        ExpressiveTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text(tr("Name")) })
    }
}

@Composable
fun AddToPlaylistDialog(
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onPick: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
    /** True for a YouTube Music song while signed in: adds a section with the account's playlists. */
    showYt: Boolean = false,
    /** The account's playlists, or null while they load. */
    ytPlaylists: List<YtPlaylist>? = null,
    onPickYt: (YtPlaylist) -> Unit = {},
) {
    var name by remember { mutableStateOf("") }
    PredictiveAlertDialog(
        onDismiss = onDismiss,
        title = tr("Add to playlist"),
        confirmButton = { Button(shapes = ButtonDefaults.shapes(), onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text(tr("Create & add")) } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(tr("Cancel")) } },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            playlists.forEach { p ->
                Text(
                    p.name,
                    modifier = Modifier.padding(bottom = 2.dp).segment().clickable { onPick(p) }.padding(horizontal = 16.dp, vertical = 14.dp),
                    fontWeight = FontWeight.SemiBold,
                )
            }
            ExpressiveTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text(tr("New playlist name")) },
                modifier = Modifier.padding(top = 8.dp),
            )
            if (showYt) {
                Text(
                    tr("YouTube Music playlists"),
                    modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                when {
                    ytPlaylists == null -> Text(tr("Loading…"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ytPlaylists.isEmpty() -> Text(tr("No playlists found"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> ytPlaylists.forEach { p ->
                        Text(
                            p.title,
                            modifier = Modifier.padding(bottom = 2.dp).segment().clickable { onPickYt(p) }.padding(horizontal = 16.dp, vertical = 14.dp),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
