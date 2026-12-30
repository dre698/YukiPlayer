package com.dre698.yuki.player.ui.components

import com.dre698.yuki.player.ui.theme.LyricsFontStyle
import kotlin.math.sqrt
import kotlin.math.sin
import kotlin.math.exp
import kotlin.math.cos
import androidx.compose.animation.core.Easing
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring as motionSpring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dre698.yuki.player.data.LowRam
import com.dre698.yuki.player.lyrics.LyricLine
import com.dre698.yuki.player.lyrics.LyricWord
import com.dre698.yuki.player.lyrics.Lyrics
import kotlinx.coroutines.delay
import kotlin.math.abs
import com.dre698.yuki.player.i18n.tr

private enum class LineRole { Past, Active, Future }

/** Strength of words not sung yet; upcoming lines use the same, so both read as one color. */
internal const val UNSUNG_ALPHA = 0.45f

/** Flips Start/End (and Left/Right) for a duet line sung by the secondary voice. Center is left alone. */
private fun TextAlign.opposite(): TextAlign = when (this) {
    TextAlign.Start -> TextAlign.End
    TextAlign.End -> TextAlign.Start
    TextAlign.Left -> TextAlign.Right
    TextAlign.Right -> TextAlign.Left
    else -> this
}

/** One curve for scroll, dim, blur and scale, so a handover reads as a single movement. */
private val LyricEasing = CubicBezierEasing(0.41f, 0f, 0.12f, 0.99f)
private const val LYRIC_SETTLE_MS = 400
private const val SCROLL_MS = 500
/** Pull of the spring that takes over a glide cut off by the next line change. */
private const val RETARGET_STIFFNESS = 180f

/**
 * Rows after the one being scrolled to set off slightly later than the row before it, up to
 * [STAGGER_STEPS] rows back, so the spacing opens as the panel leaves and closes as it arrives.
 */
private const val STAGGER_STEPS = 3
private const val STAGGER_FRACTION = 0.06f

/** One handover: which one it is and how far the list is going. */
private class ScrollRun(val id: Int, val delta: Float)

/**
 * Where the glide has been over the last frames. A trailing row is drawn where the list was a moment
 * ago, which stays continuous however often the glide is retargeted.
 */
private class ScrollTrail {
    private val times = LongArray(TRAIL_SIZE)
    private val positions = FloatArray(TRAIL_SIZE)
    private var head = 0
    private var count = 0

    /** Distance glided so far, in pixels. */
    var total = 0f

    /** Time of the last recorded frame; reading it redraws the trailing rows. */
    val clock = mutableLongStateOf(0L)

    val latest: Float get() = if (count == 0) total else positions[(head - 1 + TRAIL_SIZE) % TRAIL_SIZE]

    fun record(nanos: Long) {
        times[head] = nanos
        positions[head] = total
        head = (head + 1) % TRAIL_SIZE
        if (count < TRAIL_SIZE) count++
        clock.longValue = nanos
    }

    /** How far behind the list a row running [delayMs] late is. */
    fun lag(delayMs: Float): Float {
        val wanted = clock.longValue - (delayMs * 1_000_000f).toLong()
        var newerTime = 0L
        var newer = total
        for (back in 1..count) {
            val i = (head - back + TRAIL_SIZE) % TRAIL_SIZE
            if (times[i] <= wanted) {
                if (back == 1) return total - positions[i]
                val f = (wanted - times[i]).toFloat() / (newerTime - times[i]).coerceAtLeast(1L)
                return total - (positions[i] + (newer - positions[i]) * f)
            }
            newerTime = times[i]
            newer = positions[i]
        }
        return total - newer
    }
}

private const val TRAIL_SIZE = 64
/** The trail stops being recorded once the list has been still this long. */
private const val TRAIL_IDLE_NS = 200_000_000L

/**
 * Apple-Music-style lyrics. Synced lyrics highlight the active line; word-synced lyrics additionally
 * fill the active line progressively, word by word, with a feathered edge. A translation and a
 * romanization can be shown under each line.
 */
