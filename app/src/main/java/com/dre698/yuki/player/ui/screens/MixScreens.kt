package com.dre698.yuki.player.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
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
    var refining by remember { mutableStateOf(false) }
    DetailScreen(
        tr("Daily mix"), "${mix.size} ${tr("songs")} · ${tr("Fresh every day")}", mix,
        currentId, isPlaying, actions, bottomPadding, onBack,
        extraActions = {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { refining = true }, enabled = mix.isNotEmpty()) {
                Icon(Icons.Rounded.AutoAwesome, null)
                Spacer(Modifier.width(6.dp))
                Text(tr("Refine"))
            }
        },
    )
    if (refining) {
        // The current mix comes first so the AI always sees it, then the rest of the library.
        val candidates = remember(mix, pool) { mix + pool.filter { s -> mix.none { it.id == s.id } } }
        AiPickDialog(
            title = tr("Refine daily mix"),
            hint = tr("Say what the mix should feel like today and the AI picks again from your library, for example: more upbeat, no slow songs."),
            confirmLabel = tr("Refine"),
            kind = "daily_mix",
            pool = candidates,
            keepFirst = mix.size,
            min = 15,
            max = 30,
            onDismiss = { refining = false },
        ) { _, songs ->
            refining = false
            DailyMix.override(context, app.history.today(), songs)
            Toast.makeText(context, tr("Daily mix updated"), Toast.LENGTH_SHORT).show()
        }
    }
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
