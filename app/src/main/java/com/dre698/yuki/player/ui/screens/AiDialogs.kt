package com.dre698.yuki.player.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import com.dre698.yuki.player.yt.YtFilter
import com.dre698.yuki.player.yt.YtResult
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.AiPlaylist
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.lyrics.AiConfig
import com.dre698.yuki.player.ui.components.ExpressiveTextField
import com.dre698.yuki.player.ui.components.PredictiveAlertDialog
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Asks for a request in words, has the AI pick songs of [pool] for it and hands the result to [onResult].
 * [kind] names the feature in the AI usage report. Needs an API key under the AI settings.
 */
@Composable
fun AiPickDialog(
    title: String,
    hint: String,
    confirmLabel: String,
    kind: String,
    pool: List<Song>,
    keepFirst: Int,
    min: Int,
    max: Int,
    allowStream: Boolean = false,
    onDismiss: () -> Unit,
    onResult: (prompt: String, songs: List<Song>) -> Unit,
) {
    val context = LocalContext.current
    val app = context.yuki
    val scope = rememberCoroutineScope()
    val plays by app.history.plays.collectAsStateWithLifecycle()
    var prompt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var stream by remember { mutableStateOf(false) }
    PredictiveAlertDialog(
        onDismiss = { if (!busy) onDismiss() },
        title = title,
        confirmButton = {
            Button(
                shapes = ButtonDefaults.shapes(),
                enabled = prompt.isNotBlank() && !busy,
                onClick = {
                    val cfg = AiConfig.forFeatures(app.settings)
                    if (cfg == null) {
                        Toast.makeText(context, tr("Add an AI API key under AI translation in settings first"), Toast.LENGTH_LONG).show()
                    } else {
                        busy = true
                        val request = prompt.trim()
                        scope.launch {
                            val result = runCatching {
                                if (!stream) AiPlaylist.pick(cfg, kind, request, pool, keepFirst, plays, min, max)
                                else coroutineScope {
                                    val gate = Semaphore(4)
                                    AiPlaylist.suggest(cfg, kind, request, 25).map { query ->
                                        async {
                                            gate.withPermit {
                                                try {
                                                    app.yt.search(query, YtFilter.SONGS).rows
                                                        .filterIsInstance<YtResult.Track>().firstOrNull()?.song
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
                            result.onSuccess { onResult(request, it) }.onFailure {
                                if (it is CancellationException) return@onFailure
                                Toast.makeText(
                                    context,
                                    tr("Couldn't get songs from the AI") + ": " + it.message.orEmpty().take(100),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    }
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), enabled = !busy, onClick = onDismiss) { Text(tr("Cancel")) } },
    ) {
        Column {
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            if (allowStream) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !stream, enabled = !busy, onClick = { stream = false }, label = { Text(tr("Local")) })
                    FilterChip(selected = stream, enabled = !busy, onClick = { stream = true }, label = { Text(tr("Streaming")) })
                }
                Spacer(Modifier.height(8.dp))
            }
            ExpressiveTextField(
                value = prompt,
                onValueChange = { prompt = it.take(200) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                placeholder = { Text(tr("Describe what you want")) },
            )
            if (busy) {
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text(tr("Asking the AI…"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
