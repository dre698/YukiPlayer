package com.dre698.yuki.player.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.dre698.yuki.player.i18n.tr

data class NavDestination(val label: String, val icon: ImageVector)

private val BarHeight = 64.dp
private val BarPadding = 4.dp
private val BarMaxWidth = 400.dp
private val IconSize = 24.dp
private val LabelGap = 8.dp

private val CompactBarHeight = 56.dp
private val CompactIconSize = 22.dp

/** The spring may overshoot a little past 1 for a soft bounce, but never below 0. */
private const val MaxExpansion = 1.1f

/**
 * Floating Material capsule without blur. The selected item is a pill that hugs its icon and label;
 * the leftover width is shared equally as padding by every item, so the other icons slide sideways
 * to make room. Widths are computed in the layout pass, so nothing recomposes per frame.
 */
@Composable
fun FloatingNavBar(
    destinations: List<NavDestination>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Flattens the top corners so the bar docks under the mini player. */
    attached: Boolean = false,
    /** A smaller bar: shorter, with a smaller icon and corners. */
    compact: Boolean = false,
    /** Spans the whole width with square bottom corners; the bar reaches the screen edge and its items stay above [bottomInset]. */
    fullWidth: Boolean = false,
    bottomInset: Dp = 0.dp,
) {
    if (destinations.isEmpty()) return

    val barHeight = if (compact) CompactBarHeight else BarHeight
    val iconSize = if (compact) CompactIconSize else IconSize
    // A corner bigger than half the bar would only squash into a pill, and the smooth shape does not clamp it.
    val barCorner = navBarCorner(compact).coerceAtMost(barHeight / 2)
    val smooth = smoothCornersEnabled()

    val barColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val pillColor = MaterialTheme.colorScheme.secondaryContainer
    val spec = remember {
        spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
    }

    val labels = destinations.map { tr(it.label) }
    val labelStyle = MaterialTheme.typography.labelLarge
    val textMeasurer = rememberTextMeasurer()
    val labelWidths = remember(labels, labelStyle, textMeasurer) {
        labels.map { textMeasurer.measure(text = it, style = labelStyle, softWrap = false, maxLines = 1).size.width }
    }

    val expansions = destinations.indices.map { index ->
        animateFloatAsState(
            targetValue = if (index == selectedIndex) 1f else 0f,
            animationSpec = spec,
            label = "navItemExpansion",
        )
    }
    val pillAlphas = destinations.indices.map { index ->
        animateFloatAsState(
            targetValue = if (index == selectedIndex) 1f else 0f,
            animationSpec = spec,
            label = "navItemPill",
        )
    }

    val topCorner by animateDpAsState(if (attached) 0.dp else barCorner, label = "navTopCorner")
    val flush = animateFloatAsState(if (attached) 1f else 0f, label = "navFlush")

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = if (fullWidth) Modifier.fillMaxWidth() else Modifier.width(maxWidth.coerceAtMost(BarMaxWidth)),
            shape = if (fullWidth) {
                cornerShape(smooth, topStart = topCorner, topEnd = topCorner, bottomEnd = 0.dp, bottomStart = 0.dp)
            } else {
                cornerShape(smooth, topStart = topCorner, topEnd = topCorner, bottomEnd = barCorner, bottomStart = barCorner)
            },
            color = barColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 3.dp,
        ) {
            Layout(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (fullWidth) bottomInset else 0.dp)
                    .height(barHeight)
                    .padding(BarPadding)
                    .selectableGroup(),
                content = {
                    destinations.forEachIndexed { index, destination ->
                        NavItem(
                            destination = destination,
                            selected = index == selectedIndex,
                            expansion = expansions[index],
                            pillAlpha = pillAlphas[index],
                            pillColor = pillColor,
                            edge = when (index) {
                                0 -> -1
                                destinations.lastIndex -> 1
                                else -> 0
                            },
                            flush = flush,
                            iconSize = iconSize,
                            onClick = { if (index != selectedIndex) onSelect(index) },
                        )
                    }
                },
            ) { measurables, constraints ->
                val n = measurables.size
                val total = constraints.maxWidth
                val height = constraints.maxHeight
                val iconPx = iconSize.roundToPx()
                val gapPx = LabelGap.roundToPx()

                val contents = FloatArray(n) { i ->
                    val e = expansions[i].value.coerceIn(0f, MaxExpansion)
                    iconPx + (labelWidths[i] + gapPx) * e
                }
                val pad = ((total - contents.sum()) / (2f * n)).coerceAtLeast(0f)
                val widths = FloatArray(n) { contents[it] + 2f * pad }
                val widthsSum = widths.sum()
                val fit = if (widthsSum > total) total / widthsSum else 1f

                val bounds = IntArray(n + 1)
                var acc = 0f
                for (i in 0 until n) {
                    acc += widths[i] * fit
                    bounds[i + 1] = if (i == n - 1) total else acc.roundToInt()
                }

                val placeables = measurables.mapIndexed { i, measurable ->
                    measurable.measure(Constraints.fixed((bounds[i + 1] - bounds[i]).coerceAtLeast(0), height))
                }
                layout(total, height) {
                    placeables.forEachIndexed { i, placeable -> placeable.placeRelative(bounds[i], 0) }
                }
            }
        }
    }
}

@Composable
private fun NavItem(
    destination: NavDestination,
    selected: Boolean,
    expansion: State<Float>,
    pillAlpha: State<Float>,
    pillColor: Color,
    edge: Int,
    flush: State<Float>,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    val tint = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val alpha = pillAlpha.value.coerceIn(0f, 1f)
                if (alpha <= 0f) return@drawBehind
                // Docked under the mini player, the first/last pill squares its outer top corner so it
                // lines up with the bar's flat top edge; the usual gap around the pill stays.
                val t = if (edge == 0) 0f else flush.value.coerceIn(0f, 1f)
                val half = size.height / 2f
                val left = 0f
                val right = size.width
                val top = 0f
                val bottom = size.height
                val inner = half
                val outerTop = half * (1f - t)
                val outerBottom = half
                val tl = if (edge < 0) outerTop else inner
                val bl = if (edge < 0) outerBottom else inner
                val tr = if (edge > 0) outerTop else inner
                val br = if (edge > 0) outerBottom else inner
                val path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left, top, right, bottom,
                            CornerRadius(tl), CornerRadius(tr), CornerRadius(br), CornerRadius(bl),
                        ),
                    )
                }
                drawPath(path, pillColor, alpha = alpha)
            }
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(destination.icon, tr(destination.label), Modifier.size(iconSize), tint = tint)
        // The label's width follows the expansion, so the icon glides into place. Never negative.
        Text(
            text = tr(destination.label),
            modifier = Modifier
                .clipToBounds()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0))
                    val e = expansion.value.coerceIn(0f, 1f)
                    val width = (placeable.width * e).roundToInt().coerceAtLeast(0)
                    layout(width, placeable.height) { placeable.placeRelative(0, 0) }
                }
                .graphicsLayer { alpha = expansion.value.coerceIn(0f, 1f) }
                .padding(start = LabelGap),
            color = tint,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    }
}
