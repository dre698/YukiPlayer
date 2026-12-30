package com.dre698.yuki.player.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.lyrics.LyricLine
import com.dre698.yuki.player.lyrics.Lyrics
import com.dre698.yuki.player.lyrics.shifted
import com.dre698.yuki.player.lyrics.withText
import com.dre698.yuki.player.yuki

/** Full screen editor for the text and the line timing of [lyrics]. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsEditor(song: Song, lyrics: Lyrics, onClose: () -> Unit) {
    val context = LocalContext.current
    val app = context.yuki
    val playing by app.controller.isPlaying.collectAsStateWithLifecycle()
    val current by app.controller.currentSong.collectAsStateWithLifecycle()
    val offset by app.lyrics.offsetMs.collectAsStateWithLifecycle()
    val sync by app.settings.lyricsSyncMs.flow.collectAsStateWithLifecycle()
    // Seeking and "now" only make sense while the edited song is the one playing.
    val live = current?.id == song.id
    // Both lists are fixed at open, so a reload underneath does not drop the edits.
    val lines = remember { mutableStateListOf<LyricLine>().apply { addAll(lyrics.lines) } }
    val texts = remember { mutableStateListOf<String>().apply { addAll(lyrics.lines.map { it.text }) } }
    val synced = remember { lyrics.synced }
    var changed by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var timing by remember { mutableStateOf<Int?>(null) }
    var wording by remember { mutableStateOf<Int?>(null) }
    val now: (() -> Long)? = if (live) ({ app.controller.livePosition() + offset + sync }) else null
    val close = { if (changed) confirmDiscard = true else onClose() }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize().imePadding(),
            topBar = {
                TopAppBar(
                    title = { Text(tr("Edit lyrics")) },
                    navigationIcon = { IconButton(shapes = IconButtonDefaults.shapes(), onClick = close) { Icon(Icons.Rounded.Close, tr("Cancel")) } },
                    actions = {
                        if (live) {
                            FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = { app.controller.togglePlay() }) {
                                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                            }
                        }
                        Button(
                            shapes = ButtonDefaults.shapes(),
                            enabled = changed,
                            modifier = Modifier.padding(horizontal = 8.dp),
                            onClick = {
                                // The text is applied here, once, so typing doesn't redo the word timing on every key.
                                val result = lines.mapIndexed { i, line -> line.withText(texts[i]) }.sortedBy { it.time }
                                app.lyrics.saveEdited(song, result, synced) { ok ->
                                    Toast.makeText(context, if (ok) tr("Lyrics saved") else tr("Could not save the lyrics"), Toast.LENGTH_SHORT).show()
                                    if (ok) onClose()
                                }
                            },
                        ) { Text(tr("Save")) }
                    },
                )
            },
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(lines) { i, line ->
                    // Breaks have no text to edit.
                    if (lyrics.lines[i].text.isEmpty()) return@itemsIndexed
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            OutlinedTextField(
                                value = texts[i],
                                onValueChange = { texts[i] = it; changed = true },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (synced) {
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FilledTonalButton(
                                        shapes = ButtonDefaults.shapes(),
                                        onClick = { timing = i },
                                    ) { Text(formatStamp(line.time)) }
                                    Spacer(Modifier.weight(1f))
                                    FilledTonalIconButton(
                                        shapes = IconButtonDefaults.shapes(),
                                        enabled = texts[i].isNotBlank(),
                                        onClick = {
                                            // Words follow the text as typed so far.
                                            lines[i] = lines[i].withText(texts[i])
                                            texts[i] = lines[i].text
                                            wording = i
                                        },
                                    ) { Icon(Icons.Rounded.Timer, tr("Time per word")) }
                                    FilledTonalIconButton(
                                        shapes = IconButtonDefaults.shapes(),
                                        enabled = live,
                                        onClick = {
                                            val now = app.controller.livePosition() + offset + sync
                                            lines[i] = lines[i].shifted(now - lines[i].time)
                                            changed = true
                                        },
                                    ) { Icon(Icons.Rounded.MyLocation, tr("Set to current position")) }
                                    FilledTonalIconButton(
                                        shapes = IconButtonDefaults.shapes(),
                                        enabled = live,
                                        onClick = {
                                            // A second early, to hear the line come in.
                                            app.controller.seekTo((line.time - offset - sync - 1000).coerceAtLeast(0L))
                                            if (!playing) app.controller.togglePlay()
                                        },
                                    ) { Icon(Icons.Rounded.PlayArrow, tr("Play from this line")) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    timing?.let { i ->
        LineTimeDialog(lines[i].time, now, onDismiss = { timing = null }) { time ->
            if (time != lines[i].time) {
                lines[i] = lines[i].shifted(time - lines[i].time)
                changed = true
            }
            timing = null
        }
    }
    wording?.let { i ->
        WordTimingDialog(lines[i], lines.getOrNull(i + 1)?.time, now, onDismiss = { wording = null }) { line ->
            lines[i] = line
            changed = true
            wording = null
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
