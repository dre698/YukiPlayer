@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yuki
import com.dre698.yuki.player.yt.YtAlbum
import com.dre698.yuki.player.yt.YtKind
import com.dre698.yuki.player.yt.YtRef

/** An album on YouTube Music: cover, who made it (tap to open the artist), then the tracks. */
@Composable
fun YtAlbumScreen(
    id: String,
    title: String,
    currentId: Long?,
    isPlaying: Boolean,
    actions: LibraryActions,
    bottomPadding: Dp,
    onOpen: (YtRef) -> Unit,
    onBack: () -> Unit,
) {
    val app = LocalContext.current.yuki
    val yt = app.yt
    var reload by remember { mutableIntStateOf(0) }
    val result by produceState<Result<YtAlbum>?>(null, id, reload) {
        value = null
        value = runCatching { yt.album(id) }
    }
    val album = result?.getOrNull()
    if (album == null) {
        PageStatus(title, failed = result != null, error = result?.exceptionOrNull()?.message.orEmpty(), onRetry = { reload++ }, onBack = onBack)
        return
    }

    val scheme = MaterialTheme.colorScheme
    val songs = album.songs
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        item(key = "hero") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(8.dp)) {
                    FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back"))
                    }
                }
                UrlArt(album.thumb, album.title, Modifier.size(220.dp), RoundedCornerShape(32.dp), px = 768)
                Text(
                    album.title.ifEmpty { title },
                    modifier = Modifier.padding(start = 24.dp, top = 20.dp, end = 24.dp),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (album.artists.isNotEmpty()) {
                    Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), horizontalArrangement = Arrangement.Center) {
                        album.artists.forEachIndexed { i, a ->
                            val link = a.id
                            Text(
                                a.name + if (i < album.artists.lastIndex) ", " else "",
                                modifier = if (link != null) Modifier.clickable { onOpen(YtRef(YtKind.ARTIST, link, a.name)) } else Modifier,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (link != null) scheme.primary else scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (album.info.isNotEmpty()) {
                    Text(album.info, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(shapes = ButtonDefaults.shapes(), onClick = { actions.onPlay(songs, 0) }) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Play"))
                    }
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { actions.onShuffle(songs) }) {
                        Icon(Icons.Rounded.Shuffle, null)
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Shuffle"))
                    }
                    FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = {
                        val artists = album.artists.joinToString(", ") { it.name }
                        val name = album.title.ifEmpty { title }
                        app.downloads.enqueueAll(songs, if (artists.isEmpty()) name else "$artists - $name")
                    }) {
                        Icon(Icons.Rounded.Download, tr("Download all"))
                    }
                }
            }
        }
        itemsIndexed(songs, key = { i, s -> "song-${s.id}-$i" }) { i, s ->
            SongRow(
                s, s.id == currentId, isPlaying, actions,
                onClick = { actions.onPlay(songs, i) },
                shape = groupShape(i, songs.size),
                showArt = false,
            )
        }
    }
}
