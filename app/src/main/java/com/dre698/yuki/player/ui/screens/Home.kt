@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.TextButton
import com.dre698.yuki.player.data.DailyMix
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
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
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

private const val MIX_SIZE = 20
private const val DAILY_PREVIEW = 5
private const val RECENT_SIZE = 12

/**
 * The start page: a daily mix of everything playable (device files and the YouTube Music songs seen so far),
 * what was played last, and a few numbers about listening. YouTube plays count like any other in the history.
 */
@Composable
fun HomeTab(
    songs: List<Song>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: LibraryActions,
    bottomPadding: Dp,
    onOpenStats: () -> Unit,
    onOpenDailyMix: () -> Unit,
    onOpenRecent: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.yuki
    val plays by app.history.plays.collectAsStateWithLifecycle()
    val streak by app.history.streak.collectAsStateWithLifecycle()

    val remote = remember(plays) { app.yt.remote.all() }
    val pool = remember(songs, remote) { songs + remote }
    val byId = remember(pool) { pool.associateBy { it.id } }
    val day = remember { System.currentTimeMillis() / 86_400_000L }

    val recent = remember(plays, byId) { plays.mapNotNull { byId[it.id] }.take(RECENT_SIZE) }
    val yourMix = remember(pool, plays, byId, day) {
        val favourites = plays.sortedByDescending { it.count }.mapNotNull { byId[it.id] }.take(8)
        (favourites + pool.shuffled(Random(day))).distinctBy { it.id }.take(MIX_SIZE).shuffled(Random(day + 1))
    }
    // Kept for the whole day, so it doesn't reshuffle every time a song is played.
    val dailyMix = remember(pool, DailyMix.version) { DailyMix.get(context, pool, plays, app.history.today()) }
    val totalPlays = plays.sumOf { it.count }
    val totalMs = remember(plays, byId) { plays.sumOf { it.ms + (byId[it.id]?.durationMs ?: 0L) * it.base } }
    // The song with the most listening time (plays from before time tracking count by song length).
    val topSong = remember(plays, byId) {
        plays.mapNotNull { p -> byId[p.id]?.let { Triple(it, p.count, p.ms + it.durationMs * p.base) } }.maxByOrNull { it.third }
    }
    val dailyMs by app.history.dailyMs.collectAsStateWithLifecycle()
    val weekMs = remember(plays, dailyMs) {
        val today = app.history.today()
        (today - 6..today).map { it to (dailyMs[it] ?: 0L) }
    }

    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greeting = when (hour) {
        in 4..10 -> "Good morning"
        in 11..17 -> "Good afternoon"
        else -> "Good evening"
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "top") {
            Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle(tr(greeting), Modifier.weight(1f))
                FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Settings, tr("Settings"))
                }
            }
        }

        if (pool.isEmpty()) {
            item(key = "empty") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr("Nothing to play yet"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        tr("Add music to your device or open YouTube to get started."),
                        modifier = Modifier.padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            item(key = "mix_header") {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Your Mix"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "${yourMix.size} ${tr("songs")}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { actions.onShuffle(yourMix) }, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Rounded.Shuffle, null)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Shuffle"), maxLines = 1)
                    }
                }
            }
            if (yourMix.size >= 3) {
                item(key = "collage") { MixCollage(yourMix) { actions.onPlay(yourMix, it) } }
            }

            if (recent.isNotEmpty()) {
                item(key = "recent") {
                    Column {
                        SectionHeader(tr("Recently played"), onOpenRecent)
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            itemsIndexed(recent, key = { _, s -> s.id }) { index, song ->
                                RecentCard(song) { actions.onPlay(recent, index) }
                            }
                        }
                    }
                }
            }

            if (dailyMix.isNotEmpty()) {
                item(key = "daily") {
                    Column {
                        Row(Modifier.fillMaxWidth().padding(end = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            SectionTitle(tr("Daily mix"), Modifier.weight(1f), bottom = 0.dp)
                            TextButton(shapes = ButtonDefaults.shapes(), onClick = onOpenDailyMix) { Text(tr("See all")) }
                            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { actions.onPlay(dailyMix, 0) }, modifier = Modifier.height(48.dp)) {
                                Icon(Icons.Rounded.PlayArrow, null)
                                Spacer(Modifier.width(8.dp))
                                Text(tr("Play all"), maxLines = 1)
                            }
                        }
                        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            dailyMix.take(DAILY_PREVIEW).forEachIndexed { index, song ->
                                val current = song.id == currentId
                                SongRow(song, current, current && isPlaying, actions, onClick = { actions.onPlay(dailyMix, index) })
                            }
                        }
                    }
                }
            }

            if (plays.isNotEmpty()) {
                item(key = "stats") { StatsCard(totalPlays, totalMs, streak, topSong, weekMs, onOpenStats) }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String, onMore: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(text, Modifier.weight(1f))
        TextButton(shapes = ButtonDefaults.shapes(), onClick = onMore) { Text(tr("See all")) }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier, bottom: Dp = 12.dp) {
    Text(
        text,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, bottom = bottom),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
    )
}

