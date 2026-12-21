@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.components

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.PlaylistStore
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.ui.screens.SongArt
import com.dre698.yuki.player.ui.theme.GoogleSansRounded
import com.dre698.yuki.player.ui.theme.roundedTypography
import com.dre698.yuki.player.yuki
import java.io.File

/** The songs picked in a list, in the order they were picked. */
@Stable
class SongSelection {
    private val order = mutableStateListOf<Long>()

    val count: Int get() = order.size
    val active: Boolean get() = order.isNotEmpty()

    fun isSelected(id: Long): Boolean = id in order

    /** 1-based place in the order the songs were picked, or 0 when the song is not picked. */
    fun position(id: Long): Int = order.indexOf(id) + 1

    fun toggle(id: Long) {
        if (!order.remove(id)) order.add(id)
    }

    fun selectAll(songs: List<Song>) {
        songs.forEach { if (it.id !in order) order.add(it.id) }
    }

    fun clear() = order.clear()

    /** The picked songs found in [all], in the order they were picked. */
    fun songs(all: List<Song>): List<Song> {
        val byId = all.associateBy { it.id }
        return order.mapNotNull { byId[it] }
    }
}

@Composable
fun rememberSongSelection(): SongSelection = remember { SongSelection() }


private val ButtonHeight = 44.dp
private val OuterCorner = 26.dp
private val InnerCorner = 8.dp

/**
 * The row that replaces a list's header while songs are picked: "All" and "Deselect" as one split button, and a
 * small button on the right that opens the sheet with what to do with the picked songs.
 */
@Composable
fun SelectionActionRow(
    onSelectAll: () -> Unit,
    onDeselect: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
                onClick = onSelectAll,
                modifier = Modifier.height(ButtonHeight),
                shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(topStart = OuterCorner, bottomStart = OuterCorner, topEnd = InnerCorner, bottomEnd = InnerCorner), pressedShape = RoundedCornerShape(InnerCorner)),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer),
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) {
                Icon(Icons.Rounded.SelectAll, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("All"), fontFamily = GoogleSansRounded, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelLarge)
            }
            FilledTonalButton(
                onClick = onDeselect,
                modifier = Modifier.height(ButtonHeight),
                shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(topStart = InnerCorner, bottomStart = InnerCorner, topEnd = OuterCorner, bottomEnd = OuterCorner), pressedShape = RoundedCornerShape(InnerCorner)),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = scheme.secondary, contentColor = scheme.onSecondary),
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) {
                Icon(Icons.Rounded.Deselect, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("Deselect"), fontFamily = GoogleSansRounded, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelLarge)
            }
        }
        FilledTonalButton(
            onClick = onOptions,
            modifier = Modifier.height(ButtonHeight).width(36.dp),
            shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(OuterCorner), pressedShape = RoundedCornerShape(InnerCorner)),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            Icon(Icons.Rounded.MoreVert, tr("More options"), Modifier.size(20.dp))
        }
    }
}

