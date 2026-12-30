package com.dre698.yuki.player.ui.components

import android.widget.Toast
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.lyrics.LyricLine
import com.dre698.yuki.player.lyrics.Lyrics
import com.dre698.yuki.player.lyrics.syncUnits
import com.dre698.yuki.player.lyrics.withTaps
import com.dre698.yuki.player.yuki

/** Full screen tap-to-sync: pick a line, then tap as each word is sung. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsWordSync(song: Song, lyrics: Lyrics, onClose: () -> Unit) {
    val context = LocalContext.current
    val app = context.yuki
    val lines = remember { mutableStateListOf<LyricLine>().apply { addAll(lyrics.lines) } }
    var selected by remember { mutableStateOf<Int?>(null) }
    var changed by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val back: () -> Unit = {
        when {
            selected != null -> selected = null
            changed -> confirmDiscard = true
            else -> onClose()
        }
    }

    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text(tr("Sync per word")) },
                    navigationIcon = {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = back) {
                            Icon(if (selected == null) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack, tr("Cancel"))
                        }
                    },
                    actions = {
                        if (selected == null) {
                            Button(
                                shapes = ButtonDefaults.shapes(),
                                enabled = changed,
                                modifier = Modifier.padding(horizontal = 8.dp),
                                onClick = {
                                    app.lyrics.saveEdited(song, lines.toList(), true) { ok ->
                                        Toast.makeText(context, if (ok) tr("Lyrics saved") else tr("Could not save the lyrics"), Toast.LENGTH_SHORT).show()
                                        if (ok) onClose()
                                    }
                                },
                            ) { Text(tr("Save")) }
                        }
                    },
                )
            },
        ) { padding ->
            val index = selected
            if (index == null) {
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    state = listState,
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(lines) { i, line ->
                        if (line.text.isEmpty()) return@itemsIndexed
                        Surface(
                            onClick = { selected = i },
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(line.text, Modifier.weight(1f))
                                if (line.words != null) {
                                    Icon(Icons.Rounded.Check, tr("Has word timing"), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            } else {
                TapLine(song, lines[index], Modifier.padding(padding)) { result ->
                    lines[index] = result
                    changed = true
                    selected = null
                }
            }
        }
    }
    if (confirmDiscard) {
        PredictiveAlertDialog(
            onDismiss = { confirmDiscard = false },
            title = tr("Discard changes?"),
            confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onClose) { Text(tr("Discard")) } },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmDiscard = false }) { Text(tr("Cancel")) } },
        ) {
            Text(tr("Your lyric edits have not been saved."))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TapLine(song: Song, line: LyricLine, modifier: Modifier, onUse: (LyricLine) -> Unit) {
    val app = LocalContext.current.yuki
    val current by app.controller.currentSong.collectAsStateWithLifecycle()
    val offset by app.lyrics.offsetMs.collectAsStateWithLifecycle()
    val sync by app.settings.lyricsSyncMs.flow.collectAsStateWithLifecycle()
    val live = current?.id == song.id
    val units = remember { line.syncUnits() }
    val taps = remember { mutableStateListOf<Long>() }
    var speed by remember { mutableStateOf(0.75f) }
    var now by remember { mutableLongStateOf(0L) }
    val done = taps.size > units.size
    val scheme = MaterialTheme.colorScheme

    fun playFrom(time: Long) {
        app.controller.seekTo((time - offset - sync).coerceAtLeast(0L))
        if (!app.controller.isPlaying.value) app.controller.togglePlay()
    }
    fun restart() {
        taps.clear()
        // Two seconds of lead-in to get ready.
        playFrom(line.time - 2000)
    }

    DisposableEffect(Unit) {
        val previous = app.controller.speed.value
        onDispose { app.controller.setSpeed(previous) }
    }
    LaunchedEffect(speed) { app.controller.setSpeed(speed) }
    LaunchedEffect(Unit) { if (live) restart() }
    LaunchedEffect(Unit) {
        while (true) withFrameMillis { now = app.controller.livePosition() + offset + sync }
    }

    val tap by rememberUpdatedState {
        if (live && taps.size <= units.size) {
            taps.add(app.controller.livePosition() + offset + sync)
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ChoiceGroup(listOf(0.5f to "0.5×", 0.75f to "0.75×", 1f to "1×"), speed) { speed = it }
        // While tapping the next word is lit; afterwards the words light up with the song.
        val text = buildAnnotatedString {
            append(line.text)
            units.forEachIndexed { i, (from, to) ->
                val style = when {
                    done && now >= taps[i] && now < taps[i + 1] -> SpanStyle(color = scheme.onPrimary, background = scheme.primary)
                    !done && i == taps.size -> SpanStyle(color = scheme.onPrimary, background = scheme.primary)
                    !done && i < taps.size -> SpanStyle(color = scheme.primary)
                    else -> SpanStyle(color = scheme.onSurfaceVariant)
                }
                addStyle(style, from, to)
            }
        }
        Text(text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = if (done || !live) scheme.surfaceContainerHigh else scheme.primaryContainer,
            // Timed on touch down; a click would only fire when the finger lifts.
            modifier = Modifier.fillMaxWidth().height(220.dp).pointerInput(Unit) { detectTapGestures(onPress = { tap() }) },
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(16.dp)) {
                Text(
                    when {
                        !live -> tr("Play this song to sync it")
                        done -> tr("Line done")
                        taps.size < units.size -> "TAP: " + line.text.substring(units[taps.size].first, units[taps.size].second)
                        else -> tr("Tap when the line ends")
                    },
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), enabled = live, onClick = { restart() }, modifier = Modifier.weight(1f)) {
                Text(tr("Redo"))
            }
            FilledTonalButton(shapes = ButtonDefaults.shapes(), enabled = live && done, onClick = { playFrom(taps[0] - 1000) }, modifier = Modifier.weight(1f)) {
                Text(tr("Preview"))
            }
            Button(shapes = ButtonDefaults.shapes(), enabled = done, onClick = { onUse(line.withTaps(units, taps.toList())) }, modifier = Modifier.weight(1f)) {
                Text(tr("Apply"))
            }
        }
    }
}
