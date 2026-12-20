package com.dre698.yuki.player.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.yuki

/** Whether the draggable scroll handle is shown (Settings > Appearance > Layout). */
@Composable
private fun showScrollbar(): Boolean {
    val show by LocalContext.current.yuki.settings.showScrollbar.flow.collectAsStateWithLifecycle()
    return show
}

/** Pixel size of a list: average row height and how far it can scroll, so the handle follows the real scroll offset. */
private class ListStats(val avg: Float, val max: Float)

private fun LazyListState.stats(): ListStats? {
    val info = layoutInfo
    val rows = info.visibleItemsInfo
    if (rows.isEmpty()) return null
    val avg = rows.map { it.size }.average().toFloat().coerceAtLeast(1f)
    val content = avg * info.totalItemsCount + info.beforeContentPadding + info.afterContentPadding
    return ListStats(avg, (content - info.viewportSize.height).coerceAtLeast(1f))
}

/** Room kept free beside the rows for the scroll bar. */
private val SCROLLBAR_SPACE = 16.dp

private fun bubbleText(f: Float, total: Int, headerItems: Int, label: ((Int) -> String?)?): String =
    bubbleAt((f * (total - 1).coerceAtLeast(0)).roundToInt(), total, headerItems, label)

private fun bubbleAt(i: Int, total: Int, headerItems: Int, label: ((Int) -> String?)?): String {
    label?.invoke(i)?.let { return it }
    val items = (total - headerItems).coerceAtLeast(1)
    return "${(i - headerItems + 1).coerceIn(1, items)} / $items"
}

/**
 * The scroll bar of PixelPlayer: a thin track with a gap around the handle, which swells into a grip while
 * held. A bubble beside it shows where the list is (the section letter, or the position without letters).
 */
