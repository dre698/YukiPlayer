@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.dre698.yuki.player.ui.screens

import androidx.compose.material3.ButtonDefaults
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.dre698.yuki.player.data.formatTime
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.playback.QueueEntry
import com.dre698.yuki.player.ui.components.PlaybackSheet
import com.dre698.yuki.player.ui.components.PredictiveAlertDialog
import com.dre698.yuki.player.ui.theme.GoogleSansRounded
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Where the queue sheet is, 0 (hidden) to 1 (open). It is plain state, not an animation, so a finger
 * can move it directly: [dragByPx] puts the sheet exactly under the finger on every touch event and
 * [settle] only runs a spring once the finger lets go (same idea as PixelPlayer's queue sheet).
 */
@Stable
class QueueSheetState(private val scope: CoroutineScope) {
    var open by mutableFloatStateOf(0f)
        private set

    /** Height the sheet travels, set from its measured size. */
    var heightPx by mutableFloatStateOf(0f)

    /** True while the full player is up, so the sheet is already laid out when the first drag arrives. */
    var armed by mutableStateOf(false)

    private var job: Job? = null

    /** Moves the sheet by [upPx] (positive = up) right now and stops any running animation. */
    fun dragByPx(upPx: Float) {
        job?.cancel()
        open = (open + upPx / heightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    }

    fun animateTo(target: Float, velocity: Float = 0f) {
        job?.cancel()
        job = scope.launch {
            animate(
                initialValue = open,
                targetValue = target,
                initialVelocity = velocity,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            ) { v, _ -> open = v.coerceIn(0f, 1f) }
            open = target
        }
    }

    /** Lets go at [velocityPx] (px/s, positive = down) and picks open or closed. */
    fun settle(velocityPx: Float, fromOpen: Boolean) {
        val target = when {
            velocityPx < -700f -> 1f
            velocityPx > 700f -> 0f
            fromOpen -> if (open > 0.7f) 1f else 0f
            else -> if (open > 0.25f) 1f else 0f
        }
        animateTo(target, -velocityPx / heightPx.coerceAtLeast(1f))
    }

    fun reset() {
        job?.cancel()
        open = 0f
    }
}

private enum class QueueState { Played, Current, Upcoming }

private data class QItem(val entry: QueueEntry, val key: String)

private val ToolbarHeight = 70.dp

/**
 * The queue in play order: what already played (dimmed), the current song as a pill, then what comes next.
 * Layout follows PixelPlayer's queue: big title with a badge, a rounded panel of separate cards, and a floating
 * toolbar (shuffle, repeat, sleep timer) next to a "more" button.
 */
@Composable
internal fun QueueSheet(state: QueueSheetState, onSongInfo: (Song) -> Unit) {
    val app = LocalContext.current.yuki
    val controller = app.controller
    val scheme = MaterialTheme.colorScheme
    val entries by controller.queueOrder.collectAsStateWithLifecycle()
    val index by controller.queueIndex.collectAsStateWithLifecycle()
    val shuffle by controller.shuffle.collectAsStateWithLifecycle()
    val repeat by controller.repeat.collectAsStateWithLifecycle()
    val playing by controller.isPlaying.collectAsStateWithLifecycle()
    val sleepEnds by controller.sleepEndsAt.collectAsStateWithLifecycle()
    val sleepAfter by controller.sleepAfterSong.collectAsStateWithLifecycle()
    val timerOn = sleepEnds != null || sleepAfter
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val visible by remember { derivedStateOf { state.open > 0f } }
    var back by remember { mutableFloatStateOf(0f) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var showTimer by remember { mutableStateOf(false) }

    // Keys follow the song, not its position, so a moved row keeps its identity and slides instead of popping.
    val items = remember(entries) {
        val seen = HashMap<Long, Int>()
        entries.map { e ->
            val n = seen[e.song.id] ?: 0
            seen[e.song.id] = n + 1
            QItem(e, "${e.song.id}#$n")
        }
    }
    val cur = items.indexOfFirst { it.entry.window == index }
    val showHistory by app.settings.showQueueHistory.flow.collectAsStateWithLifecycle()
    val played = if (showHistory && cur > 0) items.subList(0, cur) else emptyList()
    val upcoming = if (cur >= 0) items.subList(cur + 1, items.size) else items
    val total = entries.sumOf { it.song.durationMs }

    LaunchedEffect(visible) {
        if (!visible) {
            menuOpen = false
            confirmClear = false
            showTimer = false
        }
    }

    PredictiveBackHandler(enabled = visible) { events ->
        try {
            events.collect { back = it.progress }
            state.animateTo(0f)
            scope.launch { animate(back, 0f, animationSpec = tween(250)) { v, _ -> back = v } }
        } catch (e: CancellationException) {
            scope.launch { animate(back, 0f, animationSpec = tween(200)) { v, _ -> back = v } }
        }
    }
    // Registered after the sheet's own handler, so Back closes the menu first.
    BackHandler(enabled = visible && menuOpen) { menuOpen = false }

    // Pulling down on a list that is already at its top drags the sheet, and the sheet follows the finger.
    val nested = remember(state) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f || state.open >= 1f) return Offset.Zero
                val up = minOf(-available.y, (1f - state.open) * state.heightPx)
                state.dragByPx(up)
                return Offset(0f, -up)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                state.dragByPx(-available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (state.open <= 0f || state.open >= 1f) return Velocity.Zero
                state.settle(available.y, fromOpen = true)
                return available
            }
        }
    }
    val headerDrag = rememberDraggableState { px -> state.dragByPx(-px) }

    // Open with the playing song at the top, the played ones just above it.
    val start = if (played.isEmpty()) 0 else played.size + 1
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = start)
    // The sheet stays composed while the player is up, so jump to the playing song each time it starts to open.
    val startNow by rememberUpdatedState(start)
    LaunchedEffect(visible) { if (visible) listState.scrollToItem(startNow) }
    val locate: () -> Unit = {
        scope.launch {
            if (abs(listState.firstVisibleItemIndex - startNow) > 20) listState.scrollToItem(startNow)
            else listState.animateScrollToItem(startNow)
        }
    }
    // Dragging reorders this copy only; the player is told once, when the finger lifts.
    val local = remember(upcoming) { upcoming.toMutableStateList() }
    val upcomingNow by rememberUpdatedState(upcoming)
    val localNow by rememberUpdatedState(local)
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val a = localNow.indexOfFirst { it.key == from.key }
        val b = localNow.indexOfFirst { it.key == to.key }
        if (a >= 0 && b >= 0 && a != b) {
            localNow.add(b, localNow.removeAt(a))
            if (app.settings.hapticFeedback.flow.value) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Scrim; tapping it closes the sheet.
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black, alpha = 0.4f * state.open * (1f - back)) }
                .then(if (visible) Modifier.pointerInput(Unit) { detectTapGestures { state.animateTo(0f) } } else Modifier),
        )

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 8.dp)
                .onSizeChanged { state.heightPx = it.height.toFloat().coerceAtLeast(1f) }
                .graphicsLayer {
                    val s = 1f - 0.1f * back
                    scaleX = s
                    scaleY = s
                    translationY = (1f - state.open) * size.height + back * 80.dp.toPx()
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
                .nestedScroll(nested),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = scheme.surfaceContainer,
        ) {
            Box(Modifier.fillMaxSize()) {
                Column {
                    // Handle and title: dragging here moves the sheet with the finger.
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .draggable(
                                headerDrag,
                                Orientation.Vertical,
                                onDragStopped = { state.settle(it, fromOpen = true) },
                            )
                            .padding(bottom = 12.dp),
                    ) {
                        Box(
                            Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(top = 10.dp, bottom = 14.dp)
                                .width(42.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(scheme.onSurface.copy(alpha = 0.14f)),
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    tr("Next up"),
                                    modifier = Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { locate() },
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        fontFamily = GoogleSansRounded,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = scheme.onSurface,
                                )
                                Text(
                                    buildString {
                                        append("${entries.size} ${tr("songs")}")
                                        if (shuffle) append(" · ${tr("Shuffle")}")
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            if (total > 0) QueueBadge(formatTime(total), Modifier.padding(top = 6.dp))
                        }
                    }

                    if (entries.isEmpty()) {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(tr("The queue is empty"), color = scheme.onSurfaceVariant)
                        }
                    } else {
                        val panel = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(panel)
                                .background(scheme.surfaceContainer, panel),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(top = 6.dp, bottom = navInset + ToolbarHeight + 48.dp),
                        ) {
                            if (played.isNotEmpty()) {
                                item(key = "played-label") { QueueLabel(tr("Played")) }
                                itemsIndexed(played, key = { _, q -> q.key }) { _, q ->
                                    QueueRow(q.entry, QueueState.Played, playing, { if (q.entry.song.isVideo) VideoRequest.song = q.entry.song else controller.skipTo(q.entry.window) }, { onSongInfo(q.entry.song) }, Modifier.animateItem())
                                }
                            }
                            if (cur >= 0) {
                                item(key = "now-label") { QueueLabel(tr("Now playing")) }
                                item(key = "now") {
                                    QueueRow(items[cur].entry, QueueState.Current, playing, { if (items[cur].entry.song.isVideo) VideoRequest.song = items[cur].entry.song else controller.skipTo(items[cur].entry.window) }, { onSongInfo(items[cur].entry.song) }, Modifier.animateItem())
                                }
                            }
                            if (local.isNotEmpty()) {
                                item(key = "up-label") { QueueLabel("${tr("Up next")} · ${local.size}") }
                                itemsIndexed(local, key = { _, q -> q.key }) { _, q ->
                                    ReorderableItem(reorder, key = q.key, enabled = !shuffle) { dragging ->
                                        val lift by animateFloatAsState(if (dragging) 1f else 0f, label = "queueLift")
                                        val remove = { controller.removeFromQueue(q.entry.window) }
                                        // In shuffle the list is the shuffled order, which a move would not follow; the handle stays but is dimmed and does nothing.
                                        val handle: Modifier = if (shuffle) Modifier else Modifier.draggableHandle(
                                            onDragStarted = {
                                                if (app.settings.hapticFeedback.flow.value) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            onDragStopped = {
                                                val from = upcomingNow.indexOfFirst { it.key == q.key }
                                                val to = localNow.indexOfFirst { it.key == q.key }
                                                if (from >= 0 && to >= 0 && from != to) {
                                                    controller.moveInQueue(q.entry.window, upcomingNow[to].entry.window)
                                                }
                                            },
                                        )
                                        // Swipe left to drop a song from the queue; the neighbours slide up to close the gap.
                                        SwipeToRemove(
                                            onRemove = { remove() },
                                            modifier = Modifier.graphicsLayer {
                                                val s = 1f + 0.015f * lift
                                                scaleX = s
                                                scaleY = s
                                            },
                                        ) {
                                            QueueRow(q.entry, QueueState.Upcoming, playing, { if (q.entry.song.isVideo) VideoRequest.song = q.entry.song else controller.skipTo(q.entry.window) }, { onSongInfo(q.entry.song) }, dragHandle = handle, handleDim = shuffle, lifted = lift)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating toolbar: shuffle, repeat, sleep timer, and the "more" button.
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp + navInset)
                        .height(ToolbarHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxHeight(),
                        shape = RoundedCornerShape(topStart = 50.dp, bottomStart = 50.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                        color = scheme.surfaceContainerHighest,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ToolbarToggle(Icons.Rounded.Shuffle, tr("Shuffle"), shuffle) { controller.toggleShuffle() }
                            ToolbarToggle(
                                if (repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                tr("Repeat"),
                                repeat != Player.REPEAT_MODE_OFF,
                            ) { controller.cycleRepeat() }
                            ToolbarToggle(Icons.Rounded.Timer, tr("Sleep timer"), timerOn) { showTimer = true }
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    MediumFloatingActionButton(
                        onClick = { menuOpen = !menuOpen },
                        modifier = Modifier.fillMaxHeight().aspectRatio(1f),
                        shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 50.dp, bottomEnd = 50.dp),
                        containerColor = scheme.tertiaryContainer,
                        contentColor = scheme.onTertiaryContainer,
                        elevation = FloatingActionButtonDefaults.elevation(0.dp),
                    ) { Icon(Icons.Rounded.MoreHoriz, tr("More")) }
                }

                // "More" menu over a dimmed sheet.
                AnimatedVisibility(visible = menuOpen, enter = fadeIn(), exit = fadeOut()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(scheme.scrim.copy(alpha = 0.55f))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { menuOpen = false },
                    )
                }
                AnimatedVisibility(
                    visible = menuOpen,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = fadeIn() + slideInVertically(initialOffsetY = { it / 3 }),
                    exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 3 }),
                ) {
                    Column(
                        Modifier.padding(bottom = 16.dp + navInset + ToolbarHeight + 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (cur >= 0) {
                            QueueMenuButton(tr("Locate current song"), Icons.Rounded.MyLocation, scheme.tertiaryContainer, scheme.onTertiaryContainer) {
                                menuOpen = false
                                locate()
                            }
                        }
                        QueueMenuButton(tr("Clear queue"), Icons.Rounded.DeleteSweep, scheme.errorContainer, scheme.onErrorContainer) {
                            menuOpen = false
                            confirmClear = true
                        }
                    }
                }
            }
        }

        if (showTimer) PlaybackSheet(onDismiss = { showTimer = false })
        if (confirmClear) {
            PredictiveAlertDialog(
                onDismiss = { confirmClear = false },
                title = tr("Clear queue"),
                confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { controller.clearQueue(); confirmClear = false }) { Text(tr("Clear"), maxLines = 1) } },
                dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmClear = false }) { Text(tr("Cancel"), maxLines = 1) } },
            ) { Text(tr("Remove every song except the one playing?")) }
        }
    }
}

