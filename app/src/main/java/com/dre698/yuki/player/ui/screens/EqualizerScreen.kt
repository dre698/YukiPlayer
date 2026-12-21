@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.screens

import com.dre698.yuki.player.ui.components.MoodChip
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yuki
import com.dre698.yuki.player.playback.eq.EqLayout
import com.dre698.yuki.player.playback.eq.EqPreset
import com.dre698.yuki.player.playback.eq.EqStore
import com.dre698.yuki.player.playback.eq.responseDb
import com.dre698.yuki.player.ui.components.ChoiceGroup
import com.dre698.yuki.player.ui.components.CollapsingPage
import com.dre698.yuki.player.ui.components.ExpressiveSwitch
import com.dre698.yuki.player.ui.components.ExpressiveTextField
import com.dre698.yuki.player.ui.components.PredictiveAlertDialog
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt

private const val VIEW_SLIDERS = "sliders"
private const val VIEW_GRAPH = "graph"
private const val VIEW_HYBRID = "hybrid"

/** The seven-band equalizer: on/off, presets (built in and your own), and sliders, a graph or both. */
@Composable
fun EqualizerScreen(bottomPadding: Dp, onBack: () -> Unit) {
    val settings = LocalContext.current.yuki.settings
    val enabled by settings.eqEnabled.flow.collectAsStateWithLifecycle()
    val bandsRaw by settings.eqBands.flow.collectAsStateWithLifecycle()
    val customRaw by settings.eqCustomPresets.flow.collectAsStateWithLifecycle()
    val viewMode by settings.eqViewMode.flow.collectAsStateWithLifecycle()
    val bands = remember(bandsRaw) { EqStore.parseBands(bandsRaw) }
    val custom = remember(customRaw) { EqStore.parseCustom(customRaw) }

    // Read fresh from the setting, not from a captured list: a drag sends several changes per frame.
    val setBand: (Int, Float) -> Unit = { index, value ->
        val snapped = ((value / EqLayout.STEP_DB).roundToInt() * EqLayout.STEP_DB)
            .coerceIn(-EqLayout.RANGE_DB, EqLayout.RANGE_DB)
        val now = EqStore.parseBands(settings.eqBands.flow.value)
        if (abs(now[index] - snapped) > 0.001f) {
            settings.eqBands.set(EqStore.encodeBands(now.toMutableList().also { it[index] = snapped }))
        }
    }
    val applyBands: (List<Float>) -> Unit = { settings.eqBands.set(EqStore.encodeBands(it)) }

    val builtin = EqPreset.entries.firstOrNull { EqStore.sameBands(it.bands, bands) }
    val customName = if (builtin == null) custom.entries.firstOrNull { EqStore.sameBands(it.value, bands) }?.key else null
    val unsaved = builtin == null && customName == null

    var saveDialog by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }

    CollapsingPage(tr("Equalizer"), onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottomPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Power
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                onClick = { settings.eqEnabled.set(!enabled) },
            ) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.GraphicEq, null)
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text(tr("Equalizer"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text(
                            tr(if (enabled) "Equalizer is on" else "Equalizer is off"),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ExpressiveSwitch(enabled) { settings.eqEnabled.set(it) }
                }
            }

            // Presets
            Text(
                tr("Presets"),
                modifier = Modifier.padding(start = 28.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (unsaved) {
                    item(key = "custom_now") { MoodChip(tr("Custom"), selected = true, onClick = {}) }
                }
                items(custom.keys.toList(), key = { "c_$it" }) { name ->
                    MoodChip(name, selected = name == customName) { applyBands(custom.getValue(name)) }
                }
                items(EqPreset.entries, key = { it.name }) { preset ->
                    MoodChip(tr(preset.title), selected = preset == builtin) { applyBands(preset.bands) }
                }
            }

            // View mode
            Column(Modifier.padding(horizontal = 16.dp)) {
                ChoiceGroup(
                    listOf(VIEW_SLIDERS to tr("Sliders"), VIEW_GRAPH to tr("Graph"), VIEW_HYBRID to tr("Hybrid")),
                    viewMode,
                ) { settings.eqViewMode.set(it) }
            }

            // Bands
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().alpha(if (enabled) 1f else 0.5f),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 16.dp)) {
                    when (viewMode) {
                        VIEW_GRAPH -> {
                            ResponseGraph(bands, interactive = true, height = 260.dp, onChange = setBand)
                            Text(
                                tr("Drag the bands to shape the sound"),
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        VIEW_SLIDERS -> BandSliders(bands, 240.dp, setBand)
                        else -> {
                            ResponseGraph(bands, interactive = false, height = 150.dp, onChange = setBand)
                            Spacer(Modifier.height(12.dp))
                            BandSliders(bands, 190.dp, setBand)
                        }
                    }
                }
            }

            // Actions
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (unsaved) {
                    FilledTonalButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { nameInput = ""; saveDialog = true },
                    ) {
                        Icon(Icons.Rounded.Save, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Save preset"))
                    }
                }
                if (customName != null) {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { nameInput = customName; renameDialog = true }) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Rename"))
                    }
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { settings.eqCustomPresets.set(EqStore.encodeCustom(custom - customName)) },
                    ) {
                        Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Delete"))
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    enabled = !EqStore.sameBands(bands, EqStore.FLAT_BANDS),
                    onClick = { applyBands(EqStore.FLAT_BANDS) },
                ) {
                    Icon(Icons.Rounded.RestartAlt, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Reset"))
                }
            }
        }
    }

    if (saveDialog || renameDialog) {
        val renaming = renameDialog
        val close = { saveDialog = false; renameDialog = false }
        val name = nameInput.trim()
        PredictiveAlertDialog(
            onDismiss = close,
            title = tr(if (renaming) "Rename" else "Save preset"),
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    enabled = name.isNotEmpty(),
                    onClick = {
                        val next = LinkedHashMap<String, List<Float>>()
                        if (renaming && customName != null) {
                            // Keep the order of the saved presets when one is renamed.
                            custom.forEach { (k, v) -> if (k == customName) next[name] = v else if (k != name) next[k] = v }
                        } else {
                            next.putAll(custom - name)
                            next[name] = bands
                        }
                        settings.eqCustomPresets.set(EqStore.encodeCustom(next))
                        close()
                    },
                ) { Text(tr("Save")) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = close) { Text(tr("Cancel")) } },
        ) {
            ExpressiveTextField(
                value = nameInput,
                onValueChange = { nameInput = it.take(32) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(tr("Preset name")) },
            )
        }
    }
}

