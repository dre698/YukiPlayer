package com.dre698.yuki.player.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.lyrics.LyricLine
import com.dre698.yuki.player.lyrics.LyricWord
import com.dre698.yuki.player.lyrics.Lyrics
import com.dre698.yuki.player.lyrics.syncUnits
import java.util.Locale

private val TIME = Regex("(?:(\\d{1,3}):)?(\\d{1,5})(?:[.,](\\d{1,3}))?")

fun formatStamp(ms: Long): String = "%d:%02d.%03d".format(Locale.ROOT, ms / 60000, ms / 1000 % 60, ms % 1000)

/** "m:ss.mmm" or plain seconds; a leading + or - shifts [base]. Null when unreadable. */
private fun readTime(input: String, base: Long): Long? {
    val value = input.trim()
    val sign = when (value.firstOrNull()) {
        '+' -> 1
        '-' -> -1
        else -> 0
    }
    val match = TIME.matchEntire(if (sign == 0) value else value.drop(1)) ?: return null
    val (min, sec, frac) = match.destructured
    val ms = (min.toLongOrNull() ?: 0L) * 60000 + sec.toLong() * 1000 + frac.padEnd(3, '0').toLong()
    return if (sign == 0) ms else (base + sign * ms).coerceAtLeast(0L)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TimeField(value: String, label: String, now: (() -> Long)?, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier,
        trailingIcon = now?.let { read ->
            {
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = { onChange(formatStamp(read().coerceAtLeast(0L))) }) {
                    Icon(Icons.Rounded.MyLocation, tr("Set to current position"))
                }
            }
        },
    )
}

/** Types the start of a line; the caller moves its words along. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LineTimeDialog(time: Long, now: (() -> Long)?, onDismiss: () -> Unit, onApply: (Long) -> Unit) {
    var text by remember { mutableStateOf(formatStamp(time)) }
    val result = readTime(text, time)
    PredictiveAlertDialog(
        onDismiss = onDismiss,
        title = tr("Line time"),
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), enabled = result != null, onClick = { result?.let(onApply) }) { Text(tr("Apply")) }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(tr("Cancel")) } },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeField(text, "m:ss.mmm", now, Modifier.fillMaxWidth()) { text = it }
            Text(tr("Type a time, or +0.35 / -1.2 to shift"), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Start and end of every word of [line]. [nextTime] bounds the guess for a line without word timing. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WordTimingDialog(line: LyricLine, nextTime: Long?, now: (() -> Long)?, onDismiss: () -> Unit, onApply: (LyricLine) -> Unit) {
    val units = remember { line.syncUnits() }
    val initial = remember {
        line.words?.takeIf { it.isNotEmpty() }?.map { it.start to it.end } ?: run {
            // No word timing yet: share the line's time by word length.
            val guess = line.time + units.size * Lyrics.DEFAULT_WORD_MS
            val end = if (line.lineEnd > line.time) line.lineEnd else minOf(guess, nextTime?.takeIf { it > line.time } ?: guess)
            val total = units.sumOf { it.second - it.first }.coerceAtLeast(1)
            var done = 0
            units.map { (from, to) ->
                val start = line.time + (end - line.time) * done / total
                done += to - from
                start to line.time + (end - line.time) * done / total
            }
        }
    }
    val starts = remember { mutableStateListOf<String>().apply { addAll(initial.map { formatStamp(it.first) }) } }
    val ends = remember { mutableStateListOf<String>().apply { addAll(initial.map { formatStamp(it.second) }) } }
    val times = units.indices.map { readTime(starts[it], initial[it].first) to readTime(ends[it], initial[it].second) }
    // Every word ends after it starts, and no word starts before the one ahead of it.
    val valid = units.isNotEmpty() &&
        times.all { (s, e) -> s != null && e != null && e >= s } &&
        times.zipWithNext().all { (a, b) -> (b.first ?: 0L) >= (a.first ?: 0L) }

    PredictiveAlertDialog(
        onDismiss = onDismiss,
        title = tr("Time per word"),
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = valid,
                onClick = {
                    val words = units.mapIndexed { i, (from, to) -> LyricWord(times[i].first!!, times[i].second!!, from, to) }
                    onApply(line.copy(time = words.first().start, words = words, lineEnd = -1L))
                },
            ) { Text(tr("Apply")) }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(tr("Cancel")) } },
    ) {
        Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            units.forEachIndexed { i, (from, to) ->
                Column {
                    Text(line.text.substring(from, to), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TimeField(starts[i], tr("Start"), now, Modifier.weight(1f)) { starts[i] = it }
                        TimeField(ends[i], tr("End"), now, Modifier.weight(1f)) { ends[i] = it }
                    }
                }
            }
            if (!valid) Text(tr("Check the times"), color = MaterialTheme.colorScheme.error)
        }
    }
}
