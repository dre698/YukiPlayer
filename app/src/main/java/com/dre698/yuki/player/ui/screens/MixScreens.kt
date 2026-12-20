package com.dre698.yuki.player.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.DailyMix
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yuki

private const val RECENT_LIMIT = 100

/** The whole daily mix, the same list as the preview on Home. */
@Composable
fun DailyMixScreen(
    songs: List<Song>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: LibraryActions,
    bottomPadding: Dp,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.yuki
    val plays by app.history.plays.collectAsStateWithLifecycle()
    val remote = remember(plays) { app.yt.remote.all() }
    val pool = remember(songs, remote) { songs + remote }
    val mix = remember(pool, DailyMix.version) { DailyMix.get(context, pool, plays, app.history.today()) }
    DetailScreen(
        tr("Daily mix"), "${mix.size} ${tr("songs")} · ${tr("Fresh every day")}", mix,
        currentId, isPlaying, actions, bottomPadding, onBack,
    )
}

/** What was played, newest first. */
@Composable
fun RecentlyPlayedScreen(
    songs: List<Song>,
    currentId: Long?,
    isPlaying: Boolean,
    actions: LibraryActions,
    bottomPadding: Dp,
    onBack: () -> Unit,
) {
    val app = LocalContext.current.yuki
    val plays by app.history.plays.collectAsStateWithLifecycle()
    val remote = remember(plays) { app.yt.remote.all() }
    val list = remember(songs, remote, plays) {
        val byId = (songs + remote).associateBy { it.id }
        plays.mapNotNull { byId[it.id] }.take(RECENT_LIMIT)
    }
    DetailScreen(
        tr("Recently played"), "${list.size} ${tr("songs")}", list,
        currentId, isPlaying, actions, bottomPadding, onBack,
    )
}