private fun formatDb(value: Float): String =
    if (abs(value) < 0.05f) "0" else "%+.1f".format(Locale.ROOT, value)

@Composable
private fun BandSliders(bands: List<Float>, height: Dp, onChange: (Int, Float) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        bands.forEachIndexed { index, value ->
            BandSlider(EqLayout.LABELS[index], value, height) { onChange(index, it) }
        }
    }
}

private const val SLIDER_PAD_DP = 22

private fun gainForY(y: Float, height: Float, pad: Float): Float {
    val usable = (height - 2f * pad).coerceAtLeast(1f)
    val fraction = ((y - pad) / usable).coerceIn(0f, 1f)
    return (1f - 2f * fraction) * EqLayout.RANGE_DB
}

/** A tall rounded track filled from the 0 dB line to the handle. Tap or drag to set, double tap to zero. */
@Composable
private fun BandSlider(label: String, value: Float, height: Dp, onChange: (Float) -> Unit) {
    val onChangeNow by rememberUpdatedState(onChange)
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val tick = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            formatDb(value),
            style = MaterialTheme.typography.labelSmall,
            color = if (abs(value) < 0.05f) MaterialTheme.colorScheme.onSurfaceVariant else primary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier
                .width(40.dp)
                .height(height)
                .pointerInput(Unit) {
                    val pad = SLIDER_PAD_DP.dp.toPx()
                    detectTapGestures(
                        onTap = { onChangeNow(gainForY(it.y, size.height.toFloat(), pad)) },
                        onDoubleTap = { onChangeNow(0f) },
                    )
                }
                .pointerInput(Unit) {
                    val pad = SLIDER_PAD_DP.dp.toPx()
                    detectVerticalDragGestures(
                        onDragStart = { onChangeNow(gainForY(it.y, size.height.toFloat(), pad)) },
                    ) { change, _ ->
                        change.consume()
                        onChangeNow(gainForY(change.position.y, size.height.toFloat(), pad))
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            val pad = SLIDER_PAD_DP.dp.toPx()
            val usable = (h - 2f * pad).coerceAtLeast(1f)
            val centerY = pad + usable / 2f
            val handleY = pad + usable * (1f - value / EqLayout.RANGE_DB) / 2f
            val pill = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(w / 2f))) }
            drawPath(pill, track)
            clipPath(pill) {
                drawRect(
                    primary.copy(alpha = 0.28f),
                    topLeft = Offset(0f, minOf(centerY, handleY)),
                    size = Size(w, abs(handleY - centerY)),
                )
            }
            drawLine(tick, Offset(w / 2f - 8.dp.toPx(), centerY), Offset(w / 2f + 8.dp.toPx(), centerY), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
            val handleW = w - 10.dp.toPx()
            val handleH = 8.dp.toPx()
            drawRoundRect(
                primary,
                topLeft = Offset((w - handleW) / 2f, handleY - handleH / 2f),
                size = Size(handleW, handleH),
                cornerRadius = CornerRadius(handleH / 2f),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

private const val GRAPH_PAD_TOP_DP = 14
private const val GRAPH_PAD_BOTTOM_DP = 24

/** Where [hz] sits across the graph, 0..1, on a log axis from 20 Hz to 20 kHz. */
private fun hzFraction(hz: Float): Float = log10(hz / 20f) / 3f

/** The curve the filters add up to, with a handle on each band. Interactive in Graph mode, a preview in Hybrid. */
@Composable
private fun ResponseGraph(bands: List<Float>, interactive: Boolean, height: Dp, onChange: (Int, Float) -> Unit) {
    val onChangeNow by rememberUpdatedState(onChange)
    val primary = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val zeroLine = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val labels = remember(labelStyle) { EqLayout.LABELS.map { measurer.measure(it, labelStyle) } }
    var activeBand by remember { mutableIntStateOf(-1) }

    fun nearestBand(x: Float, width: Float): Int {
        var best = 0
        var bestDistance = Float.MAX_VALUE
        EqLayout.BANDS_HZ.forEachIndexed { i, hz ->
            val d = abs(x - width * hzFraction(hz))
            if (d < bestDistance) { bestDistance = d; best = i }
        }
        return best
    }

    val gestures = if (interactive) {
        Modifier
            .pointerInput(Unit) {
                val top = GRAPH_PAD_TOP_DP.dp.toPx()
                val bottom = GRAPH_PAD_BOTTOM_DP.dp.toPx()
                detectDragGestures(
                    onDragStart = {
                        activeBand = nearestBand(it.x, size.width.toFloat())
                        onChangeNow(activeBand, gainForY(it.y, size.height.toFloat() - (bottom - top), top))
                    },
                    onDragEnd = { activeBand = -1 },
                    onDragCancel = { activeBand = -1 },
                ) { change, _ ->
                    change.consume()
                    if (activeBand >= 0) onChangeNow(activeBand, gainForY(change.position.y, size.height.toFloat() - (bottom - top), top))
                }
            }
            .pointerInput(Unit) {
                val top = GRAPH_PAD_TOP_DP.dp.toPx()
                val bottom = GRAPH_PAD_BOTTOM_DP.dp.toPx()
                detectTapGestures(
                    onTap = { onChangeNow(nearestBand(it.x, size.width.toFloat()), gainForY(it.y, size.height.toFloat() - (bottom - top), top)) },
                    onDoubleTap = { onChangeNow(nearestBand(it.x, size.width.toFloat()), 0f) },
                )
            }
    } else {
        Modifier
    }

    Canvas(Modifier.fillMaxWidth().height(height).then(gestures)) {
        val w = size.width
        val top = GRAPH_PAD_TOP_DP.dp.toPx()
        val plotH = size.height - top - GRAPH_PAD_BOTTOM_DP.dp.toPx()
        fun yFor(db: Float) = top + plotH / 2f * (1f - db / EqLayout.RANGE_DB)

        // Grid: +-12, +-6 and the 0 dB line.
        val dashed = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))
        for (db in listOf(-12f, -6f, 6f, 12f)) {
            drawLine(grid, Offset(0f, yFor(db)), Offset(w, yFor(db)), strokeWidth = 1.dp.toPx(), pathEffect = dashed)
        }
        drawLine(zeroLine, Offset(0f, yFor(0f)), Offset(w, yFor(0f)), strokeWidth = 1.5.dp.toPx())

        // The summed response, sampled across the log axis.
        val steps = 96
        val curve = Path()
        val area = Path()
        for (i in 0..steps) {
            val fraction = i / steps.toFloat()
            val hz = 20f * Math.pow(1000.0, fraction.toDouble()).toFloat()
            val db = responseDb(bands, hz).coerceIn(-EqLayout.RANGE_DB, EqLayout.RANGE_DB)
            val x = fraction * w
            val y = yFor(db)
            if (i == 0) { curve.moveTo(x, y); area.moveTo(x, yFor(0f)); area.lineTo(x, y) } else { curve.lineTo(x, y); area.lineTo(x, y) }
        }
        area.lineTo(w, yFor(0f))
        area.close()
        drawPath(area, primary.copy(alpha = 0.16f))
        drawPath(curve, primary, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))

        // Band handles and frequency labels.
        EqLayout.BANDS_HZ.forEachIndexed { i, hz ->
            val x = w * hzFraction(hz)
            val y = yFor(bands[i])
            val radius = if (i == activeBand) 11.dp.toPx() else if (interactive) 8.dp.toPx() else 5.dp.toPx()
            drawCircle(surface, radius + 2.dp.toPx(), Offset(x, y))
            drawCircle(primary, radius, Offset(x, y))
            val layout = labels[i]
            drawText(
                layout,
                topLeft = Offset(
                    (x - layout.size.width / 2f).coerceIn(0f, w - layout.size.width),
                    size.height - layout.size.height - 2.dp.toPx(),
                ),
            )
        }
    }
}
