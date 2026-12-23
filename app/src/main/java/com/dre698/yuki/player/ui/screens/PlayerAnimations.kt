package com.dre698.yuki.player.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.yuki
import kotlin.math.abs

/**
 * Cover carousel over the play queue: depending on the carousel style the previous and/or next cover peeks in, swiping
 * changes the song, and any other song change slides the carousel along.
 */
@Composable
internal fun ArtCarousel(
    song: Song,
    corner: Dp,
    scale: Float,
    modifier: Modifier = Modifier,
    onOpenAlbum: (Song) -> Unit = {},
) {
    val app = LocalContext.current.yuki
    val controller = app.controller
    val style by app.settings.carouselStyle.flow.collectAsStateWithLifecycle()
    val peek = style != "none"
    val onePeek = style == "one"
    val artPx by app.settings.artQuality.flow.collectAsStateWithLifecycle()
    val entries by controller.queueOrder.collectAsStateWithLifecycle()
    val index by controller.queueIndex.collectAsStateWithLifecycle()
    val current = entries.indexOfFirst { it.window == index }
    val queue by rememberUpdatedState(entries)
    val position by rememberUpdatedState(current)
    val pager = rememberPagerState(initialPage = current.coerceAtLeast(0)) { queue.size.coerceAtLeast(1) }
    var swiped by remember { mutableStateOf(false) }

    // Same song, new order (shuffle on/off): the pager is moved to the song's new page before the frame is measured, so for a frame it does not show whichever cover now sits on the old page number.
    var lastWindow by remember { mutableIntStateOf(index) }
    val reordered = remember { booleanArrayOf(false) }
    SideEffect {
        if (index == lastWindow && current >= 0 && current != pager.currentPage && !pager.isScrollInProgress) {
            reordered[0] = true
            pager.requestScrollToPage(current)
        }
        lastWindow = index
    }
    LaunchedEffect(current, entries) {
        if (reordered[0]) {
            reordered[0] = false
            return@LaunchedEffect
        }
        if (current < 0 || current == pager.currentPage) return@LaunchedEffect
        swiped = false
        // Neighbors slide; a jump across the queue switches at once.
        if (abs(current - pager.currentPage) == 1) {
            pager.animateScrollToPage(current, animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
        } else {
            pager.scrollToPage(current)
        }
    }
    LaunchedEffect(pager) {
        pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) swiped = true }
    }
    // Only a finished swipe by the user changes the song.
    LaunchedEffect(pager) {
        snapshotFlow { pager.isScrollInProgress }.collect { scrolling ->
            if (scrolling || !swiped) return@collect
            swiped = false
            val target = pager.settledPage
            if (target != position) queue.getOrNull(target)?.let { controller.skipTo(it.window) }
        }
    }

    HorizontalPager(
        state = pager,
        modifier = modifier.fillMaxSize().bleed(24.dp),
        // Same side padding as the rest of the player, so the cover lines up with it.
        contentPadding = PaddingValues(horizontal = 24.dp),
        // Without previews the neighbors sit just past the screen edges; swiping still works.
        pageSpacing = if (peek) 10.dp else 24.dp,
        key = { queue.getOrNull(it)?.window ?: -1 },
    ) { page ->
        val shape = RoundedCornerShape(corner)
        val pageSong = queue.getOrNull(page)?.song ?: song
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SongArt(
                pageSong,
                Modifier
                    .aspectRatio(1f)
                    .clickable { onOpenAlbum(pageSong) }
                    .graphicsLayer {
                        val offset = (pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                        val away = abs(offset)
                        val zoom = if (peek) scale + (0.84f - scale) * away else scale
                        scaleX = zoom
                        scaleY = zoom
                        // A shrunk neighbor is pulled toward the middle so its edge still peeks in.
                        if (peek) translationX = offset * size.width * (1f - zoom) / 2f
                        // With one peek only the next cover shows: the previous one fades in as it is swiped to and is gone at rest.
                        alpha = when {
                            !peek -> 1f
                            onePeek && page < pager.currentPage -> 1f - away
                            else -> 1f - 0.4f * away
                        }
                        // Shadow on this same layer: as a child it is cut to a square whenever alpha < 1.
                        shadowElevation = 16.dp.toPx()
                        this.shape = shape
                    },
                shape,
                px = artPx,
            )
        }
    }
}

/** Lets the content reach past the screen's side padding. */
private fun Modifier.bleed(side: Dp): Modifier = layout { measurable, constraints ->
    val extra = side.roundToPx()
    val width = constraints.maxWidth + extra * 2
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}

/** Slides the song texts out and in, following the direction of travel through the queue. */
@Composable
internal fun SongSwitcher(song: Song?, modifier: Modifier = Modifier, content: @Composable (Song?) -> Unit) {
    val controller = LocalContext.current.yuki.controller
    val entries by controller.queueOrder.collectAsStateWithLifecycle()
    AnimatedContent(
        targetState = song,
        modifier = modifier,
        contentKey = { it?.id },
        transitionSpec = {
            val from = entries.indexOfFirst { it.song.id == initialState?.id }
            val to = entries.indexOfFirst { it.song.id == targetState?.id }
            val way = if (to >= from) 1 else -1
            (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { way * it / 3 } + fadeIn(tween(220, delayMillis = 60)))
                .togetherWith(slideOutHorizontally(tween(180)) { -way * it / 3 } + fadeOut(tween(120)))
        },
        label = "song",
    ) { content(it) }
}
