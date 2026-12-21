package com.dre698.yuki.player.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dre698.yuki.player.data.AiPlaylist
import com.dre698.yuki.player.data.PlaylistStore
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.lyrics.AiConfig
import com.dre698.yuki.player.yt.YtFilter
import com.dre698.yuki.player.yt.YtResult
import com.dre698.yuki.player.yuki
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val MOODS = listOf("Chill", "Energetic", "Happy", "Dark", "Romantic", "Melancholic")
private val ACTIVITIES = listOf("Workout", "Focus", "Road trip", "Party", "Study", "Late night")
private val ERAS = listOf("Any era", "70s", "80s", "90s", "2000s", "2010s", "2020s")

/** Full-screen playlist builder: the choices become one request for the AI. */
@Composable
fun AiPlaylistLab(pool: List<Song>, onDismiss: () -> Unit, onResult: (name: String, songs: List<Song>) -> Unit) {
    val context = LocalContext.current
    val app = context.yuki
    val scope = rememberCoroutineScope()
    val plays by app.history.plays.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var stream by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var feel by remember { mutableStateOf("") }
    var moods by remember { mutableStateOf(emptySet<String>()) }
    var activities by remember { mutableStateOf(emptySet<String>()) }
    var era by remember { mutableStateOf("Any era") }
    var energy by remember { mutableStateOf(3) }
    var discovery by remember { mutableStateOf(3) }
    var min by remember { mutableStateOf("12") }
    var max by remember { mutableStateOf("24") }
    var genres by remember { mutableStateOf("") }
    var avoid by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("") }
    var favorites by remember { mutableStateOf(true) }
    var clean by remember { mutableStateOf(false) }

    val request = buildString {
        if (feel.isNotBlank()) append(feel.trim().trimEnd('.')).append(". ")
        if (moods.isNotEmpty()) append("Mood: ${moods.joinToString()}. ")
        if (activities.isNotEmpty()) append("Activity: ${activities.joinToString()}. ")
        if (era != "Any era") append("Only songs released in the $era. ")
        append("Energy level: $energy/5. Discovery: $discovery/5 where 1 is familiar and 5 is deep cuts. ")
        if (genres.isNotBlank()) append("Prioritize genres: ${genres.trim()}. ")
        if (avoid.isNotBlank()) append("Avoid genres: ${avoid.trim()}. ")
        if (language.isNotBlank()) append("Preferred song language: ${language.trim()}. ")
        if (favorites) append("Prefer songs close to the listener's favorites. ")
        if (clean) append("Avoid songs with explicit lyrics. ")
        append("Keep transitions smooth and avoid repeating one artist.")
    }

    fun generate() {
        val cfg = AiConfig.forFeatures(app.settings)
        if (cfg == null) {
            Toast.makeText(context, tr("Add an AI API key under AI translation in settings first"), Toast.LENGTH_LONG).show()
            return
        }
        val high = (max.toIntOrNull() ?: 24).coerceIn(1, 50)
        val low = (min.toIntOrNull() ?: 12).coerceIn(1, high)
        val liked = if (!favorites) emptySet() else
            app.playlists.playlists.value.firstOrNull { it.id == PlaylistStore.FAVORITES_ID }?.songIds.orEmpty().toSet()
        busy = true
        scope.launch {
            val result = runCatching {
                if (!stream) {
                    val (first, rest) = pool.partition { it.id in liked }
                    AiPlaylist.pick(cfg, "playlist", request, first + rest, first.size, plays, low, high)
                } else coroutineScope {
                    val artists = pool.filter { it.id in liked }.map { it.artist }.distinct().take(8)
                    val full = if (artists.isEmpty()) request else "$request Favorite artists: ${artists.joinToString()}."
                    val gate = Semaphore(4)
                    AiPlaylist.suggest(cfg, "playlist", full, high).map { query ->
                        async {
                            gate.withPermit {
                                try {
                                    app.yt.search(query, YtFilter.SONGS).rows.filterIsInstance<YtResult.Track>().firstOrNull()?.song
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    null
                                }
                            }
                        }
                    }.awaitAll().filterNotNull().distinctBy { it.id }
                        .ifEmpty { throw IOException("No songs found on YouTube Music") }
                }
            }
            busy = false
            result.onSuccess { songs ->
                val title = name.trim().ifEmpty { "AI: " + (feel.ifBlank { (moods + activities).joinToString() }).take(40) }
                onResult(title, songs)
            }.onFailure {
                if (it !is CancellationException) Toast.makeText(context, tr("Couldn't get songs from the AI") + ": " + it.message.orEmpty().take(100), Toast.LENGTH_LONG).show()
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = !busy, onClick = onDismiss) { Icon(Icons.Rounded.Close, tr("Cancel")) }
                    Text("AI Playlist Lab", style = MaterialTheme.typography.headlineSmall)
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Part("Source") {
                        Chips(listOf("Local", "Streaming"), { (it == "Streaming") == stream }) { stream = it == "Streaming" }
                    }
                    Part("Intent") {
                        Field(name, "Playlist name (optional)") { name = it.take(60) }
                        Field(feel, "What should this playlist feel like?", lines = 3) { feel = it.take(200) }
                    }
                    Part("Mood") { Chips(MOODS, { it in moods }) { moods = if (it in moods) moods - it else moods + it } }
                    Part("Activity") { Chips(ACTIVITIES, { it in activities }) { activities = if (it in activities) activities - it else activities + it } }
                    Part("Era") { Chips(ERAS, { it == era }) { era = it } }
                    val levels = listOf("1", "2", "3", "4", "5")
                    Part("Energy") { Chips(levels, { it == "$energy" }) { energy = it.toInt() } }
                    Part("Discovery") { Chips(levels, { it == "$discovery" }) { discovery = it.toInt() } }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Field(min, "Min songs", Modifier.weight(1f)) { min = it.filter(Char::isDigit).take(2) }
                        Field(max, "Max songs", Modifier.weight(1f)) { max = it.filter(Char::isDigit).take(2) }
                    }
                    Part("Filters") {
                        Field(genres, "Prioritize genres (optional)") { genres = it.take(80) }
                        Field(avoid, "Avoid genres (optional)") { avoid = it.take(80) }
                        Field(language, "Preferred language (optional)") { language = it.take(40) }
                        Toggle("Prioritize favorites", favorites) { favorites = it }
                        Toggle("Avoid explicit lyrics", clean) { clean = it }
                    }
                    Part("Prompt preview") { Text(request, style = MaterialTheme.typography.bodySmall) }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    FilledTonalButton(enabled = !busy, onClick = {
                        name = ""; feel = ""; moods = emptySet(); activities = emptySet(); era = "Any era"
                        energy = 3; discovery = 3; min = "12"; max = "24"
                        genres = ""; avoid = ""; language = ""; favorites = true; clean = false
                    }) { Text(tr("Reset")) }
                    Button(
                        enabled = !busy && (feel.isNotBlank() || moods.isNotEmpty() || activities.isNotEmpty()),
                        onClick = { generate() },
                    ) { Text(tr("Generate")) }
                }
            }
        }
    }
}

@Composable
private fun Part(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr(title), style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<String>, selected: (String) -> Boolean, onClick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(selected = selected(it), onClick = { onClick(it) }, label = { Text(tr(it)) }) }
    }
}

@Composable
private fun Field(value: String, label: String, modifier: Modifier = Modifier.fillMaxWidth(), lines: Int = 1, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, modifier, label = { Text(tr(label)) }, singleLine = lines == 1, minLines = lines)
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(tr(label), Modifier.weight(1f))
        Switch(on, onChange)
    }
}
