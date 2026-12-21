package com.dre698.yuki.player.ui.components

import androidx.compose.material3.ButtonDefaults
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.delay

private const val OFF = 0
private const val SONG_END = -1
private const val RUNNING = -2

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

private fun speedLabel(v: Float) = (if (v % 1f == 0f) v.toInt().toString() else v.toString().trimEnd('0')) + "x"

private fun clock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

/** Playback speed and sleep timer, as one sheet opened from the player's header. */
@Composable
fun PlaybackSheet(onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val controller = LocalContext.current.yuki.controller
    val speed by controller.speed.collectAsStateWithLifecycle()
    val endsAt by controller.sleepEndsAt.collectAsStateWithLifecycle()
    val afterSong by controller.sleepAfterSong.collectAsStateWithLifecycle()

    var picked by remember { mutableIntStateOf(if (afterSong) SONG_END else if (endsAt != null) RUNNING else OFF) }
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(endsAt) {
        while (endsAt != null) {
            now.longValue = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    // The timer fired or was cancelled elsewhere.
    if (picked == RUNNING && endsAt == null) picked = OFF
    if (picked == SONG_END && !afterSong) picked = OFF

    PredictiveBottomSheet(onDismiss = onDismiss) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(tr("Playback"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

            Surface(shape = RoundedCornerShape(26.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Speed, null, tint = scheme.primary)
                        Text(tr("Speed"), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(speedLabel(speed), color = scheme.primary, fontWeight = FontWeight.Bold)
                    }
                    ChoiceGroup(
                        options = SPEEDS.map { it to speedLabel(it) },
                        selected = SPEEDS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1f,
                        onSelect = controller::setSpeed,
                    )
                }
            }

            Surface(shape = RoundedCornerShape(26.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Bedtime, null, tint = scheme.primary)
                        Text(tr("Sleep timer"), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        val status = when {
                            afterSong -> tr("After this song")
                            endsAt != null -> clock(endsAt!! - now.longValue)
                            else -> null
                        }
                        if (status != null) Text(status, color = scheme.primary, fontWeight = FontWeight.Bold)
                    }
                    ChoiceGroup(
                        options = listOf(
                            OFF to tr("Off"), 15 to "15 " + tr("min"), 30 to "30 " + tr("min"),
                            45 to "45 " + tr("min"), 60 to "60 " + tr("min"), SONG_END to tr("End of song"),
                        ),
                        selected = picked,
                        perRow = 3,
                        onSelect = {
                            picked = it
                            when (it) {
                                OFF -> controller.cancelSleep()
                                SONG_END -> controller.sleepAfterCurrentSong()
                                else -> controller.sleepIn(it)
                            }
                        },
                    )
                    if (endsAt != null || afterSong) {
                        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { controller.cancelSleep(); picked = OFF }, modifier = Modifier.fillMaxWidth()) {
                            Text(tr("Cancel timer"))
                        }
                    }
                }
            }
        }
    }
}