/** Six covers of the mix: one large, two beside it and three underneath. */
@Composable
private fun MixCollage(mix: List<Song>, onPlay: (Int) -> Unit) {
    val s = mix.take(6)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(260.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CollageTile(s.getOrNull(0), Modifier.weight(1.4f).fillMaxHeight(), 36.dp) { onPlay(0) }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CollageTile(s.getOrNull(1), Modifier.weight(1f).fillMaxWidth(), 28.dp) { onPlay(1) }
                CollageTile(s.getOrNull(2), Modifier.weight(1f).fillMaxWidth(), 28.dp) { onPlay(2) }
            }
        }
        if (s.size > 3) {
            Row(Modifier.fillMaxWidth().height(112.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 3..5) CollageTile(s.getOrNull(i), Modifier.weight(1f).fillMaxHeight(), 24.dp) { onPlay(i) }
            }
        }
    }
}

@Composable
private fun CollageTile(song: Song?, modifier: Modifier, corner: Dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(corner)
    Box(modifier.clip(shape).clickable(enabled = song != null, onClick = onClick)) {
        SongArt(song, Modifier.fillMaxSize(), shape, px = 512)
    }
}

@Composable
private fun RecentCard(song: Song, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    // Only the cover is rounded: clipping the whole column with the rounded shape cut the artist's first letter.
    Column(
        Modifier.width(132.dp).clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SongArt(song, Modifier.size(132.dp), shape, px = 384)
        Text(
            song.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            song.artist,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Listening summary: a header, the total time, a few numbers, the top song and the last seven days as bars. */
@Composable
private fun StatsCard(
    plays: Int,
    listenedMs: Long,
    streak: Int,
    topSong: Triple<Song, Int, Long>?,
    week: List<Pair<Long, Long>>,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainerHigh,
    ) {
        Column {
            // Header band, a step darker than the card.
            Row(
                Modifier.fillMaxWidth().background(scheme.surfaceContainer).padding(start = 24.dp, end = 20.dp, top = 18.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Listening stats"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(tr("All time"), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                Box(Modifier.size(40.dp).clip(CircleShape).background(scheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = scheme.onPrimaryContainer)
                }
            }
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(formatListened(listenedMs), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stat("$plays", tr("Plays"), Modifier.weight(1f))
                    Stat(formatListened(week.sumOf { it.second }), tr("This week"), Modifier.weight(1f))
                    Stat("$streak", tr("Day streak"), Modifier.weight(1f))
                }
                if (topSong != null) {
                    val (song, count, _) = topSong
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        SongArt(song, Modifier.size(52.dp), RoundedCornerShape(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tr("Top song"), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                            Text(song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${song.artist} · $count ${tr("plays")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                WeekBars(week)
            }
        }
    }
}

/** Time listened on each of the last seven days; today is the accent color. */
@Composable
private fun WeekBars(week: List<Pair<Long, Long>>) {
    val scheme = MaterialTheme.colorScheme
    val peak = (week.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        week.forEachIndexed { index, (day, ms) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height((64.dp * (ms.toFloat() / peak)).coerceAtLeast(10.dp))
                        .clip(CircleShape)
                        .background(if (index == week.lastIndex) scheme.primary else scheme.primary.copy(alpha = 0.35f)),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    LocalDate.ofEpochDay(day).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
