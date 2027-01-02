@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yuki
import com.dre698.yuki.player.yt.HomeItem
import com.dre698.yuki.player.yt.YtArtist
import com.dre698.yuki.player.yt.YtKind
import com.dre698.yuki.player.yt.YtRef
import com.dre698.yuki.player.yt.YtWatch
import kotlinx.coroutines.launch

/** An artist on YouTube Music: photo header, top songs, then their releases and related artists. */
@Composable
fun YtArtistScreen(
    id: String,
    name: String,
    currentId: Long?,
    isPlaying: Boolean,
    actions: LibraryActions,
    bottomPadding: Dp,
    onOpen: (YtRef) -> Unit,
    onBack: () -> Unit,
) {
    val app = LocalContext.current.yuki
    var reload by remember { mutableIntStateOf(0) }
    val result by produceState<Result<YtArtist>?>(null, id, reload) {
        value = null
        value = runCatching { app.yt.artist(id) }
    }
    val artist = result?.getOrNull()
    if (artist == null) {
        PageStatus(name, failed = result != null, error = result?.exceptionOrNull()?.message.orEmpty(), onRetry = { reload++ }, onBack = onBack)
        return
    }

    val scheme = MaterialTheme.colorScheme
    var aboutOpen by remember { mutableStateOf(false) }
    val songs = artist.songs

    /** A queue YouTube Music builds (Mix, Shuffle) starts as soon as it arrives. */
    fun playQueue(w: YtWatch?, fallback: () -> Unit) {
        if (w == null) {
            fallback()
            return
        }
        app.scope.launch {
            runCatching { app.yt.watchQueue(w) }
                .onSuccess { if (it.isNotEmpty()) actions.onPlay(it, 0) else fallback() }
                .onFailure { fallback() }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        item(key = "hero") {
            Box(Modifier.fillMaxWidth().height(300.dp)) {
                UrlArt(
                    artist.thumb, artist.name, Modifier.fillMaxSize(),
                    RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp), px = 1080,
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0.35f to Color.Transparent, 1f to scheme.background.copy(alpha = 0.95f)),
                    ),
                )
                FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back"))
                }
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(
                        artist.name.ifEmpty { name },
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (artist.stats.isNotEmpty()) {
                        Text(artist.stats, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    }
                }
            }
        }
        item(key = "actions") {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { if (songs.isNotEmpty()) actions.onPlay(songs, 0) else playQueue(artist.shuffle) {} },
                    enabled = songs.isNotEmpty() || artist.shuffle != null,
                ) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Play"))
                }
                FilledTonalButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { playQueue(artist.shuffle) { actions.onShuffle(songs) } },
                    enabled = songs.isNotEmpty() || artist.shuffle != null,
                ) {
                    Icon(Icons.Rounded.Shuffle, null)
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Shuffle"))
                }
                if (artist.radio != null) {
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { playQueue(artist.radio) {} }) {
                        Icon(Icons.Rounded.Radio, null)
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Mix"))
                    }
                }
            }
        }
        if (songs.isNotEmpty()) {
            item(key = "h-songs") { SectionHeader(tr("Top songs")) }
            itemsIndexed(songs, key = { i, s -> "song-${s.id}-$i" }) { i, s ->
                SongRow(s, s.id == currentId, isPlaying, actions, onClick = { actions.onPlay(songs, i) }, shape = groupShape(i, songs.size))
            }
            artist.moreSongsId?.let { more ->
                item(key = "more-songs") {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { onOpen(YtRef(YtKind.PLAYLIST, more, "${artist.name} · ${tr("Songs")}")) },
                        modifier = Modifier.padding(start = 8.dp),
                    ) { Text(tr("Show all songs")) }
                }
            }
        }
        artist.sections.forEachIndexed { i, section ->
            // The shelf of music videos: its cards open the picture too.
            val videos = section.title == "Videos"
            item(key = "t$i") {
                // Albums and singles open as a grid of covers, videos as the playlist behind the shelf.
                val ref = section.more?.let { more ->
                    val title = "${artist.name} · ${section.title}"
                    when {
                        section.items.all { it is HomeItem.Collection && it.kind == YtKind.ALBUM } ->
                            YtRef(YtKind.RELEASES, more.browseId, title, more.params)
                        videos && more.browseId.startsWith("VL") -> YtRef(YtKind.PLAYLIST, more.browseId.removePrefix("VL"), title)
                        else -> null
                    }
                }
                SectionHeader(section.title, if (ref != null) tr("See all") else null) { ref?.let(onOpen) }
            }
            item(key = "s$i") {
                Spacer(Modifier.size(8.dp))
                val tracks = section.items.filterIsInstance<HomeItem.Track>().map { it.song }
                CardRow(section.items, rows = 1) { entry ->
                    HomeItemCard(
                        entry,
                        onPlay = { song ->
                            val list = if (videos) tracks.map { it.copy(isVideo = true) } else tracks
                            actions.onPlay(list, tracks.indexOf(song).coerceAtLeast(0))
                        },
                        onOpen = onOpen,
                    )
                }
            }
        }
        if (artist.about.isNotBlank()) {
            item(key = "about") {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp).animateContentSize(),
                    shape = RoundedCornerShape(24.dp),
                    color = scheme.surfaceContainerHigh,
                    onClick = { aboutOpen = !aboutOpen },
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text(tr("About"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            artist.about,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            maxLines = if (aboutOpen) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Back button and title at the top of a page. */
@Composable
internal fun PageHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back")) }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Loading or error page with a back button, shown until an artist or album page has loaded. */
@Composable
internal fun PageStatus(title: String, failed: Boolean, error: String, onRetry: () -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageHeader(title, onBack)
        if (failed) {
            RetryMessage(tr("Couldn't load this page.") + if (error.isNotEmpty()) "\n$error" else "", onRetry)
        } else {
            Centered { LoadingIndicator() }
        }
    }
}