@Composable
fun LyricsPane(
    lyrics: Lyrics,
    positionMs: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    showTranslation: Boolean = true,
    showRomanization: Boolean = true,
    blurInactive: Boolean = true,
    blurStrength: Float = 1f,
    align: TextAlign = TextAlign.Start,
    textScale: Float = 1f,
    /** Opacity of every line but the sung one; the lyrics page lowers it while it opens out of the preview. */
    inactiveAlpha: () -> Float = { 1f },
    /** Opacity of the romanization and translation under each line; they fade in once the page has opened out of the preview. */
    extrasAlpha: () -> Float = { 1f },
    /** Opacity of the sung line; the lyrics page crossfades it with the preview line, since the two may wrap differently. */
    sungAlpha: () -> Float = { 1f },
    /** When set (0..1), each line zooms out into place one after another; it replaces the three alphas above. */
    enter: (() -> Float)? = null,
) {
    LyricsFontStyle {
        when {
            lyrics.instrumental -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(tr("Instrumental"), color = color.copy(alpha = 0.7f), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            !lyrics.synced -> PlainLyrics(lyrics, color, align, textScale, enter, modifier)
            else -> SyncedLyrics(lyrics, positionMs, isPlaying, onSeek, color, showTranslation, showRomanization, blurInactive, blurStrength, align, textScale, inactiveAlpha, extrasAlpha, sungAlpha, enter, modifier)
        }
    }
}

@Composable
private fun PlainLyrics(lyrics: Lyrics, color: Color, align: TextAlign, textScale: Float, enter: (() -> Float)?, modifier: Modifier) {
    val exiting = LocalLyricsExiting.current
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 140.dp, bottom = 220.dp)) {
        itemsIndexed(lyrics.lines) { i, line ->
            var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
            Text(
                text = line.text.ifEmpty { " " },
                color = color,
                fontSize = 20.sp * textScale,
                lineHeight = 28.sp * textScale,
                textAlign = align,
                fontWeight = FontWeight.SemiBold,
                onTextLayout = { layout = it },
                modifier = Modifier.fillMaxWidth().graphicsLayer {
                    if (enter == null) return@graphicsLayer
                    val t = lineEnter(enter(), i)
                    alpha = t.coerceAtMost(1f) * if (exiting()) enter() else 1f
                    enterBlur(t)
                    scaleX = 1f + ENTER_ZOOM * (1f - t)
                    scaleY = scaleX
                    transformOrigin = TransformOrigin(originOf(align), 0.5f)
                    translationX = depthShift(layout, 0f, size.width, originOf(align), 1f, scaleX)
                }.padding(vertical = 4.dp),
            )
        }
    }
}

/** True when the lines are not dropping in (closing, back gesture): they then also fade out together. */
val LocalLyricsExiting = compositionLocalOf<() -> Boolean> { { false } }

/** How much bigger a line starts before it zooms out into place. */
private const val ENTER_ZOOM = 1f
private val ENTER_BLUR = 8.dp

/** Time between one row starting to fall and the next, and how long each fall takes, as parts of the whole opening. */
private const val ENTER_FALL = 0.65f
private const val ENTER_LAST = 7
private const val ENTER_STEP = (1f - ENTER_FALL) / ENTER_LAST
/**
 * A damped spring as a curve: it starts from rest, goes about 8% past the end and eases back.
 * Divided by its own end value so that it lands exactly on 1.
 */
private val ENTER_EASING = Easing { t -> spring(t) / spring(1f) }

private fun spring(t: Float): Float {
    val damping = 0.62f
    val frequency = 7.5f
    val damped = frequency * sqrt(1f - damping * damping)
    return 1f - exp(-damping * frequency * t) * (cos(damped * t) + damping * frequency / damped * sin(damped * t))
}

/**
 * 0..1 for one line: the rows fall one after another by [order] and the last one lands when [time],
 * the linear 0..1 clock of the drop, is 1.
 */
private fun lineEnter(time: Float, order: Int): Float {
    val t = ((time - order.coerceIn(0, ENTER_LAST) * ENTER_STEP) / ENTER_FALL).coerceIn(0f, 1f)
    return ENTER_EASING.transform(t)
}