@Composable
private fun QueueBadge(text: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier.widthIn(max = 190.dp), shape = CircleShape, color = scheme.surfaceContainerHighest.copy(alpha = 0.88f)) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ToolbarToggle(icon: ImageVector, description: String, active: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FilledTonalIconButton(
        shapes = IconButtonDefaults.shapes(),
        onClick = onClick,
        modifier = Modifier.size(48.dp),
        colors = if (active) {
            IconButtonDefaults.filledIconButtonColors(containerColor = scheme.primary, contentColor = scheme.onPrimary)
        } else {
            IconButtonDefaults.filledTonalIconButtonColors(containerColor = scheme.surfaceContainer, contentColor = scheme.onSurfaceVariant)
        },
    ) { Icon(icon, description) }
}

@Composable
private fun QueueMenuButton(text: String, icon: ImageVector, container: Color, content: Color, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Surface(
        modifier = Modifier
            .widthIn(min = 184.dp, max = 260.dp)
            .heightIn(min = 48.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        shape = RoundedCornerShape(18.dp),
        color = container,
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, text, tint = content)
            Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = content)
        }
    }
}

@Composable
private fun QueueLabel(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 28.dp, end = 24.dp, top = 10.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun QueueRow(
    entry: QueueEntry,
    state: QueueState,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandle: Modifier? = null,
    handleDim: Boolean = false,
    lifted: Float = 0f,
) {
    val scheme = MaterialTheme.colorScheme
    val current = state == QueueState.Current
    val dim = if (state == QueueState.Played) 0.55f else 1f
    // The playing song is a pill with a round cover, the rest are softer cards (same as PixelPlayer).
    val corner by animateDpAsState(if (current) 60.dp else 22.dp, label = "queueCorner")
    val artCorner by animateDpAsState(if (current) 60.dp else 8.dp, label = "queueArtCorner")
    val container = lerp(scheme.surfaceContainerLowest, scheme.surfaceContainerHighest, lifted)
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(corner))
            .background(container)
            .clickable(onClick = onClick)
            .padding(start = 4.dp, top = 10.dp, bottom = 10.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dragHandle != null) {
            // The handle drags right away on touch, no long press.
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = {}, modifier = dragHandle.size(40.dp)) {
                Icon(Icons.Rounded.DragIndicator, tr("Reorder"), tint = scheme.onSurfaceVariant.copy(alpha = if (handleDim) 0.38f else 1f))
            }
            Spacer(Modifier.width(6.dp))
        } else {
            Spacer(Modifier.width(12.dp))
        }
        SongArt(entry.song, Modifier.size(42.dp).alpha(dim), RoundedCornerShape(artCorner), px = 128)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.song.title,
                color = (if (current) scheme.primary else scheme.onSurface).copy(alpha = dim),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                entry.song.artists.joinToString(", "),
                color = (if (current) scheme.primary.copy(alpha = 0.8f) else scheme.onSurfaceVariant).let { it.copy(alpha = it.alpha * dim) },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (current) {
            PlayingBars(scheme.secondary, isPlaying, Modifier.padding(start = 8.dp, end = 12.dp).size(width = 18.dp, height = 16.dp))
        }
        // The 3-dot button opens the song sheet; removing is a swipe, same as PixelPlayer.
        FilledIconButton(
            shapes = IconButtonDefaults.shapes(),
            onClick = onMore,
            modifier = Modifier.size(36.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (current) scheme.tertiaryContainer else scheme.surfaceContainerHigh,
                contentColor = if (current) scheme.onTertiaryContainer else scheme.onSurface,
            ),
        ) { Icon(Icons.Rounded.MoreVert, tr("More"), Modifier.size(24.dp)) }
        Spacer(Modifier.width(6.dp))
    }
}

