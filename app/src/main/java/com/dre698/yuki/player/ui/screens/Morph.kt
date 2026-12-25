package com.dre698.yuki.player.ui.screens

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import com.dre698.yuki.player.ui.components.ButtonMorph
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * How long the mini player, the full player and the lyrics page take to morph into each other, and how it eases (slow
 * start, long soft landing). A tween and not a spring: a spring is at its fastest right at the start, so every piece
 * snapped off in the first frames, and it stops with a small jump at the end; this one eases in, glides, and lands
 * exactly on 1. Change these two to retime all the morphs at once.
 */
internal const val MORPH_MS = 600

/** [MORPH_MS] at the chosen animation speed, in percent. */
internal fun morphMs(speed: Int): Int = MORPH_MS * 100 / speed.coerceIn(50, 200)
internal val MORPH_EASING = CubicBezierEasing(0.4f, 0f, 0.1f, 1f)

/**
 * How close to closed the player has to be before the mini card takes over from it. The swap used to happen at 0.001,
 * which is about a pixel and a half from the mini card: the close crept the last of that distance very slowly (the long
 * soft landing) and then the full player was cut away short of the mini card, which read as a magnet pulling it the
 * last pixel. At this value the swap happens on the closing frame itself, a few hundredths of a pixel from the mini card.
 */
internal const val HANDOFF_EPS = 0.00002f

/** The pieces the mini player and the full player share; each one travels from its mini spot to its full spot while the player opens. */
enum class MorphPart { Title, Artist, Seek, Play, Next, Prev, Preview, Labels, Collapse }

/** How a piece is resized on the way: text and buttons keep their proportions, the seek bar stretches. */
enum class MorphMode { Text, Button, Bar, BarX, Move }

/** Where each shared piece sits on screen in the mini player and in the full player. */
@Stable
class MorphSpots {
    val mini = mutableStateMapOf<MorphPart, Rect>()
    val full = mutableStateMapOf<MorphPart, Rect>()
    /** The mini player's own font sizes (sp) and the corner of its play button (px), so the full player can start from the same look. */
    val miniSp = mutableStateMapOf<MorphPart, Float>()
    val miniCorner = mutableStateMapOf<MorphPart, Float>()
}

/** Reports this piece's bounds; put it before [morphFromMini] so the bounds are the untransformed ones. */
internal fun Modifier.morphSpot(into: MutableMap<MorphPart, Rect>, part: MorphPart): Modifier =
    onGloballyPositioned { into[part] = it.boundsInRoot() }

/** Draws a full-player piece at its mini-player spot when [progress] is 0 and at its own spot when it is 1. */
internal fun Modifier.morphFromMini(
    spots: MorphSpots,
    part: MorphPart,
    mode: MorphMode,
    progress: () -> Float,
    /** Text: the font size (sp) it has in the full player, to scale from the mini player's size. */
    fullSp: Float = 0f,
    /** Bar: how far the drawn bar is inset from the measured bounds on each side. */
    inset: Dp = 0.dp,
): Modifier =
    graphicsLayer {
        val f = progress().coerceIn(0f, 1f)
        val from = spots.mini[part]
        val to = spots.full[part]
        if (f >= 1f) return@graphicsLayer
        // Spots not measured yet (first frame): stay hidden instead of flashing at the final position.
        if (from == null || to == null || from.isEmpty || to.isEmpty) {
            alpha = 0f
            return@graphicsLayer
        }
        val inv = 1f - f
        when (mode) {
            MorphMode.Text -> {
                // Same size as the mini text at the start, anchored at its left edge.
                val sp = spots.miniSp[part] ?: 0f
                val k0 = if (fullSp > 0f && sp > 0f) sp / fullSp else from.height / to.height
                val k = k0 * inv + f
                transformOrigin = TransformOrigin(0f, 0.5f)
                scaleX = k
                scaleY = k
                translationX = (from.left - to.left) * inv
                translationY = (from.center.y - to.center.y) * inv
            }
            MorphMode.Button -> {
                val k = from.height / to.height * inv + f
                transformOrigin = TransformOrigin(0.5f, 0.5f)
                scaleX = k
                scaleY = k
                translationX = (from.center.x - to.center.x) * inv
                translationY = (from.center.y - to.center.y) * inv
            }
            MorphMode.Move -> {
                // Only travels; the button reshapes itself (see ButtonMorph).
                translationX = (from.center.x - to.center.x) * inv
                translationY = (from.center.y - to.center.y) * inv
            }
            MorphMode.BarX -> {
                // Only stretches sideways, so the wave keeps its height and the thumb its thickness.
                val k = from.width / to.width * inv + f
                transformOrigin = TransformOrigin(0.5f, 0.5f)
                scaleX = k
                translationX = (from.center.x - to.center.x) * inv
                translationY = (from.center.y - to.center.y) * inv
            }
            MorphMode.Bar -> {
                // The drawn bar is narrower than the box around it; scale so the bar itself lands on the mini bar.
                val drawn = (to.width - 2f * inset.toPx()).coerceAtLeast(1f)
                val k = from.width / drawn * inv + f
                transformOrigin = TransformOrigin(0.5f, 0.5f)
                scaleX = k
                scaleY = k
                translationX = (from.center.x - to.center.x) * inv
                translationY = (from.center.y - to.center.y) * inv
            }
        }
    }

