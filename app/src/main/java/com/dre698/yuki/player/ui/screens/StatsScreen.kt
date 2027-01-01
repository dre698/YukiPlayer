@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.dre698.yuki.player.ui.screens

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import com.dre698.yuki.player.ui.components.FastScrollLazyColumn
import com.dre698.yuki.player.ui.components.LocalBackBlocked
import com.dre698.yuki.player.ui.components.PredictiveSeekBack
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yuki
import com.dre698.yuki.player.yt.hasRealAlbum
import com.dre698.yuki.player.ui.components.ArtistAvatar
import com.dre698.yuki.player.ui.components.CollapsingPage
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private const val TOP_COUNT = 5

/** The rankings that "See all" can open in full. */
private enum class TopList(val title: String) { SONGS("Top songs"), ARTISTS("Top artists"), ALBUMS("Top albums") }

private class Ranked(val title: String, val subtitle: String?, val plays: Int, val ms: Long, val songs: List<Song>)

private class Acc(var plays: Int = 0, var ms: Long = 0L, val songs: MutableList<Song> = mutableListOf())

/**
 * Detailed listening statistics. YouTube songs count like files: both are recorded in the same history.
 * Time is what was actually played; plays from before time tracking are estimated from the song's length.
 */
@Composable
fun StatsScreen(songs: List<Song>, currentId: Long?, actions: LibraryActions, bottomPadding: Dp, onBack: () -> Unit) {
    val app = LocalContext.current.yuki
    val plays by app.history.plays.collectAsStateWithLifecycle()
    val streak by app.history.streak.collectAsStateWithLifecycle()
    val daily by app.history.daily.collectAsStateWithLifecycle()
    val dailyMs by app.history.dailyMs.collectAsStateWithLifecycle()

    val remote = remember(plays) { app.yt.remote.all() }
    val byId = remember(songs, remote) { (songs + remote).associateBy { it.id } }
    // Song, plays and listening time.
    val known = remember(plays, byId) {
        plays.mapNotNull { p -> byId[p.id]?.let { Triple(it, p.count, p.ms + it.durationMs * p.base) } }
    }

    val totalPlays = plays.sumOf { it.count }
    val totalMs = remember(plays, byId) { plays.sumOf { it.ms + (byId[it.id]?.durationMs ?: 0L) * it.base } }
    val activeDays = remember(plays) { app.history.activeDays() }

    val allTopSongs = remember(known) {
        known.sortedByDescending { it.third }.map { (s, c, ms) -> Ranked(s.title, s.artist, c, ms, listOf(s)) }
    }
    val allTopArtists = remember(known) {
        val map = LinkedHashMap<String, Acc>()
        for ((s, c, ms) in known) {
            val name = s.artists.firstOrNull() ?: continue
            val a = map.getOrPut(name) { Acc() }
            a.plays += c
            a.ms += ms
            a.songs += s
        }
        map.entries.sortedByDescending { it.value.ms }.map { Ranked(it.key, null, it.value.plays, it.value.ms, it.value.songs) }
    }
    val allTopAlbums = remember(known) {
        val map = LinkedHashMap<String, Acc>()
        for ((s, c, ms) in known) {
            if (!s.hasRealAlbum()) continue
            val a = map.getOrPut(s.album) { Acc() }
            a.plays += c
            a.ms += ms
            a.songs += s
        }
        map.entries.sortedByDescending { it.value.ms }
            .map { Ranked(it.key, it.value.songs.first().artist, it.value.plays, it.value.ms, it.value.songs) }
    }

    val topSongs = allTopSongs.take(TOP_COUNT)
    val topArtists = allTopArtists.take(TOP_COUNT)
    val topAlbums = allTopAlbums.take(TOP_COUNT)

    var expanded by rememberSaveable { mutableStateOf<TopList?>(null) }
    // Kept here so that coming back from a full list returns to the same spot.
    val statsState = rememberLazyListState()
    // Seekable, so the back gesture drags the full list back into its card.
    val morph = remember { SeekableTransitionState(expanded) }
    LaunchedEffect(expanded) { morph.animateTo(expanded) }
    PredictiveSeekBack(
        state = morph,
        enabled = expanded != null && !LocalBackBlocked.current,
        from = expanded,
        to = null,
        onDragging = {},
        onBack = { expanded = null },
    )
    // Keeps each page's collapsed title bar while the other one is shown.
    val pages = rememberSaveableStateHolder()

    val today = remember(plays) { app.history.today() }
    val week = (today - 6..today).map { Triple(it, daily[it] ?: 0, dailyMs[it] ?: 0L) }
    fun playsIn(days: Int) = (today - days + 1..today).sumOf { daily[it] ?: 0 }
    fun timeIn(days: Int) = (today - days + 1..today).sumOf { dailyMs[it] ?: 0L }

    SharedTransitionLayout(Modifier.fillMaxSize()) {
        rememberTransition(morph, label = "seeAll").AnimatedContent(
            transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(350)) },
        ) { open ->
            val page = this
            pages.SaveableStateProvider(open?.name ?: "stats") {
                if (open != null) {
                    val list = when (open) {
                        TopList.SONGS -> allTopSongs
                        TopList.ARTISTS -> allTopArtists
                        TopList.ALBUMS -> allTopAlbums
                    }
                    // The same key as the card, so the card grows into this page.
                    Box(
                        Modifier
                            .sharedBounds(rememberSharedContentState(open), page, clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(28.dp)))
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                        CollapsingPage(tr(open.title), { expanded = null }) {
                            FastScrollLazyColumn(
                                Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
                            ) {
                                itemsIndexed(list) { index, item ->
                                    val top = if (index == 0) 28.dp else 6.dp
                                    val end = if (index == list.lastIndex) 28.dp else 6.dp
                                    Surface(
                                        Modifier.fillMaxWidth().padding(bottom = 2.dp),
                                        shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = end, bottomEnd = end),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    ) {
                                        RankedRow(index, item, leading = { r ->
                                            if (open == TopList.ARTISTS) ArtistAvatar(r.title, 48.dp)
                                            else SongArt(r.songs.first(), Modifier.size(48.dp), RoundedCornerShape(12.dp))
                                        }) {
                                            if (open == TopList.SONGS) actions.onPlay(list.map { it.songs.first() }, index)
                                            else actions.onPlay(item.songs.distinctBy { it.id }, 0)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    CollapsingPage(tr("Listening stats"), onBack) {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            state = statsState,
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            item(key = "summary") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        StatTile("$totalPlays", tr("Plays"), Modifier.weight(1f))
                                        StatTile(formatListened(totalMs), tr("Listening time"), Modifier.weight(1f))
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        StatTile("${plays.size}", tr("Songs"), Modifier.weight(1f))
                                        StatTile("$streak", tr("Day streak"), Modifier.weight(1f))
                                        StatTile("$activeDays", tr("Active days"), Modifier.weight(1f))
                                    }
                                }
                            }
                            item(key = "periods") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for ((label, days) in listOf("Today" to 1, "7 days" to 7, "30 days" to 30)) {
                                        StatTile(formatListened(timeIn(days)), tr(label), Modifier.weight(1f), detail = "${playsIn(days)} ${tr("plays")}")
                                    }
                                }
                            }
                            item(key = "chart") { WeekChart(week) }
                            if (topSongs.isNotEmpty()) item(key = "songs") {
                                RankedCard(Modifier.sharedBounds(rememberSharedContentState(TopList.SONGS), page, clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(28.dp))), tr("Top songs"), topSongs, onSeeAll = if (allTopSongs.size > TOP_COUNT) ({ expanded = TopList.SONGS }) else null, leading = { r -> SongArt(r.songs.first(), Modifier.size(48.dp), RoundedCornerShape(12.dp)) }) { i ->
                                    actions.onPlay(topSongs.map { it.songs.first() }, i)
                                }
                            }
                            if (topArtists.isNotEmpty()) item(key = "artists") {
                                RankedCard(Modifier.sharedBounds(rememberSharedContentState(TopList.ARTISTS), page, clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(28.dp))), tr("Top artists"), topArtists, onSeeAll = if (allTopArtists.size > TOP_COUNT) ({ expanded = TopList.ARTISTS }) else null, leading = { r -> ArtistAvatar(r.title, 48.dp) }) { i ->
                                    actions.onPlay(topArtists[i].songs.distinctBy { it.id }, 0)
                                }
                            }
                            if (topAlbums.isNotEmpty()) item(key = "albums") {
                                RankedCard(Modifier.sharedBounds(rememberSharedContentState(TopList.ALBUMS), page, clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(28.dp))), tr("Top albums"), topAlbums, onSeeAll = if (allTopAlbums.size > TOP_COUNT) ({ expanded = TopList.ALBUMS }) else null, leading = { r -> SongArt(r.songs.first(), Modifier.size(48.dp), RoundedCornerShape(12.dp)) }) { i ->
                                    actions.onPlay(topAlbums[i].songs.distinctBy { it.id }, 0)
                                }
                            }
                            item(key = "note") {
                                Text(
                                    tr("Time counts while music plays; earlier plays are estimated from song length."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "2h 5m", or "5m" under an hour. */
internal fun formatListened(ms: Long): String {
    val minutes = ms / 60_000L
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier, detail: String? = null) {
    Surface(modifier, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/** Time listened on each of the last seven days; the bar for today is the accent color. */
@Composable
private fun WeekChart(week: List<Triple<Long, Int, Long>>) {
    val peak = (week.maxOfOrNull { it.third } ?: 0L).coerceAtLeast(1L)
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainerHigh) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Last 7 days"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                week.forEachIndexed { index, (_, _, ms) ->
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        Text(
                            if (ms > 0) formatListened(ms) else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height((84.dp * (ms.toFloat() / peak)).coerceAtLeast(4.dp))
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (index == week.lastIndex) scheme.primary else scheme.secondaryContainer),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                week.forEach { (day, _, _) ->
                    val name = LocalDate.ofEpochDay(day).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                    Text(
                        name,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun RankedCard(modifier: Modifier, title: String, items: List<Ranked>, onSeeAll: (() -> Unit)?, leading: @Composable (Ranked) -> Unit, onClick: (Int) -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(vertical = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (onSeeAll != null) TextButton(shapes = ButtonDefaults.shapes(), onClick = onSeeAll) { Text(tr("See all")) }
            }
            items.forEachIndexed { index, item -> RankedRow(index, item, leading) { onClick(index) } }
        }
    }
}

@Composable
private fun RankedRow(index: Int, item: Ranked, leading: @Composable (Ranked) -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Wide enough for three digits in the full lists.
        Text("${index + 1}", modifier = Modifier.width(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1)
        leading(item)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            item.subtitle?.let {
                Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(formatListened(item.ms), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text("${item.plays} ${tr("plays")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
