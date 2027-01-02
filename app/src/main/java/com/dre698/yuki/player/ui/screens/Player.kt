@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.screens

import com.dre698.yuki.player.ui.components.OutputSheet
import com.dre698.yuki.player.playback.StreamServer
import androidx.compose.material.icons.rounded.Devices
import com.dre698.yuki.player.ui.components.LocalLyricsExiting
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.animation.core.animate
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.ui.graphics.TransformOrigin
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import com.dre698.yuki.player.ui.components.cornerShape
import com.dre698.yuki.player.ui.components.navBarCorner
import com.dre698.yuki.player.ui.components.smoothCornersEnabled
import com.dre698.yuki.player.ui.components.MarqueeText
import com.dre698.yuki.player.ui.components.PredictiveSeekBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.util.lerp
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.dre698.yuki.player.data.PlaylistStore
import androidx.compose.runtime.produceState
import androidx.compose.material.icons.rounded.Lyrics as LyricsIcon
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.layout.RowScope
import android.media.MediaFormat
import com.dre698.yuki.player.playback.LiveAudio
import com.dre698.yuki.player.stream.QualityResolver
import android.media.MediaExtractor
import android.content.Context
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.toMutableStateList
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.data.formatTime
import com.dre698.yuki.player.lyrics.Lyrics
import com.dre698.yuki.player.lyrics.LyricsUi
import com.dre698.yuki.player.yuki
import com.dre698.yuki.player.ui.components.ArtistAvatar
import com.dre698.yuki.player.ui.components.LyricsOptionsSheet
import com.dre698.yuki.player.ui.components.PlaybackSheet
import com.dre698.yuki.player.ui.components.PredictiveBottomSheet
import com.dre698.yuki.player.ui.theme.AlbumTheme
import com.materialkolor.dynamiccolor.ColorSpec
import com.dre698.yuki.player.ui.components.LocalLyricsThrottle
import com.dre698.yuki.player.ui.components.LyricsPane
import com.dre698.yuki.player.ui.components.LyricsPreview
import com.dre698.yuki.player.ui.components.MorphIconButton
import com.dre698.yuki.player.ui.components.WavySeekBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import com.dre698.yuki.player.playback.QueueEntry
import kotlin.math.abs
import com.dre698.yuki.player.i18n.tr

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MiniPlayer(
    song: Song,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onArtBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    spots: MorphSpots = remember { MorphSpots() },
    /** True while the full player is open or opening: this card is hidden behind it, so its wave and marquees are held at rest and are back at rest, like the full player's, the moment the card shows again. */
    morphing: Boolean = false,
) {
    val controller = LocalContext.current.yuki.controller
    val playing by controller.isPlaying.collectAsStateWithLifecycle()
    val position by controller.positionMs.collectAsStateWithLifecycle()
    val duration by controller.durationMs.collectAsStateWithLifecycle()
    val smooth = smoothCornersEnabled()
    val topCorner = navBarCorner(compact)
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val dragX = remember { Animatable(0f) }
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    val swipe = rememberDraggableState { d -> scope.launch { dragX.snapTo(dragX.value + d) } }
    // What the full player's shared pieces have to look like when they land on the mini player.
    val titleSp = (if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge).fontSize.value
    val artistSp = MaterialTheme.typography.bodySmall.fontSize.value
    val density = LocalDensity.current
    val barStroke = remember(density) { androidx.compose.ui.graphics.drawscope.Stroke(width = with(density) { 6.dp.toPx() }, cap = androidx.compose.ui.graphics.StrokeCap.Round) }
    // The wave follows play and pause only; opening or closing the full player does not flatten it.
    val miniAmplitude = animateFloatAsState(if (playing) 1f else 0f, tween(300), label = "miniAmplitude")
    // Worked out here, not inside the effect: reading `playing` in this body is what makes the corner follow play and pause.
    val playCornerPx = with(density) { (if (playing) (if (compact) 12.dp else 14.dp) else (if (compact) 40.dp else 48.dp) / 2).toPx() }
    androidx.compose.runtime.SideEffect {
        spots.miniSp[MorphPart.Title] = titleSp
        spots.miniSp[MorphPart.Artist] = artistSp
        spots.miniCorner[MorphPart.Play] = playCornerPx
    }

    Surface(
        onClick = onExpand,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = dragX.value * 0.6f
                alpha = 1f - (abs(dragX.value) / 900f).coerceAtMost(0.5f)
            }
            .draggable(
                state = swipe,
                orientation = Orientation.Horizontal,
                onDragStopped = { v ->
                    val dx = dragX.value
                    if (dx < -threshold || v < -1800f) controller.next()
                    else if (dx > threshold || v > 1800f) controller.skipPrevious()
                    scope.launch { dragX.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)) }
                },
            ),
        // Square bottom corners: the nav bar docks flush underneath.
        shape = cornerShape(smooth, topStart = topCorner, topEnd = topCorner, bottomEnd = 0.dp, bottomStart = 0.dp),
        color = scheme.primaryContainer,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
    ) {
        Column {
            val unit = if (compact) 40.dp else 48.dp
            Row(Modifier.padding(if (compact) 8.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
                SongArt(song, Modifier.size(unit).onGloballyPositioned { onArtBounds(it.boundsInRoot()) }, RoundedCornerShape(if (playing) unit / 2 else if (compact) 14.dp else 16.dp))
                Spacer(Modifier.width(if (compact) 10.dp else 12.dp))
                Column(Modifier.weight(1f)) {
                    MarqueeText(song.title, modifier = Modifier.morphSpot(spots.mini, MorphPart.Title), fontWeight = FontWeight.Bold, style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge, color = scheme.onPrimaryContainer, animate = !morphing)
                    MarqueeText(song.artists.joinToString(", "), modifier = Modifier.morphSpot(spots.mini, MorphPart.Artist), fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall, color = scheme.onPrimaryContainer.copy(alpha = 0.7f), animate = !morphing)
                }
                MorphIconButton(
                    onClick = controller::togglePlay,
                    container = scheme.primary,
                    content = scheme.onPrimary,
                    modifier = Modifier.morphSpot(spots.mini, MorphPart.Play),
                    width = unit,
                    height = unit,
                    restCorner = if (playing) (if (compact) 12.dp else 14.dp) else unit / 2,
                ) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null) }
                Spacer(Modifier.width(if (compact) 2.dp else 6.dp))
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = controller::next, modifier = Modifier.morphSpot(spots.mini, MorphPart.Next)) { Icon(Icons.Rounded.SkipNext, tr("Next"), tint = scheme.onPrimaryContainer) }
            }
            LinearWavyProgressIndicator(
                progress = { if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                // The wave follows play and pause like the full player's bar. The default amplitude depends on the progress instead (it is flat near the start and the end), which looked like the wave was inverted.
                amplitude = { miniAmplitude.value },
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = if (compact) 6.dp else 8.dp).morphSpot(spots.mini, MorphPart.Seek),
                color = scheme.primary,
                // Drawn exactly like the full player's bar (stroke, gaps, wave, track colour) so the one that takes over while the player opens is the same picture, not a second, different bar.
                trackColor = scheme.primary.copy(alpha = 0.25f),
                stroke = barStroke,
                trackStroke = barStroke,
                gapSize = 10.dp,
                stopSize = 4.dp,
                wavelength = 32.dp,
                waveSpeed = 16.dp,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayer(
    onCollapse: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (Song) -> Unit = {},
    queue: QueueSheetState,
    onSongInfo: (Song) -> Unit = {},
    onLyricsOpenChange: (Boolean) -> Unit = {},
    /** How far the player is open, 0..1; drives the morph from the mini player. */
    expansion: () -> Float = { 1f },
    /** True while the cover is flying in from the mini player, so the real one waits. */
    hideArt: () -> Boolean = { false },
    onArtBox: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    spots: MorphSpots = remember { MorphSpots() },
    /** Tells the root where the lyrics page's cover is, and how far the page is open, so the flying cover can follow. */
    lyricsMorph: LyricsMorph = remember { LyricsMorph() },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.yuki
    val controller = app.controller
    val settings = app.settings
    val song by controller.currentSong.collectAsStateWithLifecycle()
    val playing by controller.isPlaying.collectAsStateWithLifecycle()
    val shuffle by controller.shuffle.collectAsStateWithLifecycle()
    val repeat by controller.repeat.collectAsStateWithLifecycle()
    val lyricsUi by app.lyrics.state.collectAsStateWithLifecycle()
    val immersiveEnabled by settings.immersiveLyrics.flow.collectAsStateWithLifecycle()
    val timeoutSec by settings.immersiveTimeout.flow.collectAsStateWithLifecycle()
    val keepOn by settings.keepScreenOnLyrics.flow.collectAsStateWithLifecycle()
    val tapCloses by settings.tapBackgroundCloses.flow.collectAsStateWithLifecycle()
    val showPreview by settings.lyricsPreview.flow.collectAsStateWithLifecycle()
    val lyricsSizePref by settings.lyricsSize.flow.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    // Derived, so these only recompose when they flip, not on every frame of the morph.
    val settled by remember { derivedStateOf { expansion() >= 0.999f } }

    var showLyrics by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(showLyrics) { onLyricsOpenChange(showLyrics) }
    DisposableEffect(Unit) { onDispose { onLyricsOpenChange(false) } }
    var showArtists by remember { mutableStateOf(false) }
    var showPlayback by remember { mutableStateOf(false) }
    var showOutput by remember { mutableStateOf(false) }
    val remote by StreamServer.remote.collectAsStateWithLifecycle()
    val speedNow by controller.speed.collectAsStateWithLifecycle()
    val sleepAt by controller.sleepEndsAt.collectAsStateWithLifecycle()
    val sleepSong by controller.sleepAfterSong.collectAsStateWithLifecycle()
    var showLyricsMenu by remember { mutableStateOf(false) }
    var immersive by remember { mutableStateOf(false) }
    var immersiveOff by rememberSaveable { mutableStateOf(false) }
    var touchTick by remember { mutableIntStateOf(0) }
    var lastTouch by remember { mutableLongStateOf(0L) }
    val lyricsSynced = (lyricsUi as? LyricsUi.Ready)?.lyrics?.synced == true
    var staticLyrics by rememberSaveable { mutableStateOf(false) }
    val previewSungLine = (lyricsUi as? LyricsUi.Ready)?.lyrics?.let { it.synced && !it.instrumental && !staticLyrics } == true
    val lyricsPage = remember { SeekableTransitionState(showLyrics) }
    var draggingBack by remember { mutableStateOf(false) }
    LaunchedEffect(showLyrics) {
        // A tween instead of a spring: a spring is at its fastest right at the start, which made the pieces snap off; this one eases in, glides, and lands exactly on 1.
        lyricsPage.animateTo(showLyrics, tween(MORPH_MS, easing = MORPH_EASING))
        draggingBack = false
    }
    // How far the lyrics page is open, 0..1: it follows the opening and closing spring and the back gesture alike.
    val lyricsP: () -> Float = remember(lyricsPage) {
        {
            val cur = lyricsPage.currentState
            val tgt = lyricsPage.targetState
            when {
                cur == tgt -> if (cur) 1f else 0f
                tgt -> lyricsPage.fraction
                else -> 1f - lyricsPage.fraction
            }
        }
    }
    // The lyric lines have their own, longer clock for the drop; the rest of the page stays on MORPH_MS.
    val linesClock = remember { Animatable(if (showLyrics) 1f else 0f) }
    LaunchedEffect(showLyrics) {
        // Already fully open (restored screen): nothing to drop.
        if (showLyrics && lyricsP() < 1f) {
            linesClock.snapTo(0f)
            linesClock.animateTo(1f, tween(LYRICS_LINES_MS, easing = LinearEasing))
        }
    }
    // While closing and on the back gesture the lines follow the page instead, so they are gone when it is.
    val linesTime: () -> Float = remember(lyricsPage) {
        { if (linesClock.isRunning && !draggingBack) linesClock.value else morphTime(lyricsP()) }
    }
    // Anything but the opening drop: the lines also fade out together.
    val linesExiting: () -> Boolean = remember { { !linesClock.isRunning || draggingBack } }
    SideEffect { lyricsMorph.source = lyricsP }
    DisposableEffect(lyricsMorph) { onDispose { lyricsMorph.source = { 0f } } }
    // The same pieces on both pages: where each sits on the player page (mini) and on the lyrics page (full).
    val ls = remember { MorphSpots() }
    val density = LocalDensity.current
    val playRestCornerPx = with(density) { (if (playing) 28.dp else 44.dp).toPx() }
    SideEffect {
        ls.miniSp[MorphPart.Title] = 28f
        ls.miniSp[MorphPart.Artist] = 16f
        ls.miniCorner[MorphPart.Play] = playRestCornerPx
    }
    PredictiveSeekBack(
        state = lyricsPage,
        enabled = showLyrics,
        from = true,
        to = false,
        onDragging = { draggingBack = it },
        onBack = { showLyrics = false },
    )

    LaunchedEffect(showLyrics, immersiveEnabled, immersiveOff, lyricsSynced, staticLyrics, touchTick, timeoutSec) {
        if (showLyrics && immersiveEnabled && !immersiveOff && lyricsSynced && !staticLyrics) {
            delay(timeoutSec * 1000L)
            immersive = true
        } else {
            immersive = false
        }
    }

    val view = LocalView.current
    DisposableEffect(showLyrics, keepOn) {
        view.keepScreenOn = showLyrics && keepOn
        onDispose { view.keepScreenOn = false }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val s = song
        if (uri != null && s != null) app.lyrics.import(s, uri)
    }

    val playingState by rememberUpdatedState(playing)
    val artCorner by animateDpAsState(
        targetValue = if (playing) 28.dp else 20.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow),
        label = "artCorner",
    )
    val artScale by animateFloatAsState(
        targetValue = if (playing) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow),
        label = "artScale",
    )
    val lyricsScale by animateFloatAsState(if (immersive) 1.2f else 1f, spring(stiffness = Spring.StiffnessLow), label = "lyricsScale")

    Box(
        modifier
            .fillMaxSize()
            // Same colour as the mini player, so nothing changes colour while it opens.
            .drawBehind {
                drawRect(scheme.primaryContainer)
            }
            // Swallow touches so the library underneath cannot be tapped through the player; with
            // "Tap background to close player" an empty spot (not the lyrics page) also closes it.
            .pointerInput(Unit) { detectTapGestures { if (tapCloses && !showLyrics) onCollapse() } }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.changes.any { it.pressed }) {
                            val now = SystemClock.uptimeMillis()
                            if (now - lastTouch > 300) {
                                lastTouch = now
                                touchTick++
                            }
                            if (immersive) immersive = false
                        }
                    }
                }
            }
    ) {
        // No fade over the whole player: the shared pieces fly in solid, the others enter one by one (morphEnter).
        Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalContentColor provides scheme.onPrimaryContainer, LocalLyricsThrottle provides showLyricsMenu) {
        rememberTransition(lyricsPage, label = "lyricsSlide").AnimatedContent(
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                // Nothing slides: the shared pieces fly between the pages and the others fade (see lyricsP). These only keep the page that is leaving alive until the spring is done.
                val keep = spring<Float>(stiffness = Spring.StiffnessMediumLow)
                if (targetState) {
                    (scaleIn(initialScale = 1f, animationSpec = keep) togetherWith ExitTransition.KeepUntilTransitionsFinished)
                        .apply { targetContentZIndex = 1f }
                } else {
                    (EnterTransition.None togetherWith scaleOut(targetScale = 1f, animationSpec = keep))
                        .apply { targetContentZIndex = -1f }
                }
            },
        ) { lyricsOpen ->
        if (lyricsOpen) {
            // Lyrics fill the screen and fade out as they pass behind the title pill and the controls.
            var topPx by remember { mutableIntStateOf(0) }
            var bottomPx by remember { mutableIntStateOf(0) }
            val s = song
            // Sideways swipes skip songs; vertical drags still scroll the lyrics.
            val skipX = remember { Animatable(0f) }
            val skipThreshold = with(LocalDensity.current) { 80.dp.toPx() }
            val skipDrag = rememberDraggableState { d -> scope.launch { skipX.snapTo(skipX.value + d) } }
            Box(
                Modifier.fillMaxSize().draggable(
                    state = skipDrag,
                    orientation = Orientation.Horizontal,
                    onDragStopped = { v ->
                        val dx = skipX.value
                        if (dx < -skipThreshold || v < -1800f) controller.next()
                        else if (dx > skipThreshold || v > 1800f) controller.skipPrevious()
                        scope.launch { skipX.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)) }
                    },
                ),
            ) {
                if (s != null) {
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer {
                                translationX = skipX.value * 0.6f
                                alpha = 1f - (abs(skipX.value) / 900f).coerceAtMost(0.5f)
                            }
                            .edgeFade({ topPx }, { bottomPx })
                            .padding(horizontal = 24.dp),
                    ) {
                        CompositionLocalProvider(LocalLyricsExiting provides linesExiting) {
                            LyricsBlock(s, playing, staticLyrics, lyricsScale, topPx, bottomPx, ls, lyricsP, linesTime, onChooseFile = { picker.launch(arrayOf("*/*")) })
                        }
                    }
                }
                Column(
                    // The bars take the touches, so a tap cannot seek to a line hidden behind them.
                    Modifier.align(Alignment.TopStart).fillMaxWidth().onSizeChanged { topPx = it.height }
                        .pointerInput(Unit) { detectTapGestures { } }
                        .statusBarsPadding().padding(horizontal = 24.dp),
                ) {
                    AnimatedVisibility(
                        visible = !immersive,
                        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
                    ) {
                        Column {
                            if (s != null) NowPlayingPill(s, onClick = { showLyrics = false }, ls = ls, lm = lyricsMorph, progress = lyricsP, expansion = expansion)
                            Text(
                                (lyricsUi as? LyricsUi.Ready)?.lyrics?.provider.orEmpty(),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).morphEnter(lyricsP, 0.5f, 1f),
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onPrimaryContainer.copy(alpha = 0.7f),
                            )
                        }
                    }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { bottomPx = it.height }
                        .pointerInput(Unit) { detectTapGestures { } }
                        .navigationBarsPadding().padding(horizontal = 24.dp),
                ) {
                    AnimatedVisibility(
                        visible = !immersive,
                        enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
                        exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
                    ) {
                        LyricsControls(
                            playing = playingState,
                            synced = lyricsSynced,
                            static = staticLyrics,
                            onStatic = { staticLyrics = it },
                            onBack = { showLyrics = false },
                            onMore = { showLyricsMenu = true },
                            ls = ls,
                            progress = lyricsP,
                        )
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).morphSlide(expansion, 0.78f, 1f, dy = (-100).dp), verticalAlignment = Alignment.CenterVertically) {
                    MorphIconButton(onClick = onCollapse, container = scheme.onPrimary, content = scheme.primary, width = 48.dp, height = 48.dp, modifier = Modifier.morphSpot(ls.mini, MorphPart.Collapse).lyricsLeave(lyricsP, 0.25f)) {
                        Icon(Icons.Rounded.KeyboardArrowDown, tr("Collapse"))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp).lyricsLeave(lyricsP, 0.35f, dy = (-48).dp)) {
                        Text(tr("Now Playing"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(
                            song?.album.orEmpty(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onPrimaryContainer.copy(alpha = 0.7f),
                        )
                    }
                    val tuned = speedNow != 1f || sleepAt != null || sleepSong
                    MorphIconButton(
                        onClick = { showOutput = true },
                        modifier = Modifier.lyricsLeave(lyricsP, 0.35f, dy = (-48).dp),
                        container = if (remote.output != null) scheme.secondary else scheme.onPrimary,
                        content = if (remote.output != null) scheme.onSecondary else scheme.primary,
                        width = 48.dp,
                        height = 48.dp,
                        restCornerStart = 24.dp,
                        restCornerEnd = 3.dp,
                    ) {
                        Icon(Icons.Rounded.Devices, tr("Output device"))
                    }
                    Spacer(Modifier.width(2.dp))
                    MorphIconButton(
                        onClick = { showPlayback = true },
                        modifier = Modifier.lyricsLeave(lyricsP, 0.35f, dy = (-48).dp),
                        container = if (tuned) scheme.secondary else scheme.onPrimary,
                        content = if (tuned) scheme.onSecondary else scheme.primary,
                        width = 48.dp,
                        height = 48.dp,
                        // The three buttons read as one group: same size and gap, round outer ends.
                        restCornerStart = 3.dp,
                        restCornerEnd = 3.dp,
                    ) {
                        Icon(Icons.Rounded.Tune, tr("Playback"))
                    }
                    Spacer(Modifier.width(2.dp))
                    MorphIconButton(onClick = { queue.animateTo(1f) }, container = scheme.onPrimary, content = scheme.primary, width = 48.dp, height = 48.dp, restCornerStart = 3.dp, restCornerEnd = 24.dp, modifier = Modifier.lyricsLeave(lyricsP, 0.35f, dy = (-48).dp)) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, tr("Queue"))
                    }
                }

                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp).onGloballyPositioned { onArtBox(it.boundsInRoot()) },
                    contentAlignment = Alignment.Center,
                ) {
                    val s = song
                    if (s != null) {
                        Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (hideArt() || lyricsP() > 0.001f) 0f else 1f }) {
                            val broken by com.dre698.yuki.player.yt.StreamResolver.videoBroken.collectAsStateWithLifecycle()
                            if (s.isVideo && s.videoId !in broken) VideoCover(artCorner) else ArtCarousel(s, artCorner, artScale, onOpenAlbum = onOpenAlbum)
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SongSwitcher(song, Modifier.weight(1f).padding(end = 12.dp)) { shown ->
                        val names = shown?.artists.orEmpty()
                        Column(Modifier.fillMaxWidth()) {
                            MarqueeText(
                                shown?.title.orEmpty(),
                                modifier = Modifier
                                    .morphSpot(spots.full, MorphPart.Title)
                                    .morphSpot(ls.mini, MorphPart.Title)
                                    .morphFromMini(spots, MorphPart.Title, MorphMode.Text, expansion, fullSp = 28f)
                                    .morphTint(scheme.onPrimaryContainer, expansion)
                                    .lyricsHandover(lyricsP),
                                fontSize = 28.sp,
                                lineHeight = 34.sp,
                                fontWeight = FontWeight.Bold,
                                animate = settled,
                            )
                            MarqueeText(
                                names.joinToString(", "),
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onPrimaryContainer.copy(alpha = 0.7f),
                                animate = settled,
                                modifier = Modifier
                                    .morphSpot(spots.full, MorphPart.Artist)
                                    .morphSpot(ls.mini, MorphPart.Artist)
                                    .morphFromMini(spots, MorphPart.Artist, MorphMode.Text, expansion, fullSp = MaterialTheme.typography.titleMedium.fontSize.value)
                                    .morphTint(scheme.onPrimaryContainer, expansion)
                                    .lyricsHandover(lyricsP)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        if (names.size > 1) showArtists = true
                                        else names.firstOrNull()?.let(onOpenArtist)
                                    },
                            )
                        }
                    }
                    // The preview line opens the lyrics; this button stays only as the way in when the preview is off.
                    if (!showPreview) {
                        MorphIconButton(onClick = { showLyrics = true }, container = scheme.onPrimary, content = scheme.primary, modifier = Modifier.morphSlide(expansion, 0.35f, 1f, dx = 120.dp).lyricsSlideOut(lyricsP, 0.65f, 120.dp)) {
                            Icon(Icons.Rounded.LyricsIcon, tr("Lyrics"))
                        }
                    }
                }

                val previewSong = song
                if (showPreview && previewSong != null) {
                    LyricsPreview(previewSong, onClick = { showLyrics = true }, modifier = Modifier.padding(top = 4.dp).morphSpot(spots.full, MorphPart.Preview).morphSpot(ls.mini, MorphPart.Preview).morphGap(spots, MorphPart.Preview, MorphPart.Artist, MorphPart.Seek, expansion, 0.3f, 0.9f).previewWithLyrics(ls, lyricsP, lyricsScale * lyricsSizePref / 100f, previewSungLine).lyricsLeave(lyricsP, LYRICS_CROSS))
                } else {
                    Spacer(Modifier.height(8.dp))
                }
                SeekSection(
                    song,
                    barModifier = Modifier
                        .morphSpot(spots.full, MorphPart.Seek)
                        .morphSpot(ls.mini, MorphPart.Seek)
                        .seekWithLyrics(ls, lyricsP)
                        .morphFromMini(spots, MorphPart.Seek, MorphMode.Bar, expansion, inset = 8.dp)
                        .morphTint(scheme.primary, expansion)
                        .lyricsFade(lyricsP, 0.1f, 0.3f),
                    labelsModifier = Modifier.morphSpot(spots.full, MorphPart.Labels).morphTrail(spots, MorphPart.Labels, MorphPart.Seek, expansion, 0.3f, 0.9f).lyricsLeave(lyricsP, 0.25f),
                    // The mini player's bar has no thumb: it grows out of nothing (scaled on Y only) while the player opens, once the bar has settled a little.
                    thumbScale = { smooth(((expansion() - 0.2f) / 0.6f).coerceIn(0f, 1f)) },
                    flat = false,
                )

                Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    MorphIconButton(onClick = controller::previous, container = scheme.primary, content = scheme.onPrimary, modifier = Modifier.weight(1f).morphSpot(spots.full, MorphPart.Prev).morphEmerge(spots, MorphPart.Prev, MorphPart.Play, expansion, 0.15f, 0.95f).lyricsLeave(lyricsP, 0.3f, scaleTo = 0.6f), height = 88.dp) {
                        Icon(Icons.Rounded.SkipPrevious, tr("Previous"), Modifier.size(32.dp))
                    }
                    MorphIconButton(
                        onClick = controller::togglePlay,
                        container = scheme.tertiary,
                        content = scheme.onTertiary,
                        modifier = Modifier.weight(1f).morphSpot(spots.full, MorphPart.Play).morphSpot(ls.mini, MorphPart.Play).morphFromMini(spots, MorphPart.Play, MorphMode.Move, expansion).lyricsHandover(lyricsP),
                        morph = morphButton(spots, MorphPart.Play, expansion, miniContainer = scheme.primary, miniContent = scheme.onPrimary, miniIconScale = 0.6f),
                        height = 88.dp,
                        restCorner = if (playingState) 28.dp else 44.dp,
                    ) {
                        Icon(if (playingState) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playingState) tr("Pause") else tr("Play"), Modifier.size(40.dp))
                    }
                    MorphIconButton(onClick = controller::next, container = scheme.primary, content = scheme.onPrimary, modifier = Modifier.weight(1f).morphSpot(spots.full, MorphPart.Next).morphFromMini(spots, MorphPart.Next, MorphMode.Move, expansion).lyricsLeave(lyricsP, 0.3f, scaleTo = 0.6f), height = 88.dp, morph = morphButton(spots, MorphPart.Next, expansion, miniContainer = scheme.primary.copy(alpha = 0f), miniContent = scheme.onPrimaryContainer, miniIconScale = 0.75f)) {
                        Icon(Icons.Rounded.SkipNext, tr("Next"), Modifier.size(32.dp))
                    }
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .morphEnter(expansion, 0.7f, 1f, dy = 32.dp)
                        .lyricsLeave(lyricsP, 0.35f, dy = 48.dp)
                        .clip(RoundedCornerShape(36.dp))
                        .background(scheme.onPrimary)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ToggleSegment(shuffle, controller::toggleShuffle, position = -1) { Icon(Icons.Rounded.Shuffle, tr("Shuffle")) }
                    ToggleSegment(repeat != Player.REPEAT_MODE_OFF, controller::cycleRepeat) {
                        Icon(if (repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, tr("Repeat"))
                    }
                    val s = song
                    if (s != null) {
                        val playlists by app.playlists.playlists.collectAsStateWithLifecycle()
                        val localFav = playlists.any { it.id == PlaylistStore.FAVORITES_ID && s.id in it.songIds }
                        // A YouTube Music song also follows the like on the signed-in account.
                        val vid = s.videoId
                        val loggedIn by app.yt.auth.loggedIn.collectAsStateWithLifecycle()
                        val liked by app.yt.liked.collectAsStateWithLifecycle()
                        val synced = vid != null && loggedIn
                        LaunchedEffect(synced) { if (synced) runCatching { app.yt.ensureLiked() } }
                        val favorite = if (vid != null && synced) vid in liked else localFav
                        ToggleSegment(favorite, onClick = {
                            val target = !favorite
                            val flipLocal = localFav != target
                            if (flipLocal) app.playlists.toggleFavorite(s.id, tr("Favorites"))
                            if (vid != null && synced) scope.launch {
                                runCatching { app.yt.setLiked(vid, target) }.onFailure {
                                    if (flipLocal) app.playlists.toggleFavorite(s.id, tr("Favorites"))
                                    Toast.makeText(context, tr("Couldn't update the like on YouTube Music"), Toast.LENGTH_SHORT).show()
                                }
                            }
                        }, position = 1) {
                            Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, tr("Favorite"))
                        }
                    }
                }
            }
        }
        }

        }

        AnimatedVisibility(
            visible = immersive,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp),
        ) {
            FilledIconButton(onClick = { immersive = false; touchTick++ }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.KeyboardArrowUp, tr("Show controls"))
            }
        }
        }
    }

    // Kept composed while the player is fully up so a pull from the bottom finds the sheet ready and can move it live.
    val queueComposed by remember { derivedStateOf { queue.open > 0f || queue.armed } }
    if (queueComposed) {
        AlbumTheme(song) { QueueSheet(queue, onSongInfo) }
    }
    if (showPlayback) PlaybackSheet(onDismiss = { showPlayback = false })
    if (showOutput) OutputSheet(onDismiss = { showOutput = false })
    if (showArtists) {
        ArtistPickerSheet(
            artists = song?.artists.orEmpty(),
            onDismiss = { showArtists = false },
            onPick = { showArtists = false; onOpenArtist(it) },
        )
    }
    val current = song
    if (showLyricsMenu && current != null) {
        AlbumTheme(current, ColorSpec.SpecVersion.SPEC_2025) {
            LyricsOptionsSheet(
                song = current,
                lyrics = (lyricsUi as? LyricsUi.Ready)?.lyrics,
                immersiveTempDisabled = immersiveOff,
                onImmersiveTempDisabled = { immersiveOff = it },
                onChooseFile = { picker.launch(arrayOf("*/*")) },
                onDismiss = { showLyricsMenu = false },
            )
        }
    }
}