internal fun smooth(t: Float): Float = t * t * (3f - 2f * t)

/**
 * For pieces the mini player does not have: invisible until the player is [from] open, fully there at [to].
 * [dy] is how far below (or above, if negative) it starts, [scaleFrom] the size it grows from.
 */
internal fun Modifier.morphEnter(progress: () -> Float, from: Float, to: Float, dy: Dp = 0.dp, scaleFrom: Float = 1f): Modifier =
    graphicsLayer {
        val t = smooth(((progress() - from) / (to - from)).coerceIn(0f, 1f))
        alpha = t
        translationY = (1f - t) * dy.toPx()
        val s = scaleFrom + (1f - scaleFrom) * t
        scaleX = s
        scaleY = s
    }

/** Like [morphEnter], but the piece slides out sideways from behind [anchor] (a piece that is already there). */
internal fun Modifier.morphEmerge(spots: MorphSpots, part: MorphPart, anchor: MorphPart, progress: () -> Float, from: Float, to: Float): Modifier =
    graphicsLayer {
        val t = smooth(((progress() - from) / (to - from)).coerceIn(0f, 1f))
        alpha = t
        val s = 0.6f + 0.4f * t
        scaleX = s
        scaleY = s
        val own = spots.full[part]
        val a = spots.full[anchor]
        if (own != null && a != null) translationX = (a.center.x - own.center.x) * (1f - t)
    }

/** A piece that waits off screen ([dx] to the right, [dy] down; negative goes left or up) and slides to its place between [from] and [to]. */
internal fun Modifier.morphSlide(progress: () -> Float, from: Float, to: Float, dx: Dp = 0.dp, dy: Dp = 0.dp): Modifier =
    graphicsLayer {
        val t = smooth(((progress() - from) / (to - from)).coerceIn(0f, 1f))
        translationX = (1f - t) * dx.toPx()
        translationY = (1f - t) * dy.toPx()
    }

/** The reverse of [morphSlide] for the lyrics page: the piece slides [dx] to the right, off the screen, between 0 and [to] of the opening, and slides back in on the way down. */
internal fun Modifier.lyricsSlideOut(progress: () -> Float, to: Float, dx: Dp): Modifier =
    graphicsLayer {
        val t = smooth((progress() / to).coerceIn(0f, 1f))
        translationX = t * dx.toPx()
    }