/** Three bars that move while the song plays and shrink to dots when it is paused (same idea as PixelPlayer's PlayingEqIcon). */
@Composable
private fun PlayingBars(color: Color, playing: Boolean, modifier: Modifier = Modifier) {
    val full = (2 * PI).toFloat()
    val phase = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        while (isActive) {
            // With animations off each pass ends within a frame, so wait instead of redrawing nonstop.
            if (coroutineContext[androidx.compose.ui.MotionDurationScale]?.scaleFactor == 0f) {
                kotlinx.coroutines.delay(500)
                continue
            }
            val from = phase.value % full
            phase.snapTo(from)
            phase.animateTo(from + full, tween(3600, easing = LinearEasing))
        }
    }
    val activity by animateFloatAsState(if (playing) 1f else 0f, tween(240), label = "eqActivity")
    Canvas(modifier) {
        val bars = 3
        val gapFraction = 0.3f
        val barW = size.width / (bars + (bars - 1) * gapFraction)
        for (i in 0 until bars) {
            val v = (sin(phase.value * (i + 1) + i * 0.9f) + 1f) / 2f
            val eased = v * v * (3 - 2 * v)
            val barH = size.height * (0.28f + 0.72f * eased)
            val h = barW + (barH - barW) * activity
            drawRoundRect(
                color,
                topLeft = Offset(i * barW * (1 + gapFraction), (size.height - h) / 2f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

/** Swipe a row to the left to remove it; the red track grows under the row as it moves. */
// confirmValueChange has no direct replacement; kept so the swipe behaves the same.
@Suppress("DEPRECATION")
@Composable
private fun SwipeToRemove(onRemove: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value != SwipeToDismissBoxValue.Settled) onRemove()
            value != SwipeToDismissBoxValue.Settled
        },
    )
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            if (state.dismissDirection != SwipeToDismissBoxValue.Settled) {
                val progress = state.progress.coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(scheme.errorContainer.copy(alpha = 0.4f + 0.6f * progress))
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Icon(
                        Icons.Rounded.Delete,
                        tr("Remove from queue"),
                        Modifier.graphicsLayer {
                            val k = 0.6f + 0.4f * progress
                            scaleX = k
                            scaleY = k
                        },
                        tint = scheme.onErrorContainer,
                    )
                }
            }
        },
    ) { content() }
}