/** Blurred while it is still on its way in (or out), sharp once it has landed. Android 12 and up. */
private fun GraphicsLayerScope.enterBlur(t: Float) {
    val radius = ENTER_BLUR.toPx() * (1f - t)
    renderEffect = if (radius > 0.5f && !LowRam.on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        BlurEffect(radius, radius, TileMode.Decal)
    } else {
        null
    }
}

private fun originOf(align: TextAlign): Float = when (align) {
    TextAlign.Center -> 0.5f
    TextAlign.End, TextAlign.Right -> 1f
    else -> 0f
}

/**
 * Sideways correction so a zooming line stays centred on its own text: it then reads as falling in
 * from the front, not sliding in from a side. [pad] is the text's inset inside the layer.
 */
private fun depthShift(layout: TextLayoutResult?, pad: Float, width: Float, originX: Float, restScale: Float, zoom: Float): Float {
    if (layout == null) return 0f
    var left = Float.MAX_VALUE
    var right = 0f
    for (n in 0 until layout.lineCount) {
        left = minOf(left, layout.getLineLeft(n))
        right = maxOf(right, layout.getLineRight(n))
    }
    val center = pad + (left + right) / 2f
    return (originX * width - center) * restScale * (zoom - 1f)
}

/** True while something covers the lyrics (e.g. the options sheet): the frame loop then runs at ~20 fps. */
val LocalLyricsThrottle = compositionLocalOf { false }