/** Blends the piece's colour from [miniColor] (at the start) into its own: only text and icon pixels change colour. */
internal fun Modifier.morphTint(miniColor: Color, progress: () -> Float): Modifier =
    graphicsLayer {
        // Only while it travels is the piece drawn through its own layer.
        compositingStrategy = if (progress() < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }.drawWithContent {
        drawContent()
        val a = 1f - progress().coerceIn(0f, 1f)
        if (a > 0f) drawRect(miniColor.copy(alpha = a), blendMode = BlendMode.SrcAtop)
    }

/** For [morphFromMini] on a button that reshapes itself: the look it starts from and how it changes. */
internal fun morphButton(
    spots: MorphSpots,
    part: MorphPart,
    progress: () -> Float,
    miniContainer: Color,
    miniContent: Color,
    miniIconScale: Float,
): () -> ButtonMorph? = {
    val f = progress().coerceIn(0f, 1f)
    val from = spots.mini[part]
    val to = spots.full[part]
    if (f >= 1f || from == null || to == null || from.isEmpty || to.isEmpty) {
        null
    } else {
        ButtonMorph(f, from.width, from.height, spots.miniCorner[part] ?: (from.height / 2f), miniContainer, miniContent, miniIconScale)
    }
}

/** Grows out of the gap between two mini player pieces: it follows the middle of the gap as the pieces move apart and fades in between [from] and [to]. */
internal fun Modifier.morphGap(spots: MorphSpots, part: MorphPart, above: MorphPart, below: MorphPart, progress: () -> Float, from: Float, to: Float): Modifier =
    graphicsLayer {
        val f = progress().coerceIn(0f, 1f)
        alpha = smooth(((f - from) / (to - from)).coerceIn(0f, 1f))
        val own = spots.full[part]
        val a = spots.mini[above]
        val b = spots.mini[below]
        if (own != null && a != null && b != null) translationY = ((a.bottom + b.top) / 2f - own.center.y) * (1f - f)
    }

/** Slides out from under a mini player piece ([anchor]) and follows it while it moves, fading in between [from] and [to]. */
internal fun Modifier.morphTrail(spots: MorphSpots, part: MorphPart, anchor: MorphPart, progress: () -> Float, from: Float, to: Float): Modifier =
    graphicsLayer {
        val f = progress().coerceIn(0f, 1f)
        alpha = smooth(((f - from) / (to - from)).coerceIn(0f, 1f))
        val own = spots.full[part]
        val a = spots.mini[anchor]
        if (own != null && a != null) translationY = (a.bottom - own.center.y) * (1f - f)
    }

/** Shared between the full player and the root's flying cover while the lyrics page opens. */
@Stable
class LyricsMorph {
    /** How far the lyrics page is open, 0..1; only read in layer and draw blocks. */
    var source: () -> Float = { 0f }
    /** Where the lyrics page's small cover sits on screen. */
    var pillArt by mutableStateOf(Rect.Zero)
}

/** A player page piece that is faded (and drifted by [dy], shrunk to [scaleTo]) out while the lyrics page opens, gone at [to]. */
internal fun Modifier.lyricsLeave(progress: () -> Float, to: Float = 0.3f, dy: Dp = 0.dp, scaleTo: Float = 1f): Modifier =
    graphicsLayer {
        val t = smooth((progress() / to).coerceIn(0f, 1f))
        alpha = 1f - t
        translationY = t * dy.toPx()
        val s = 1f + (scaleTo - 1f) * t
        scaleX = s
        scaleY = s
    }

/** The lyrics page's copy of a piece: only shown while the page is open or moving, so it never sits on top of the player page's own piece once the page is closed (it stays composed until its exit finishes). */
internal fun Modifier.lyricsTakeover(progress: () -> Float): Modifier =
    graphicsLayer { alpha = if (progress() > 0.001f) 1f else 0f }

/** A player page piece that fades out between [from] and [to] while the lyrics page opens, so the lyrics page's copy can fade in over it first and nothing dips in between. */
internal fun Modifier.lyricsFade(progress: () -> Float, from: Float, to: Float): Modifier =
    graphicsLayer { alpha = 1f - smooth(((progress() - from) / (to - from)).coerceIn(0f, 1f)) }

/**
 * The lyrics page's seek bar starts exactly like the player page's: same spot, same width. Its width is laid out
 * (not scaled) from there to its own, so the wave keeps its wavelength and the strokes their thickness and the
 * hand-over is not a visible change of shape. Wrap it in a box that is its final size and carries the spot.
 */
internal fun Modifier.seekFromPlayer(spots: MorphSpots, progress: () -> Float): Modifier = layout { measurable, constraints ->
    val f = progress().coerceIn(0f, 1f)
    val from = spots.mini[MorphPart.Seek]
    val to = spots.full[MorphPart.Seek]
    val linked = f < 1f && from != null && to != null && !from.isEmpty && !to.isEmpty
    val w = if (linked) (from.width + (to.width - from.width) * f).roundToInt().coerceAtLeast(0) else constraints.maxWidth
    val dx = if (linked) (from.center.x - to.center.x) * (1f - f) else 0f
    val dy = if (linked) (from.center.y - to.center.y) * (1f - f) else 0f
    val placeable = measurable.measure(Constraints.fixedWidth(w))
    layout(constraints.maxWidth, placeable.height) {
        placeable.placeWithLayer((constraints.maxWidth - w) / 2, 0) {
            translationX = dx
            translationY = dy
        }
    }
}

/**
 * The player page's seek bar rides along while the lyrics page opens and closes: same spot and width as the lyrics
 * page's bar at every moment (see [seekFromPlayer]), like the preview line does. The swap between the two is then a
 * crossfade in place, and on the way back the bar is already where it belongs when the lyrics page's bar is gone.
 * Put it after the bar's own [morphSpot] calls so it does not move what they measure.
 */
internal fun Modifier.seekWithLyrics(spots: MorphSpots, progress: () -> Float): Modifier = layout { measurable, constraints ->
    val f = progress().coerceIn(0f, 1f)
    val from = spots.mini[MorphPart.Seek]
    val to = spots.full[MorphPart.Seek]
    val linked = f > 0f && from != null && to != null && !from.isEmpty && !to.isEmpty
    val w = if (linked) (from.width + (to.width - from.width) * f).roundToInt().coerceAtLeast(0) else constraints.maxWidth
    val dx = if (linked) (to.center.x - from.center.x) * f else 0f
    val dy = if (linked) (to.center.y - from.center.y) * f else 0f
    val placeable = measurable.measure(Constraints.fixedWidth(w))
    layout(constraints.maxWidth, placeable.height) {
        placeable.placeWithLayer((constraints.maxWidth - w) / 2, 0) {
            translationX = dx
            translationY = dy
        }
    }
}

/**
 * The plate behind the lyrics page's seek bar follows the bar from the player's bar and grows with it, from as wide as
 * that bar and a thin strip to the full plate, so it comes out from behind the bar as the bar widens.
 * [padX] and [padY] are how far the plate reaches past the bar on each side.
 */
internal fun Modifier.seekPlate(spots: MorphSpots, progress: () -> Float, padX: Dp, padY: Dp): Modifier =
    graphicsLayer {
        val f = progress().coerceIn(0f, 1f)
        if (f >= 1f) return@graphicsLayer
        val from = spots.mini[MorphPart.Seek]
        val to = spots.full[MorphPart.Seek]
        if (from == null || to == null || from.isEmpty || to.isEmpty) {
            alpha = smooth(((f - 0.35f) / 0.65f).coerceIn(0f, 1f))
            return@graphicsLayer
        }
        val inv = 1f - f
        val fullW = to.width + 2f * padX.toPx()
        val startW = from.width
        // The plate starts as thin as the bar's own stroke and grows to its height.
        val startH = 0.3f
        transformOrigin = TransformOrigin(0.5f, 0.5f)
        scaleX = (startW + (fullW - startW) * f) / fullW
        scaleY = startH + (1f - startH) * f
        translationX = (from.center.x - to.center.x) * inv
        translationY = (from.center.y - to.center.y) * inv
        alpha = smooth((f / 0.5f).coerceIn(0f, 1f))
    }

/** A player page piece whose copy on the lyrics page takes over the moment the page starts to open. */
internal fun Modifier.lyricsHandover(progress: () -> Float): Modifier =
    graphicsLayer { alpha = if (progress() > 0.001f) 0f else 1f }

/**
 * The lyrics list opens out of the one-line preview: at the start the sung line sits where the preview line is, at the
 * preview's size, and the other lines are still hidden ([LyricsPane]'s `inactiveAlpha`). [line] is false for lyrics
 * that have no sung line to start from (static, instrumental, still loading); those just rise in.
 * Spots: `mini[Preview]` is the preview, `full[Preview]` the box that holds the list.
 */
/** How far into the opening the preview line and the sung line trade places; the preview rides along with the line until then. */
internal const val LYRICS_CROSS = 0.5f

/** The sung line's size at the start, as a fraction of its size in the list: the preview's 17sp against the list's 28sp row at 1.04 scale. */
private fun lyricsStartScale(textScale: Float): Float = (17f / (28f * 1.04f * textScale)).coerceIn(0.2f, 1f)

/**
 * The preview line travels with the sung line while the lyrics page opens and closes, at the same spot and size, so the
 * swap between the two is a crossfade in place and not a fade at a fixed point. Put this after the preview's own
 * [morphSpot] calls so it does not move what they measure.
 */
internal fun Modifier.previewWithLyrics(spots: MorphSpots, progress: () -> Float, textScale: Float, line: Boolean): Modifier =
    graphicsLayer {
        val p = progress().coerceIn(0f, 1f)
        if (p <= 0f || !line) return@graphicsLayer
        val from = spots.mini[MorphPart.Preview]
        val to = spots.full[MorphPart.Preview]
        if (from == null || to == null || from.isEmpty || to.isEmpty) return@graphicsLayer
        val padX = 12.dp.toPx()
        val textX = 4.dp.toPx()
        val anchorY = to.height * 0.3f + 10.dp.toPx() + 17.dp.toPx() * textScale
        val k0 = lyricsStartScale(textScale)
        transformOrigin = TransformOrigin(textX / size.width, 0.5f)
        val s = (k0 * (1f - p) + p) / k0
        scaleX = s
        scaleY = s
        translationX = ((to.left + padX) - (from.left + textX)) * p
        translationY = ((to.top + anchorY) - from.center.y) * p
    }

internal fun Modifier.lyricsFromPreview(spots: MorphSpots, progress: () -> Float, textScale: Float, line: Boolean, perLine: Boolean = false): Modifier =
    graphicsLayer {
        val p = progress().coerceIn(0f, 1f)
        // Without a preview line the rows animate themselves, so the box stays put.
        if (perLine || p >= 1f) return@graphicsLayer
        val from = spots.mini[MorphPart.Preview]
        val to = spots.full[MorphPart.Preview]
        val inv = 1f - p
        if (!line || from == null || to == null || from.isEmpty || to.isEmpty) {
            alpha = smooth(((p - 0.25f) / 0.6f).coerceIn(0f, 1f))
            translationY = inv * 48.dp.toPx()
            return@graphicsLayer
        }
        // Where the sung line sits in the list: below the 30% top padding, inside the row's own padding.
        val padX = 12.dp.toPx()
        val anchorY = size.height * 0.3f + 10.dp.toPx() + 17.dp.toPx() * textScale
        val k = lyricsStartScale(textScale) * inv + p
        transformOrigin = TransformOrigin(padX / size.width, anchorY / size.height)
        scaleX = k
        scaleY = k
        translationX = (from.left + 4.dp.toPx() - (to.left + padX)) * inv
        translationY = (from.center.y - (to.top + anchorY)) * inv
    }