/** Fades content out towards the top and bottom edges, over the areas covered by the overlaid bars. */
private fun Modifier.edgeFade(top: () -> Int, bottom: () -> Int): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val h = size.height
            if (h <= 0f) return@drawWithContent
            val soft = 40.dp.toPx()
            val t = top().toFloat()
            val b = bottom().toFloat()
            val topEnd = ((t + soft) / h).coerceAtMost(0.45f)
            val bottomStart = (1f - (b + soft) / h).coerceAtLeast(0.55f)
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    topEnd * 0.6f to Color.Black.copy(alpha = 0.2f),
                    topEnd to Color.Black,
                    bottomStart to Color.Black,
                    bottomStart + (1f - bottomStart) * 0.4f to Color.Black.copy(alpha = 0.2f),
                    1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }

@Composable
private fun RowScope.ToggleSegment(active: Boolean, onClick: () -> Unit, position: Int = 0, icon: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    MorphIconButton(
        onClick = onClick,
        // Inactive segments are a lighter step of the group color, which matches the prev/next icons.
        container = if (active) scheme.secondary else scheme.primary.copy(alpha = 0.16f).compositeOver(scheme.onPrimary),
        content = if (active) scheme.onSecondary else scheme.onSurface,
        modifier = Modifier.weight(1f),
        height = 56.dp,
        restCorner = if (active) 28.dp else 14.dp,
        // Outer ends of the group stay fully round so they follow the container.
        restCornerStart = if (active || position < 0) 28.dp else 14.dp,
        restCornerEnd = if (active || position > 0) 28.dp else 14.dp,
        icon = icon,
    )
}