@Composable
private fun SyncedLyrics(
    lyrics: Lyrics,
    positionMs: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    color: Color,
    showTranslation: Boolean,
    showRomanization: Boolean,
    blurInactive: Boolean,
    blurStrength: Float,
    align: TextAlign,
    textScale: Float,
    inactiveAlpha: () -> Float,
    extrasAlpha: () -> Float,
    sungAlpha: () -> Float,
    enter: (() -> Float)?,
    modifier: Modifier,
) {
    val listState = rememberLazyListState()
    // The main voice anchors the base `align`; any other voice gets the opposite side (duets). That is "v1"
    // when the lyrics have it (as Apple Music does), so a short intro or ad-lib by another voice does not
    // flip the whole song; otherwise the first voice heard.
    val primaryAgent = remember(lyrics) {
        lyrics.lines.firstOrNull { it.agent == "v1" }?.agent ?: lyrics.lines.firstOrNull { it.agent != null }?.agent
    }
    val frame = remember(lyrics) { mutableLongStateOf(positionMs()) }
    var active by remember(lyrics) { mutableStateOf(lyrics.activeAt(positionMs())) }
    var followAfter by remember(lyrics) { mutableLongStateOf(0L) }
    var positioned by remember(lyrics) { mutableStateOf(false) }
    // One frame clock for the whole handover instead of an animation per row.
    var run by remember(lyrics) { mutableStateOf(ScrollRun(0, 0f)) }
    val trail = remember(lyrics) { ScrollTrail() }
    LaunchedEffect(run.id) {
        if (run.id == 0) return@LaunchedEffect
        var movedAt = withFrameNanos { trail.record(it); it }
        var idle = false
        while (!idle) {
            withFrameNanos {
                if (trail.total != trail.latest) movedAt = it
                trail.record(it)
                idle = it - movedAt > TRAIL_IDLE_NS
            }
        }
    }
    // Speed of the glide in progress (px/s), so the next one carries on from it instead of from rest.
    val velocity = remember(lyrics) { floatArrayOf(0f) }
    val latestPosition by rememberUpdatedState(positionMs)
    val latestPlaying by rememberUpdatedState(isPlaying)
    val latestThrottle by rememberUpdatedState(LocalLyricsThrottle.current)

    // Frame clock: `frame` is only read in draw phases, so this does not recompose lines.
    LaunchedEffect(lyrics) {
        while (true) {
            // Per-frame redraws (with blur) behind an open sheet make its scrolling janky.
            if (!latestPlaying) delay(120) else if (latestThrottle) delay(50) else withFrameNanos { }
            val p = latestPosition()
            frame.longValue = p
            val now = lyrics.activeAt(p)
            if (now != active) active = now
        }
    }

    // A manual drag pauses auto-follow for a moment.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            if (it is DragInteraction) {
                velocity[0] = 0f
                followAfter = SystemClock.uptimeMillis() + 2500L
            }
        }
    }

    // Glide the active line to the anchor with one long ease-out, instead of jumping item to item.
    LaunchedEffect(active, followAfter) {
        val wait = followAfter - SystemClock.uptimeMillis()
        if (wait > 0) delay(wait)
        // The oldest line still being sung anchors the view, so overlapping lines stay visible below it.
        val target = active.firstOrNull() ?: 0
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
        if (info != null && positioned) {
            val delta = info.offset.toFloat()
            if (abs(delta) > 1f) {
                // Dots that just ended collapse during this glide and already cover that part of the way.
                val collapsing = listState.layoutInfo.visibleItemsInfo
                    .filter { it.index < target && it.index !in active && lyrics.lines[it.index].isInterlude }
                    .sumOf { it.size }
                val interrupted = velocity[0] != 0f
                run = ScrollRun(run.id + 1, delta)
                listState.scroll {
                    var last = 0f
                    animate(
                        initialValue = 0f,
                        targetValue = delta - collapsing,
                        initialVelocity = velocity[0],
                        animationSpec = if (interrupted) {
                            motionSpring(dampingRatio = 1f, stiffness = RETARGET_STIFFNESS)
                        } else {
                            tween(durationMillis = SCROLL_MS, easing = LyricEasing)
                        },
                    ) { value, speed ->
                        trail.total += scrollBy(value - last)
                        last = value
                        velocity[0] = speed
                    }
                }
            }
            velocity[0] = 0f
        } else {
            velocity[0] = 0f
            listState.scrollToItem(target)
            positioned = true
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val h = maxHeight
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = h * 0.3f, bottom = h * 0.6f),
        ) {
            itemsIndexed(lyrics.lines) { i, line ->
                val role = when {
                    i in active -> LineRole.Active
                    i < (active.lastOrNull() ?: -1) -> LineRole.Past
                    else -> LineRole.Future
                }
                val next = lyrics.lines.getOrNull(i + 1)?.time ?: (line.time + 4000L)
                // Rows behind the scroll target fan out; the ones it moves away from arrive together.
                val focus = active.firstOrNull() ?: 0
                val behind = if (run.delta >= 0f) i - focus else focus - i
                LyricLineItem(
                    index = i,
                    trail = trail,
                    staggerRows = behind.coerceIn(0, STAGGER_STEPS),
                    line = line,
                    nextTime = next,
                    role = role,
                    distance = minOf(active.minOfOrNull { abs(i - it) } ?: 4, 4),
                    frame = frame,
                    color = color,
                    showTranslation = showTranslation,
                    showRomanization = showRomanization,
                    blurInactive = blurInactive,
                    blurStrength = blurStrength,
                    align = align,
                    primaryAgent = primaryAgent,
                    textScale = textScale,
                    inactiveAlpha = inactiveAlpha,
                    extrasAlpha = extrasAlpha,
                    sungAlpha = sungAlpha,
                    enter = enter,
                    // The sung line first, then outwards one row at a time: below, above, below, above.
                    enterOrder = if (i > focus) (i - focus) * 2 - 1 else (focus - i) * 2,
                    onClick = { if (line.time >= 0 && !line.isInterlude) onSeek(line.time) },
                )
            }
        }
    }
}