@Composable
private fun ScrollThumb(
    progress: () -> Float,
    bottomInset: Dp,
    bubble: (Float) -> String,
    onDrag: (Float) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var bubbleWidth by remember { mutableIntStateOf(0) }
    val currentProgress by rememberUpdatedState(progress)
    val currentDrag by rememberUpdatedState(onDrag)
    val held = pressed || dragging

    val width by animateDpAsState(if (held) 28.dp else 8.dp, tween(200), label = "thumbWidth")
    val grip by animateFloatAsState(if (held) 1f else 0f, tween(200), label = "thumbGrip")
    val label by animateFloatAsState(if (dragging) 1f else 0f, tween(180), label = "thumbLabel")

    val scheme = MaterialTheme.colorScheme
    val handleHeight = 48.dp
    BoxWithConstraints(Modifier.fillMaxSize().padding(top = 8.dp, bottom = bottomInset + 8.dp)) {
        val density = LocalDensity.current
        val handlePx = with(density) { handleHeight.toPx() }
        val trackPx = with(density) { maxHeight.toPx() - handlePx }.coerceAtLeast(1f)
        fun fraction() = if (dragging) dragFraction else currentProgress()

        Canvas(
            Modifier
                .align(Alignment.TopEnd)
                .width(24.dp)
                .fillMaxHeight()
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    })
                }
                .pointerInput(trackPx) {
                    var grab = 0f
                    fun moveTo(y: Float) {
                        dragFraction = ((y - grab) / trackPx).coerceIn(0f, 1f)
                        currentDrag(dragFraction)
                    }
                    detectVerticalDragGestures(
                        onDragStart = { at ->
                            val top = currentProgress() * trackPx
                            dragFraction = currentProgress()
                            dragging = true
                            // Grabbing the handle keeps it under the finger; elsewhere it jumps there.
                            if (at.y in top..(top + handlePx)) {
                                grab = at.y - top
                            } else {
                                grab = handlePx / 2f
                                moveTo(at.y)
                            }
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, _ ->
                        change.consume()
                        moveTo(change.position.y)
                    }
                },
        ) {
            val track = 8.dp.toPx()
            val gap = 8.dp.toPx()
            val right = size.width - 4.dp.toPx()
            val x = right - track / 2f
            val top = fraction() * trackPx
            if (top > gap) {
                drawLine(scheme.secondaryContainer, Offset(x, track / 2f), Offset(x, top - gap), track, StrokeCap.Round)
            }
            if (top + handlePx + gap < size.height) {
                drawLine(scheme.secondaryContainer, Offset(x, top + handlePx + gap), Offset(x, size.height - track / 2f), track, StrokeCap.Round)
            }
            val w = width.toPx()
            val round = CornerRadius(w / 2f)
            val flat = CornerRadius(minOf(6.dp.toPx(), w / 2f))
            val handle = Path().apply {
                addRoundRect(
                    RoundRect(
                        rect = Rect(Offset(right - w, top), Size(w, handlePx)),
                        topLeft = round, topRight = flat, bottomRight = flat, bottomLeft = round,
                    ),
                )
            }
            drawPath(handle, scheme.primary)
        }

        if (grip > 0f) {
            Icon(
                Icons.Rounded.UnfoldMore,
                null,
                tint = scheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        val x = -(4.dp + width / 2 - 12.dp).roundToPx()
                        IntOffset(x, (fraction() * trackPx + handlePx / 2f - 12.dp.toPx()).roundToInt())
                    }
                    .size(24.dp)
                    .graphicsLayer { alpha = grip; scaleX = grip; scaleY = grip },
            )
        }

        if (label > 0f) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        IntOffset(-42.dp.roundToPx(), (fraction() * trackPx + handlePx / 2f - 24.dp.toPx()).roundToInt())
                    }
                    .onSizeChanged { bubbleWidth = it.width }
                    .height(48.dp)
                    .widthIn(min = 48.dp)
                    .graphicsLayer {
                        alpha = if (bubbleWidth > 0) label else 0f
                        scaleX = 0.82f + 0.18f * label
                        scaleY = 0.82f + 0.18f * label
                    },
                shape = CircleShape,
                color = scheme.secondaryContainer,
                contentColor = scheme.onSecondaryContainer,
                tonalElevation = 6.dp,
                shadowElevation = 2.dp,
            ) {
                Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text(bubble(fraction()), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PaddingValues.withScrollbar(shown: Boolean): PaddingValues {
    if (!shown) return this
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(direction),
        top = calculateTopPadding(),
        end = calculateEndPadding(direction) + SCROLLBAR_SPACE,
        bottom = calculateBottomPadding(),
    )
}

/** A [LazyColumn] with a draggable scroll bar. [headerItems] counts items before the first real row. */
@Composable
fun FastScrollLazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    bottomInset: Dp = 0.dp,
    headerItems: Int = 0,
    label: ((Int) -> String?)? = null,
    listModifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val showBar = showScrollbar()
    val progress by remember(state) {
        derivedStateOf {
            val st = state.stats()
            when {
                !state.canScrollBackward -> 0f
                !state.canScrollForward -> 1f
                st == null -> 0f
                else -> ((state.firstVisibleItemIndex * st.avg + state.firstVisibleItemScrollOffset) / st.max).coerceIn(0f, 1f)
            }
        }
    }
    val enabled by remember(state) {
        derivedStateOf { state.canScrollForward || state.canScrollBackward }
    }
    Box(modifier) {
        LazyColumn(Modifier.fillMaxSize().then(listModifier), state = state, contentPadding = contentPadding.withScrollbar(enabled && showBar), content = content)
        if (enabled && showBar) ScrollThumb(
            progress = { progress },
            bottomInset = bottomInset,
            bubble = { f ->
                val n = state.layoutInfo.totalItemsCount
                val st = state.stats()
                val i = if (st == null) 0 else (f * st.max / st.avg).roundToInt().coerceIn(0, (n - 1).coerceAtLeast(0))
                bubbleAt(i, n, headerItems, label)
            },
            onDrag = { f ->
                val n = state.layoutInfo.totalItemsCount
                val st = state.stats()
                if (n > 0 && st != null) scope.launch {
                    val target = f * st.max
                    val idx = (target / st.avg).toInt().coerceIn(0, n - 1)
                    state.scrollToItem(idx, (target - idx * st.avg).roundToInt())
                }
            },
        )
    }
}

/** A [LazyVerticalGrid] with a draggable scroll bar. */
@Composable
fun FastScrollLazyGrid(
    columns: GridCells,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    bottomInset: Dp = 0.dp,
    label: ((Int) -> String?)? = null,
    content: LazyGridScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val showBar = showScrollbar()
    val progress by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val range = (info.totalItemsCount - info.visibleItemsInfo.size).coerceAtLeast(1)
            val size = info.visibleItemsInfo.firstOrNull()?.size?.height?.coerceAtLeast(1) ?: 1
            when {
                !state.canScrollBackward -> 0f
                !state.canScrollForward -> 1f
                else -> ((state.firstVisibleItemIndex + state.firstVisibleItemScrollOffset / size.toFloat()) / range).coerceIn(0f, 1f)
            }
        }
    }
    val enabled by remember(state) {
        derivedStateOf { state.canScrollForward || state.canScrollBackward }
    }
    Box(modifier) {
        LazyVerticalGrid(
            columns, Modifier.fillMaxSize(), state = state, contentPadding = contentPadding.withScrollbar(enabled && showBar),
            verticalArrangement = verticalArrangement, horizontalArrangement = horizontalArrangement, content = content,
        )
        if (enabled && showBar) ScrollThumb(
            progress = { progress },
            bottomInset = bottomInset,
            bubble = { f -> bubbleText(f, state.layoutInfo.totalItemsCount, 0, label) },
            onDrag = { f ->
                val n = state.layoutInfo.totalItemsCount
                if (n > 0) scope.launch { state.scrollToItem((f * (n - 1)).roundToInt()) }
            },
        )
    }
}
