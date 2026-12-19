package com.dre698.yuki.player.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

private fun fractionAt(x: Float, width: Int, edgePx: Float): Float {
    val span = (width - 2 * edgePx).coerceAtLeast(1f)
    return ((x - edgePx) / span).coerceIn(0f, 1f)
}

/** Tap or drag to seek. The wave flattens while paused or dragging; the thumb grows while dragging. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WavySeekBar(
    progress: Float,
    isPlaying: Boolean,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    /** How much of its height the thumb has, 0..1; the player page grows it in while the mini player opens (the mini player's bar has no thumb). Only read while drawing. */
    thumbScale: () -> Float = { 1f },
    /**
     * True while this bar is in flight during the mini/full player morph. The wave's own motion runs on each bar's own
     * clock, so the mini player's bar and this one are never in step; flattened like this the wave is gone before the
     * pieces have moved far apart, instead of two waves caught at different phases. A plain Boolean, not a lambda: it
     * only changes twice per morph, so reading it does not recompose the bar every frame.
     */
    flat: Boolean = false,
) {
    val density = LocalDensity.current
    val edge = 8.dp
    val edgePx = with(density) { edge.toPx() }
    val stroke = remember(density) { Stroke(width = with(density) { 6.dp.toPx() }, cap = StrokeCap.Round) }

    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging ?: progress.coerceIn(0f, 1f)

    val amplitude by animateFloatAsState(
        targetValue = if (isPlaying && dragging == null && !flat) 1f else 0f,
        animationSpec = tween(300),
        label = "amplitude",
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (dragging != null) 36.dp else 26.dp,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "thumbHeight",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset -> onSeek(fractionAt(offset.x, size.width, edgePx)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> dragging = fractionAt(offset.x, size.width, edgePx) },
                    onDragEnd = {
                        dragging?.let(onSeek)
                        dragging = null
                    },
                    onDragCancel = { dragging = null },
                ) { change, _ ->
                    dragging = fractionAt(change.position.x, size.width, edgePx)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        LinearWavyProgressIndicator(
            progress = { shown },
            modifier = Modifier.fillMaxWidth().padding(horizontal = edge),
            color = color,
            trackColor = trackColor,
            stroke = stroke,
            trackStroke = stroke,
            gapSize = 10.dp,
            stopSize = 4.dp,
            amplitude = { amplitude },
            wavelength = 32.dp,
            waveSpeed = 16.dp,
        )
        Canvas(Modifier.fillMaxSize()) {
            val x = edgePx + (size.width - 2 * edgePx) * shown
            val w = 6.dp.toPx()
            val h = thumbHeight.toPx() * thumbScale().coerceIn(0f, 1f)
            if (h < 0.5f) return@Canvas
            drawRoundRect(
                color = color,
                topLeft = Offset(x - w / 2f, size.height / 2f - h / 2f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2f, w / 2f),
            )
        }
    }
}