/** Measures its content at full size and lays it out, and draws it, at [scale] of that: text keeps the glyph shapes and spacing of the larger style while taking up the smaller room. */
private fun Modifier.scaledLayout(scale: Float): Modifier = layout { measurable, constraints ->
    val maxW = if (constraints.hasBoundedWidth) (constraints.maxWidth / scale).toInt() else Constraints.Infinity
    val placeable = measurable.measure(Constraints(maxWidth = maxW))
    layout((placeable.width * scale).roundToInt(), (placeable.height * scale).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

@Composable
private fun NowPlayingPill(
    song: Song,
    onClick: () -> Unit,
    ls: MorphSpots,
    lm: LyricsMorph,
    progress: () -> Float,
    expansion: () -> Float,
) {
    val scheme = MaterialTheme.colorScheme
    val chevron = rememberVectorPainter(Icons.Rounded.KeyboardArrowDown)
    val bodyLarge = MaterialTheme.typography.bodyLarge
    val bodySmall = MaterialTheme.typography.bodySmall
    Row(
        Modifier
            .padding(top = 8.dp)
            .morphSpot(ls.full, MorphPart.Collapse)
            // Starts as the round collapse button (same colour, same place) and grows sideways and down into the pill.
            .drawBehind {
                val p = progress().coerceIn(0f, 1f)
                // Linear in p, like the cover and the texts (morphFromMini): an extra smooth() here made the plate finish before them.
                val t = p
                val from = ls.mini[MorphPart.Collapse]
                val to = ls.full[MorphPart.Collapse]
                val linked = from != null && to != null && !from.isEmpty && !to.isEmpty
                val left = if (linked) lerp(from.left - to.left, 0f, t) else 0f
                val top = if (linked) lerp(from.top - to.top, 0f, t) else 0f
                val w = if (linked) lerp(from.width, size.width, t) else size.width
                val h = if (linked) lerp(from.height, size.height, t) else size.height
                val a = if (linked) 1f else smooth((p / 0.4f).coerceIn(0f, 1f))
                drawRoundRect(
                    color = scheme.onPrimary.copy(alpha = scheme.onPrimary.alpha * a),
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(h / 2f),
                )
                // The button's chevron stays on the plate for a moment and fades out as the cover and texts arrive.
                val ca = 1f - smooth((p / 0.3f).coerceIn(0f, 1f))
                if (linked && ca > 0f) {
                    val icon = 24.dp.toPx()
                    translate(from.center.x - to.left - icon / 2f, from.center.y - to.top - icon / 2f) {
                        with(chevron) { draw(Size(icon, icon), alpha = ca, colorFilter = ColorFilter.tint(scheme.primary)) }
                    }
                }
            }
            .pointerInput(onClick) { detectTapGestures { onClick() } }
            .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The cover itself is the one that flew in from the player (drawn by the root); this one takes over when it lands.
        SongArt(
            song,
            Modifier
                .size(48.dp)
                .onGloballyPositioned { lm.pillArt = it.boundsInRoot() }
                .graphicsLayer { alpha = if (progress() >= 0.999f && expansion() >= 0.999f) 1f else 0f },
            RoundedCornerShape(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            // Both texts are set in the style they have on the player page and only drawn smaller (see scaledLayout), so the glyphs and spacing are the same on both sides of the hand-over and the morph does not look like the font changing.
            val titleStyle = LocalTextStyle.current
            val artistStyle = MaterialTheme.typography.titleMedium
            Box(
                Modifier
                    .morphSpot(ls.full, MorphPart.Title)
                    .morphFromMini(ls, MorphPart.Title, MorphMode.Text, progress, fullSp = bodyLarge.fontSize.value)
                    .lyricsTakeover(progress)
                    .scaledLayout(bodyLarge.fontSize.value / 28f),
            ) {
                MarqueeText(
                    song.title,
                    style = titleStyle,
                    color = scheme.onPrimaryContainer,
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                Modifier
                    .morphSpot(ls.full, MorphPart.Artist)
                    .morphFromMini(ls, MorphPart.Artist, MorphMode.Text, progress, fullSp = bodySmall.fontSize.value)
                    .lyricsTakeover(progress)
                    .scaledLayout(bodySmall.fontSize.value / artistStyle.fontSize.value),
            ) {
                MarqueeText(
                    song.artists.joinToString(", "),
                    style = artistStyle,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.7f),
                )
            }
        }
    }
}

@Composable
private fun LyricsControls(
    playing: Boolean,
    synced: Boolean,
    static: Boolean,
    onStatic: (Boolean) -> Unit,
    onBack: () -> Unit,
    onMore: () -> Unit,
    ls: MorphSpots,
    progress: () -> Float,
) {
    val controller = LocalContext.current.yuki.controller
    val position by controller.positionMs.collectAsStateWithLifecycle()
    val duration by controller.durationMs.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MorphIconButton(
                onClick = controller::togglePlay,
                container = scheme.tertiary,
                content = scheme.onTertiary,
                width = 72.dp,
                height = 72.dp,
                restCorner = if (playing) 22.dp else 36.dp,
                modifier = Modifier.morphSpot(ls.full, MorphPart.Play).morphFromMini(ls, MorphPart.Play, MorphMode.Move, progress),
                morph = morphButton(ls, MorphPart.Play, progress, miniContainer = scheme.tertiary, miniContent = scheme.onTertiary, miniIconScale = 40f / 34f),
            ) {
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) tr("Pause") else tr("Play"), Modifier.size(34.dp))
            }
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                // The plate follows the bar and grows with it, so it comes out from behind the widening bar; the bar starts as the player's own (same spot and width) and is laid out wider, not stretched.
                Box(
                    Modifier
                        .matchParentSize()
                        .seekPlate(ls, progress, 16.dp, 8.dp)
                        .background(scheme.onPrimary, RoundedCornerShape(36.dp)),
                )
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).morphSpot(ls.full, MorphPart.Seek)) {
                    WavySeekBar(
                        progress = if (duration > 0) position.toFloat() / duration else 0f,
                        isPlaying = playing,
                        onSeek = { f -> controller.seekTo((f * duration).toLong()) },
                        modifier = Modifier
                            .seekFromPlayer(ls, progress)
                            .morphEnter(progress, 0f, 0.15f)
                            .morphTint(scheme.onPrimaryContainer, progress),
                        color = scheme.primary,
                        trackColor = scheme.primary.copy(alpha = 0.3f),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().morphEnter(progress, 0.3f, 1f, dy = 72.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            MorphIconButton(onClick = onBack, container = scheme.onPrimary, content = scheme.primary, width = 52.dp, height = 52.dp) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back"))
            }
            if (synced) {
                listOf(false to tr("Synced"), true to tr("Static")).forEach { (value, label) ->
                    val selected = static == value
                    MorphIconButton(
                        onClick = { onStatic(value) },
                        container = if (selected) scheme.primary else scheme.onPrimary,
                        content = if (selected) scheme.onPrimary else scheme.primary,
                        modifier = Modifier.weight(1f),
                        height = 52.dp,
                        restCorner = if (selected) 26.dp else 12.dp,
                    ) { Text(label, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            MorphIconButton(onClick = onMore, container = scheme.onPrimary, content = scheme.primary, width = 52.dp, height = 52.dp) {
                Icon(Icons.Rounded.MoreVert, tr("Lyrics options"))
            }
        }
    }
}

/**
 * The same chip for a streamed song, e.g. "44.1 kHz • 891 kbps • FLAC". The decoder's sample rate and codec
 * win; the bitrate is the one the source stated or that was measured from the file size, since the decoder
 * rarely knows it for lossless audio. Null until the player has opened the song.
 */
private fun streamInfo(song: Song, live: LiveAudio?): String? {
    val videoId = song.videoId ?: return null
    if (live == null || live.mediaId != song.id.toString()) return null
    val source = QualityResolver.formatOf(videoId)
    val rate = (live.sampleRate ?: source?.sampleRateHz)?.let { "%.1f kHz".format(java.util.Locale.ROOT, it / 1000f) }
    val kbps = source?.kbps ?: live.bitrate?.div(1000)
    var codec = when (val mime = live.mime?.removePrefix("audio/")) {
        null -> source?.codec
        "flac" -> "FLAC"
        "alac" -> "ALAC"
        "opus" -> "OPUS"
        "vorbis" -> "VORBIS"
        "mpeg" -> "MP3"
        "mp4a-latm" -> "AAC"
        "raw" -> "WAV"
        else -> mime.uppercase(java.util.Locale.ROOT)
    }
    val depth = source?.bitDepth
    if (codec != null && source?.lossless == true && depth != null && depth > 16) codec = "$codec $depth-bit"
    return listOfNotNull(rate, kbps?.takeIf { it > 0 }?.let { "$it kbps" }, codec).joinToString(" • ").ifEmpty { null }
}

/** Sample rate, bitrate and codec of a local file, e.g. "44.1 kHz • 785 kbps • FLAC". */
private fun audioInfo(context: Context, song: Song): String? {
    if (song.videoId != null) return null
    val extractor = MediaExtractor()
    return try {
        extractor.setDataSource(context, song.uri, null)
        val format = (0 until extractor.trackCount)
            .map(extractor::getTrackFormat)
            .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            ?: return null
        val rate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            "%.1f kHz".format(java.util.Locale.ROOT, format.getInteger(MediaFormat.KEY_SAMPLE_RATE) / 1000f)
        } else null
        // Lossless files rarely declare a bitrate, so fall back to file size over duration.
        val size = song.path?.let { java.io.File(it).length() } ?: 0L
        val bps = when {
            format.containsKey(MediaFormat.KEY_BIT_RATE) -> format.getInteger(MediaFormat.KEY_BIT_RATE).toLong()
            song.durationMs > 0 -> size * 8000 / song.durationMs
            else -> 0L
        }
        val codec = when (val mime = format.getString(MediaFormat.KEY_MIME).orEmpty().removePrefix("audio/")) {
            "mpeg" -> "MP3"
            "mp4a-latm" -> "AAC"
            "raw" -> song.path?.substringAfterLast('.', "")?.uppercase(java.util.Locale.ROOT)?.ifEmpty { null } ?: "PCM"
            else -> mime.uppercase(java.util.Locale.ROOT)
        }
        listOfNotNull(rate, if (bps > 0) "${bps / 1000} kbps" else null, codec).joinToString(" • ")
    } catch (e: Exception) {
        null
    } finally {
        extractor.release()
    }
}

@Composable
private fun SeekSection(song: Song?, barModifier: Modifier = Modifier, labelsModifier: Modifier = Modifier, thumbScale: () -> Float = { 1f }, flat: Boolean = false) {
    val context = LocalContext.current
    val controller = context.yuki.controller
    val position by controller.positionMs.collectAsStateWithLifecycle()
    val duration by controller.durationMs.collectAsStateWithLifecycle()
    val playing by controller.isPlaying.collectAsStateWithLifecycle()
    val showInfo by context.yuki.settings.showFileInfo.flow.collectAsStateWithLifecycle()
    val live by controller.audioFormat.collectAsStateWithLifecycle()
    val localInfo by produceState<String?>(null, song?.id, showInfo) {
        value = null
        if (showInfo) value = song?.let { withContext(Dispatchers.IO) { audioInfo(context, it) } }
    }
    // Streamed songs are read from memory (the decoder's format plus what the source said), so no IO is needed.
    val info = if (song?.videoId != null) {
        remember(song.id, live, showInfo) { if (showInfo) streamInfo(song, live) else null }
    } else {
        localInfo
    }
    Column(Modifier.fillMaxWidth()) {
        WavySeekBar(
            progress = if (duration > 0) position.toFloat() / duration else 0f,
            isPlaying = playing,
            onSeek = { f -> controller.seekTo((f * duration).toLong()) },
            modifier = barModifier,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.25f),
            thumbScale = thumbScale,
            flat = flat,
        )
        Row(labelsModifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(formatTime(position), style = MaterialTheme.typography.labelMedium)
            info?.let {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f), contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                    Text(it, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            Text(formatTime(duration), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LyricsBlock(
    song: Song,
    playing: Boolean,
    static: Boolean,
    textScale: Float,
    topInsetPx: Int,
    bottomInsetPx: Int,
    ls: MorphSpots,
    progress: () -> Float,
    linesTime: () -> Float,
    onChooseFile: () -> Unit,
) {
    val app = LocalContext.current.yuki
    // Loading and message states sit between the bars that overlay the page, not on the screen centre.
    val density = LocalDensity.current
    val barInsets = Modifier.padding(top = with(density) { topInsetPx.toDp() }, bottom = with(density) { bottomInsetPx.toDp() })
    val ui by app.lyrics.state.collectAsStateWithLifecycle()
    LaunchedEffect(song.id) { app.lyrics.ensure(song) }
    val settings = app.settings
    val showTranslation by settings.showTranslation.flow.collectAsStateWithLifecycle()
    val showRomanization by settings.showRomanization.flow.collectAsStateWithLifecycle()
    val showPreview by settings.lyricsPreview.flow.collectAsStateWithLifecycle()
    val blurLyrics by settings.blurLyrics.flow.collectAsStateWithLifecycle()
    val blurStrength by settings.blurStrength.flow.collectAsStateWithLifecycle()
    val alignPref by settings.lyricsAlign.flow.collectAsStateWithLifecycle()
    val lyricsSize by settings.lyricsSize.flow.collectAsStateWithLifecycle()
    val offset by app.lyrics.offsetMs.collectAsStateWithLifecycle()
    val offsetState = rememberUpdatedState(offset)
    val syncMs by settings.lyricsSyncMs.flow.collectAsStateWithLifecycle()
    val syncState = rememberUpdatedState(syncMs)
    val position = remember { { app.controller.livePosition() + offsetState.value + syncState.value } }
    val align = when (alignPref) {
        "center" -> TextAlign.Center
        "end" -> TextAlign.End
        else -> TextAlign.Start
    }

    Column(Modifier.fillMaxSize()) {
        val sungLine = (ui as? LyricsUi.Ready)?.lyrics?.let { it.synced && !it.instrumental && !static } == true
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .morphSpot(ls.full, MorphPart.Preview)
                .lyricsFromPreview(ls, progress, textScale * lyricsSize / 100f, sungLine, perLine = !showPreview),
            contentAlignment = Alignment.Center,
        ) {
            when (val state = ui) {
                is LyricsUi.Ready -> LyricsPane(
                    lyrics = remember(state.lyrics, static) {
                        val l = state.lyrics
                        if (static) Lyrics(l.lines, false, l.instrumental, l.provider) else l
                    },
                    positionMs = position,
                    isPlaying = playing,
                    onSeek = { app.controller.seekTo((it - offsetState.value).coerceAtLeast(0L)) },
                    showTranslation = showTranslation,
                    showRomanization = showRomanization,
                    blurInactive = blurLyrics,
                    blurStrength = blurStrength / 100f,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    align = align,
                    textScale = textScale * lyricsSize / 100f,
                    enter = if (showPreview) null else linesTime,
                    inactiveAlpha = { smooth(((progress() - 0.2f) / 0.7f).coerceIn(0f, 1f)) },
                    extrasAlpha = { if (showPreview) smooth(((progress() - 0.4f) / 0.6f).coerceIn(0f, 1f)) else 1f },
                    // With a preview line to start from, the two lines crossfade over the first stretch: they may wrap differently, and after a scroll the sung line is not where the preview expects it.
                    sungAlpha = { if (ls.mini[MorphPart.Preview] == null) 1f else smooth((progress() / LYRICS_CROSS).coerceIn(0f, 1f)) },
                )
                LyricsUi.Idle, LyricsUi.Loading -> Box(Modifier.fillMaxSize().then(barInsets), contentAlignment = Alignment.Center) { LoadingIndicator() }
                LyricsUi.NotFound, LyricsUi.Error -> Column(Modifier.fillMaxSize().then(barInsets), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(
                        if (state == LyricsUi.Error) tr("Couldn't load lyrics. Check your connection.") else tr("No lyrics found."),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    // Same pairs as the controls around this page: primary on onPrimary for the main action,
                    // the reverse for the quiet one, so both follow the cover's palette.
                    val scheme = MaterialTheme.colorScheme
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { app.lyrics.refetch(song) },
                        colors = ButtonDefaults.buttonColors(containerColor = scheme.primary, contentColor = scheme.onPrimary),
                    ) { Text(tr("Search again")) }
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = onChooseFile,
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = scheme.onPrimary, contentColor = scheme.primary),
                    ) { Text(tr("Choose file")) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArtistPickerSheet(artists: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    PredictiveBottomSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr("Go to artist"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            artists.forEachIndexed { i, name ->
                val shape = RoundedCornerShape(
                    topStart = if (i == 0) 26.dp else 6.dp,
                    topEnd = if (i == 0) 26.dp else 6.dp,
                    bottomStart = if (i == artists.lastIndex) 26.dp else 6.dp,
                    bottomEnd = if (i == artists.lastIndex) 26.dp else 6.dp,
                )
                Surface(
                    onClick = { onPick(name) },
                    shape = shape,
                    color = if (i == 0) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        ArtistAvatar(name, 48.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (i == 0) Text(tr("Main artist"), style = MaterialTheme.typography.bodySmall, color = scheme.onSecondaryContainer.copy(alpha = 0.75f))
                        }
                    }
                }
            }
        }
    }
}

/** How long the lyric lines take to drop in. */
private const val LYRICS_LINES_MS = MORPH_MS

/** The part of the morph's time at which its eased progress is [p]. */
private fun morphTime(p: Float): Float {
    if (p <= 0f) return 0f
    if (p >= 1f) return 1f
    var low = 0f
    var high = 1f
    repeat(12) {
        val mid = (low + high) / 2f
        if (MORPH_EASING.transform(mid) < p) low = mid else high = mid
    }
    return (low + high) / 2f
}