@Composable
private fun LyricLineItem(
    index: Int,
    trail: ScrollTrail,
    staggerRows: Int,
    line: LyricLine,
    nextTime: Long,
    role: LineRole,
    distance: Int,
    frame: MutableLongState,
    color: Color,
    showTranslation: Boolean,
    showRomanization: Boolean,
    blurInactive: Boolean,
    blurStrength: Float,
    align: TextAlign,
    primaryAgent: String?,
    textScale: Float,
    inactiveAlpha: () -> Float,
    extrasAlpha: () -> Float,
    sungAlpha: () -> Float,
    enter: (() -> Float)?,
    enterOrder: Int,
    onClick: () -> Unit,
) {
    val active = role == LineRole.Active
    // Eased, so a row does not jump when the line being followed moves and its place in the queue changes.
    val staggerDelay = animateFloatAsState(
        targetValue = staggerRows * STAGGER_FRACTION * SCROLL_MS,
        animationSpec = tween(LYRIC_SETTLE_MS, easing = LyricEasing),
        label = "lineDelay",
    )
    val exiting = LocalLyricsExiting.current
    // A duet's secondary voice is pushed to the opposite side; everything else keeps the base align.
    val effectiveAlign = if (primaryAgent != null && line.agent != null && line.agent != primaryAgent) {
        align.opposite()
    } else {
        align
    }
    if (line.isInterlude) {
        // The row only takes space while the gap is playing; before and after it is gone.
        Box(Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = active,
                enter = expandVertically(tween(SCROLL_MS, easing = LyricEasing), expandFrom = Alignment.Top) + fadeIn(tween(LYRIC_SETTLE_MS)),
                exit = shrinkVertically(tween(SCROLL_MS, easing = LyricEasing), shrinkTowards = Alignment.Top) + fadeOut(tween(LYRIC_SETTLE_MS / 2)),
            ) {
                Box(
                    Modifier.graphicsLayer {
                        if (enter == null) return@graphicsLayer
                        val t = lineEnter(enter(), enterOrder)
                        this.alpha = t.coerceAtMost(1f) * if (exiting()) enter() else 1f
                        enterBlur(t)
                        scaleX = 1f + ENTER_ZOOM * (1f - t)
                        scaleY = scaleX
                        val x = originOf(effectiveAlign)
                        // The dots sit about 40dp in from their side.
                        val inset = 40.dp.toPx() / size.width
                        transformOrigin = TransformOrigin(x + (0.5f - x) * 2f * inset, 0.5f)
                    },
                ) { InterludeDots(line.time, nextTime, frame, color, effectiveAlign) }
            }
        }
        return
    }
    val originX = originOf(effectiveAlign)
    val alpha by animateFloatAsState(
        targetValue = when (role) {
            LineRole.Active -> 1f
            LineRole.Future -> UNSUNG_ALPHA
            LineRole.Past -> 0.5f
        },
        animationSpec = tween(LYRIC_SETTLE_MS, easing = LyricEasing),
        label = "lineAlpha",
    )
    val scale by animateFloatAsState(
        targetValue = if (active) 1.04f else 1f,
        animationSpec = tween(LYRIC_SETTLE_MS, easing = LyricEasing),
        label = "lineScale",
    )
    val blurRadius by animateDpAsState(
        targetValue = if (blurInactive && !LowRam.on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !active) 1.25.dp * distance * blurStrength else 0.dp,
        animationSpec = tween(LYRIC_SETTLE_MS, easing = LyricEasing),
        label = "lineBlur",
    )
    val overlay = active && line.words != null
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val featherPx = with(LocalDensity.current) { 14.dp.toPx() }

    Box(
        Modifier
            .fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .graphicsLayer {
                val fade = if (enter != null && exiting()) enter() else 1f
                val t = enter?.let { lineEnter(it(), enterOrder) }
                this.alpha = alpha * fade * (t?.coerceAtMost(1f) ?: if (active) sungAlpha() else inactiveAlpha())
                enterBlur(t ?: 1f)
                val zoom = 1f + ENTER_ZOOM * (1f - (t ?: 1f))
                scaleX = scale * zoom
                scaleY = scaleX
                translationX = depthShift(layout, 12.dp.toPx(), size.width, originX, scale, zoom)
                transformOrigin = TransformOrigin(originX, 0.5f)
                // The list has already taken this row part of the way; giving back what it has not
                // earned yet is what makes it trail. Rows with no delay never read the clock.
                val delayMs = staggerDelay.value
                translationY = if (delayMs <= 0f) 0f else trail.lag(delayMs)
            }
            .then(if (blurRadius > 0.dp) Modifier.blur(blurRadius, BlurredEdgeTreatment.Unbounded) else Modifier)
            // After the layer and the blur, so the layer is wider than the text and the blur is not cut at its edges.
            .padding(vertical = 10.dp, horizontal = 12.dp)
    ) {
        Column(Modifier.fillMaxWidth().animateContentSize(tween(260))) {
            Text(
                text = line.text,
                color = if (overlay) Color.Transparent else color,
                fontSize = 28.sp * textScale,
                lineHeight = 34.sp * textScale,
                fontWeight = FontWeight.Bold,
                textAlign = effectiveAlign,
                onTextLayout = { layout = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (overlay) {
                            Modifier.drawWithContent {
                                drawContent()
                                layout?.let {
                                    // The line is still fading in, so lift the unsung words by the same
                                    // amount; otherwise both dims stack and the line blinks darker.
                                    val unsung = (UNSUNG_ALPHA / alpha.coerceAtLeast(UNSUNG_ALPHA)).coerceAtMost(1f)
                                    drawWordFill(it, line.words.orEmpty(), frame.longValue, color, color.copy(alpha = unsung), featherPx)
                                }
                            }
                        } else Modifier
                    ),
            )
            val bg = line.background
            // A reading of the form "main (ad-lib)" is split: the main part sits under the line, the
            // ad-lib part under the ad-lib, and shows up with it.
            val romanSplit = if (bg != null && !line.romanization.isNullOrBlank()) AD_LIB_ROMAN.find(line.romanization) else null
            val mainRoman = romanSplit?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
            val bgRoman = if (mainRoman != null) romanSplit.groupValues[2].trim().takeIf { it.isNotEmpty() } else null
            val lineRoman = if (bgRoman != null) mainRoman else line.romanization
            if (showRomanization && !lineRoman.isNullOrBlank()) {
                Text(
                    text = lineRoman,
                    color = color.copy(alpha = color.alpha * 0.85f),
                    fontSize = 21.sp * textScale,
                    lineHeight = 26.sp * textScale,
                    fontWeight = FontWeight.Normal,
                    textAlign = effectiveAlign,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).graphicsLayer { this.alpha = extrasAlpha() },
                )
            }
            // Same split for a translation written as "main (ad-lib)".
            val trSplit = if (bg != null && !line.translation.isNullOrBlank()) AD_LIB_ROMAN.find(line.translation) else null
            val mainTr = trSplit?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
            val bgTr = if (mainTr != null) trSplit.groupValues[2].trim().takeIf { it.isNotEmpty() } else null
            val lineTr = if (bgTr != null) mainTr else line.translation
            if (showTranslation && !lineTr.isNullOrBlank()) {
                Text(
                    text = lineTr,
                    color = color.copy(alpha = color.alpha * 0.55f),
                    fontSize = 21.sp * textScale,
                    lineHeight = 26.sp * textScale,
                    fontWeight = FontWeight.Normal,
                    textAlign = effectiveAlign,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp).graphicsLayer { this.alpha = extrasAlpha() },
                )
            }
            // An ad-lib can keep singing after the main line is done, so it stays on screen
            // until its own last word ends (like Apple Music), not just while the line is active.
            val bgEnd = bg?.words?.lastOrNull()?.end
            // ...but it only shows up once its own first word has started.
            val bgStart = bg?.words?.firstOrNull()?.start ?: bg?.time ?: 0L
            val adlibVisible = bg != null && when {
                role == LineRole.Future -> false
                frame.longValue < bgStart -> false
                bgEnd != null -> frame.longValue < bgEnd
                else -> active
            }
            if (bg != null && bg.text.isNotBlank()) {
                val bgOverlay = bg.words != null
                var bgLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                AnimatedVisibility(
                    visible = adlibVisible,
                    enter = fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.85f, transformOrigin = TransformOrigin(originX, 0.5f)),
                    exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.85f, transformOrigin = TransformOrigin(originX, 0.5f)),
                ) {
                  Column {
                    Text(
                        text = bg.text,
                        color = if (bgOverlay) Color.Transparent else color.copy(alpha = color.alpha * 0.7f),
                        fontSize = 20.sp * textScale,
                        lineHeight = 26.sp * textScale,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = effectiveAlign,
                        onTextLayout = { bgLayout = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                            .then(
                                if (bgOverlay) {
                                    Modifier.drawWithContent {
                                        drawContent()
                                        bgLayout?.let {
                                            drawWordFill(
                                                it,
                                                bg.words.orEmpty(),
                                                frame.longValue,
                                                color.copy(alpha = color.alpha * 0.7f),
                                                color.copy(alpha = 0.3f),
                                                featherPx,
                                            )
                                        }
                                    }
                                } else Modifier
                            ),
                    )
                    if (showRomanization && bgRoman != null) {
                        Text(
                            text = bgRoman,
                            color = color.copy(alpha = color.alpha * 0.6f),
                            fontSize = 16.sp * textScale,
                            lineHeight = 22.sp * textScale,
                            textAlign = effectiveAlign,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (showTranslation && bgTr != null) {
                        Text(
                            text = bgTr,
                            color = color.copy(alpha = color.alpha * 0.5f),
                            fontSize = 16.sp * textScale,
                            lineHeight = 22.sp * textScale,
                            textAlign = effectiveAlign,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                  }
                }
            }
        }
    }
}

private val AD_LIB_ROMAN = Regex("""^(.*?)\s*\(([^()]*)\)\s*$""")

@Composable
private fun InterludeDots(startMs: Long, endMs: Long, frame: MutableLongState, color: Color, align: TextAlign) {
    Box(
        Modifier.fillMaxWidth(),
        contentAlignment = when (align) {
            TextAlign.Center -> Alignment.Center
            TextAlign.End, TextAlign.Right -> Alignment.CenterEnd
            else -> Alignment.CenterStart
        },
    ) {
        Canvas(
            Modifier
                .padding(vertical = 14.dp, horizontal = 12.dp)
                .size(72.dp, 20.dp)
        ) {
            val progress = if (endMs > startMs) ((frame.longValue - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f) else 0f
            val r = 6.dp.toPx()
            for (i in 0..2) {
                val lit = (progress * 3f - i).coerceIn(0f, 1f)
                drawCircle(
                    color = color.copy(alpha = 0.3f + 0.7f * lit),
                    radius = r * (0.8f + 0.3f * lit),
                    center = Offset(r + i * r * 3.2f, size.height / 2f),
                )
            }
        }
    }
}

/** Character cursor (fractional) for the current playback position inside the line's words. */
private fun cursorAt(words: List<LyricWord>, ms: Long): Float {
    if (words.isEmpty()) return 0f
    if (ms <= words.first().start) return words.first().from.toFloat()
    for (w in words) {
        if (ms < w.end) {
            if (ms <= w.start) return w.from.toFloat()
            val f = (ms - w.start).toFloat() / (w.end - w.start).coerceAtLeast(1L)
            return w.from + (w.to - w.from) * f
        }
    }
    return words.last().to.toFloat()
}

private fun cursorX(layout: TextLayoutResult, line: Int, cursor: Float): Float {
    val start = layout.getLineStart(line)
    val visibleEnd = layout.getLineEnd(line, visibleEnd = true)
    val low = cursor.toInt().coerceIn(start, (visibleEnd - 1).coerceAtLeast(start))
    val from = layout.getHorizontalPosition(low, true)
    val to = if (low + 1 >= visibleEnd) layout.getLineRight(line) else layout.getHorizontalPosition(low + 1, true)
    return from + (to - from) * (cursor - low).coerceIn(0f, 1f)
}

/** Draws each visual line with a horizontal gradient: filled before the cursor, dim after it. */
internal fun DrawScope.drawWordFill(
    layout: TextLayoutResult,
    words: List<LyricWord>,
    ms: Long,
    filled: Color,
    unfilled: Color,
    featherPx: Float,
) {
    val cursor = cursorAt(words, ms)
    for (line in 0 until layout.lineCount) {
        val start = layout.getLineStart(line)
        val end = layout.getLineEnd(line, visibleEnd = true)
        val edge = when {
            cursor <= start -> layout.getLineLeft(line) - featherPx
            cursor >= end -> layout.getLineRight(line) + featherPx
            else -> cursorX(layout, line, cursor)
        }
        val brush = Brush.horizontalGradient(
            colors = listOf(filled, unfilled),
            startX = edge - featherPx / 2f,
            endX = edge + featherPx / 2f,
        )
        clipRect(left = 0f, top = layout.getLineTop(line), right = size.width, bottom = layout.getLineBottom(line)) {
            drawText(layout, brush = brush, alpha = 1f)
        }
    }
}
