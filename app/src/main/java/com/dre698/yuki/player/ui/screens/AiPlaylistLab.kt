@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.dre698.yuki.player.ui.screens

import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.dre698.yuki.player.data.AiPlaylist
import com.dre698.yuki.player.data.PlaylistStore
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.lyrics.AiConfig
import com.dre698.yuki.player.ui.components.ChoiceGroup
import com.dre698.yuki.player.ui.components.CollapsingPage
import com.dre698.yuki.player.ui.components.ExpressiveSwitch
import com.dre698.yuki.player.ui.components.ExpressiveTextField
import com.dre698.yuki.player.ui.components.MoodChip
import com.dre698.yuki.player.ui.components.segment
import com.dre698.yuki.player.yt.YtFilter
import com.dre698.yuki.player.yt.YtResult
import com.dre698.yuki.player.yuki
import java.io.IOException
import kotlin.math.roundToInt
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
    val hidden = remember { Animatable(1f) }
    val back = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var stream by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var feel by remember { mutableStateOf("") }
    var moods by remember { mutableStateOf(emptySet<String>()) }
    var activities by remember { mutableStateOf(emptySet<String>()) }
    var era by remember { mutableStateOf("Any era") }
    var energy by remember { mutableStateOf(3) }
    var discovery by remember { mutableStateOf(3) }
    var min by remember { mutableStateOf(12) }
    var max by remember { mutableStateOf(24) }
    var genres by remember { mutableStateOf("") }
    var avoid by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("") }
    var favorites by remember { mutableStateOf(true) }
    var clean by remember { mutableStateOf(false) }
    var showPrompt by remember { mutableStateOf(false) }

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

    fun close(then: () -> Unit = onDismiss) {
        if (closing) return
        closing = true
        scope.launch {
            hidden.animateTo(1f, tween(250, easing = FastOutLinearInEasing))
            then()
        }
    }

    fun generate() {
        val cfg = AiConfig.forFeatures(app.settings)
        if (cfg == null) {
            Toast.makeText(context, tr("Add an AI API key under AI translation in settings first"), Toast.LENGTH_LONG).show()
            return
        }
        val low = min
        val high = max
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
                close { onResult(title, songs) }
            }.onFailure {
                if (it !is CancellationException) Toast.makeText(context, tr("Couldn't get songs from the AI") + ": " + it.message.orEmpty().take(100), Toast.LENGTH_LONG).show()
            }
        }
    }

    val canGenerate = !busy && (feel.isNotBlank() || moods.isNotEmpty() || activities.isNotEmpty())

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // The window's own fade and dim would fight the slide, and its bar icons need to match the page.
        val view = LocalView.current
        val lightPage = MaterialTheme.colorScheme.background.luminance() > 0.5f
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            window.setWindowAnimations(0)
            window.setDimAmount(0f)
            WindowCompat.getInsetsController(window, view).run {
                isAppearanceLightStatusBars = lightPage
                isAppearanceLightNavigationBars = lightPage
            }
        }
        LaunchedEffect(Unit) {
            // Let the page lay out first, or the start of the slide stutters.
            withFrameNanos { }
            // Fast off the mark, soft landing.
            hidden.animateTo(0f, tween(300, easing = LinearOutSlowInEasing))
        }
        // Inside the dialog, so it listens to the dialog window's back gesture.
        PredictiveBackHandler { events ->
            try {
                events.collect { if (!busy) back.snapTo(it.progress) }
                if (!busy) close()
            } catch (e: CancellationException) {
                scope.launch { back.animateTo(0f, tween(200)) }
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black, alpha = 0.4f * (1f - hidden.value) * (1f - back.value)) },
        )
        Surface(
            Modifier.fillMaxSize().graphicsLayer {
                val b = back.value
                val h = hidden.value
                scaleX = 1f - 0.1f * b
                scaleY = 1f - 0.1f * b
                translationY = h * size.height + b * 80.dp.toPx()
                val corner = 32.dp.toPx() * maxOf(b, h)
                shape = RoundedCornerShape(corner)
                clip = corner > 0f
            },
        ) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Box(Modifier.weight(1f)) {
                    CollapsingPage("AI Playlist Lab", onBack = { if (!busy) close() }) {
                        // Lazy, so opening only builds what is on screen.
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            item { ChoiceGroup(listOf(false to tr("Local"), true to tr("Streaming")), stream) { stream = it } }
                            item {
                                Part("Intent") {
                                    Tile {
                                        Field(feel, "What should this playlist feel like?", lines = 3) { feel = it.take(200) }
                                        Field(name, "Playlist name (optional)") { name = it.take(60) }
                                    }
                                }
                            }
                            item {
                                Part("Mood") {
                                    Tile { Chips(MOODS, { it in moods }) { moods = if (it in moods) moods - it else moods + it } }
                                }
                            }
                            item {
                                Part("Activity") {
                                    Tile { Chips(ACTIVITIES, { it in activities }) { activities = if (it in activities) activities - it else activities + it } }
                                }
                            }
                            item { Part("Era") { Tile { Chips(ERAS, { it == era }) { era = it } } } }
                            item {
                                Part("Fine-tune") {
                                    Level("Energy", energy, "Calm", "Intense") { energy = it }
                                    Level("Discovery", discovery, "Familiar", "Deep cuts") { discovery = it }
                                    Tile {
                                        Heading(tr("Length"), "$min–$max " + tr("songs"))
                                        RangeSlider(
                                            value = min.toFloat()..max.toFloat(),
                                            onValueChange = { min = it.start.roundToInt(); max = it.endInclusive.roundToInt() },
                                            valueRange = 1f..50f,
                                        )
                                    }
                                }
                            }
                            item {
                                Part("Filters") {
                                    Tile {
                                        Field(genres, "Prioritize genres (optional)") { genres = it.take(80) }
                                        Field(avoid, "Avoid genres (optional)") { avoid = it.take(80) }
                                        Field(language, "Preferred language (optional)") { language = it.take(40) }
                                    }
                                    Toggle("Prioritize favorites", favorites) { favorites = it }
                                    Toggle("Avoid explicit lyrics", clean) { clean = it }
                                }
                            }
                            item {
                                Column(
                                    Modifier
                                        .clip(RoundedCornerShape(24.dp))
                                        .segment()
                                        .clickable { showPrompt = !showPrompt }
                                        .animateContentSize()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(tr("Prompt preview"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                        Icon(if (showPrompt) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                                    }
                                    if (showPrompt) {
                                        Text(request, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
                if (busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(56.dp),
                        enabled = !busy,
                        onClick = {
                            name = ""; feel = ""; moods = emptySet(); activities = emptySet(); era = "Any era"
                            energy = 3; discovery = 3; min = 12; max = 24
                            genres = ""; avoid = ""; language = ""; favorites = true; clean = false
                        },
                    ) { Icon(Icons.Rounded.RestartAlt, tr("Reset")) }
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                        enabled = canGenerate,
                        onClick = { generate() },
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Generate"), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

/** A titled group of connected tiles; the group's clip rounds the outer corners. */
@Composable
private fun Part(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            tr(title),
            Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Column(Modifier.clip(RoundedCornerShape(24.dp)), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable
private fun Tile(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.segment().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun Heading(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** A 1 to 5 slider with a word for each end. */
@Composable
private fun Level(label: String, value: Int, low: String, high: String, onChange: (Int) -> Unit) {
    Tile {
        Heading(tr(label), "$value/5")
        Slider(value = value.toFloat(), onValueChange = { onChange(it.roundToInt()) }, valueRange = 1f..5f, steps = 3)
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(tr(low), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(tr(high), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<String>, selected: (String) -> Boolean, onClick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { MoodChip(tr(it), selected(it)) { onClick(it) } }
    }
}

@Composable
private fun Field(value: String, label: String, lines: Int = 1, onChange: (String) -> Unit) {
    ExpressiveTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(tr(label)) },
        singleLine = lines == 1,
        minLines = lines,
    )
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.segment().clickable { onChange(!on) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tr(label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        ExpressiveSwitch(on, onChange)
    }
}
