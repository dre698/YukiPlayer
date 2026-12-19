package com.dre698.yuki.player.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import com.dre698.yuki.player.yuki
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * One line of text that fits as it is, and that scrolls when it is too long, after PixelPlayer's: it waits two
 * seconds, then scrolls in a loop; both ends fade out, and the start only once it is scrolling.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MarqueeText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    fade: Dp = 20.dp,
    /**
     * False holds the text at rest (the same clipped, end-faded look it has before it starts to scroll) and drops any
     * scroll position. basicMarquee keeps its own clock from the moment it is composed, so the mini player's copy and
     * the full player's copy of a title never share an offset; both are held at rest while the player is in flight, so
     * whichever one takes over lands on the same frame as the other. Flipping it restarts the two second wait.
     */
    animate: Boolean = true,
) {
    val measurer = rememberTextMeasurer()
    val resolved = style.merge(color = color, fontSize = fontSize, fontWeight = fontWeight, lineHeight = lineHeight)
    val enabled by LocalContext.current.yuki.settings.marqueeText.flow.collectAsStateWithLifecycle()
    if (!enabled) {
        Text(text, modifier = modifier, style = resolved, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        return
    }
    // A fresh node on every flip, so the scroll offset is back at the start and not wherever the last run stopped.
    key(animate) {
    BoxWithConstraints(modifier) {
        val maxWidth = constraints.maxWidth
        val textWidth = remember(text, resolved) {
            measurer.measure(text, resolved, softWrap = false, maxLines = 1, constraints = Constraints()).size.width
        }
        val overflow = maxWidth != Constraints.Infinity && textWidth > maxWidth
        var scrolling by remember(text, overflow) { mutableStateOf(false) }
        LaunchedEffect(text, overflow) {
            scrolling = false
            if (overflow && animate) {
                kotlinx.coroutines.delay(2000)
                scrolling = true
            }
        }
        val startFade by animateFloatAsState(if (scrolling) 0f else 1f, tween(500), label = "marquee start fade")
        Text(
            text,
            style = resolved,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = if (!overflow) Modifier else Modifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val edge = fade.toPx().coerceAtMost(size.width / 2f)
                    // The start: opaque while resting, fading out once the text moves.
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Black.copy(alpha = startFade), Color.Black),
                            startX = 0f,
                            endX = edge,
                        ),
                        size = Size(edge, size.height),
                        blendMode = BlendMode.DstIn,
                    )
                    // The end: always fades into the edge.
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Black, Color.Transparent),
                            startX = size.width - edge,
                            endX = size.width,
                        ),
                        topLeft = Offset(size.width - edge, 0f),
                        size = Size(edge, size.height),
                        blendMode = BlendMode.DstIn,
                    )
                }
                .then(
                    if (!animate) Modifier else Modifier.basicMarquee(
                        iterations = Int.MAX_VALUE,
                        initialDelayMillis = 2000,
                        repeatDelayMillis = 1500,
                        spacing = MarqueeSpacing(48.dp),
                        velocity = 40.dp,
                    ),
                ),
        )
    }
    }
}