/** A small pill that floats over the top of the list and only shows how many songs are picked. */
@Composable
fun SelectionCountPill(count: Int, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = count > 0,
        modifier = modifier,
        enter = slideInVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) { -it } + fadeIn() + scaleIn(initialScale = 0.8f),
        exit = slideOutVertically { -it } + fadeOut() + scaleOut(targetScale = 0.8f),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            shadowElevation = 6.dp,
            tonalElevation = 2.dp,
            modifier = Modifier.padding(8.dp),
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.width(6.dp))
                Text(
                    "$count",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = GoogleSansRounded,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

/** The covers of the first picked songs, overlapping as circles. */
@Composable
private fun StackedArts(songs: List<Song>, modifier: Modifier = Modifier) {
    val size = 66.dp
    val step = 33.dp
    val border = MaterialTheme.colorScheme.surfaceContainerLow // the colour of the sheet
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        songs.forEachIndexed { index, song ->
            Box(
                Modifier
                    .offset { IntOffset((step * index).roundToPx(), 0) }
                    .zIndex((songs.size - index).toFloat())
                    .size(size)
                    .background(border, CircleShape),
            ) {
                Box(Modifier.matchParentSize().padding(3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    SongArt(song, Modifier.fillMaxSize(), CircleShape, px = 168)
                }
            }
        }
    }
}

/**
 * What to do with several picked songs, after PixelPlayer's sheet: the same buttons as the song sheet, for all of them.
 * [onDone] is called once an action is finished, so the caller can end the picking; [onDismiss] only closes the sheet.
 */
@Composable
fun MultiSelectionSheet(
    songs: List<Song>,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
    onPlayAll: () -> Unit,
    onEnqueueAll: () -> Unit,
    onPlayNextAll: () -> Unit,
    onAddAllToPlaylist: () -> Unit,
    /** Called after the files were deleted from the device. */
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.yuki
    val scheme = MaterialTheme.colorScheme

    // Favorite: if every song is a favorite the button takes them all out, otherwise it adds the rest.
    val playlists by app.playlists.playlists.collectAsStateWithLifecycle()
    val favoriteIds = playlists.firstOrNull { it.id == PlaylistStore.FAVORITES_ID }?.songIds?.toSet() ?: emptySet()
    val allFavorite = songs.isNotEmpty() && songs.all { it.id in favoriteIds }
    fun toggleFavorites() {
        songs.forEach { if ((it.id in favoriteIds) == allFavorite) app.playlists.toggleFavorite(it.id, tr("Favorites")) }
    }

    // Delete from the device. Android 11+ asks for the confirmation itself.
    var confirmDelete by remember { mutableStateOf(false) }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) { onDeleted(); onDone() }
    }
    fun deleteAll() {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val request = MediaStore.createDeleteRequest(context.contentResolver, songs.map { it.uri })
                deleteLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            } else {
                var deleted = 0
                songs.forEach { song ->
                    if (context.contentResolver.delete(song.uri, null, null) > 0 || song.path?.let { File(it).delete() } == true) deleted++
                }
                if (deleted > 0) { onDeleted(); onDone() }
                else Toast.makeText(context, tr("Couldn't delete these songs"), Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(context, tr("Couldn't delete these songs"), Toast.LENGTH_SHORT).show()
        }
    }

    // A window of its own, like the song sheet.
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val dialogView = LocalView.current
        SideEffect {
            (dialogView.parent as? DialogWindowProvider)?.window?.apply {
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setDimAmount(0f)
            }
        }
        MaterialExpressiveTheme(
            colorScheme = MaterialTheme.colorScheme,
            motionScheme = MaterialTheme.motionScheme,
            shapes = MaterialTheme.shapes,
            typography = roundedTypography(MaterialTheme.typography),
        ) {
            PredictiveBottomSheet(onDismiss = onDismiss, scrimAlpha = 0.75f) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)) {
                    val shown = songs.take(4)
                    Row(
                        Modifier.fillMaxWidth().height(74.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StackedArts(shown, Modifier.height(74.dp).width(33.dp * (shown.size - 1).coerceAtLeast(0) + 66.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                            Text(
                                "${songs.size} ${tr(if (songs.size == 1) "Song" else "Songs").uppercase()}",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                fontFamily = GoogleSansRounded,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                tr("selected"),
                                style = MaterialTheme.typography.bodyLarge,
                                fontFamily = GoogleSansRounded,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        TopActions(
                            favorite = allFavorite,
                            onPlay = { onPlayAll(); onDone() },
                            onFavorite = { toggleFavorites(); onDone() },
                            onShare = { shareSongs(context, songs); onDone() },
                            playLabel = tr("Play all"),
                        )
                        QueueActions(
                            onQueue = { onEnqueueAll(); onDone() },
                            onNext = { onPlayNextAll(); onDone() },
                        )
                        LibraryActionsRow(
                            showDelete = true,
                            onPlaylist = { onAddAllToPlaylist(); onDone() },
                            onDelete = { if (Build.VERSION.SDK_INT >= 30) deleteAll() else confirmDelete = true },
                            deleteLabel = tr("Delete all"),
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (confirmDelete) {
        PredictiveAlertDialog(
            onDismiss = { confirmDelete = false },
            title = tr("Delete songs?"),
            confirmButton = {
                Button(shapes = ButtonDefaults.shapes(), onClick = { confirmDelete = false; deleteAll() }) { Text(tr("Delete")) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmDelete = false }) { Text(tr("Cancel")) } },
        ) {
            Text(tr("This removes the files from your device."))
        }
    }
}
