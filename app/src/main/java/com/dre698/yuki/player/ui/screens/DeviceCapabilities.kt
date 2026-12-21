@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.dre698.yuki.player.ui.screens

import androidx.compose.material3.LoadingIndicator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.DeviceCapabilities
import com.dre698.yuki.player.data.DeviceCapabilitiesInfo
import com.dre698.yuki.player.data.RouteKind
import com.dre698.yuki.player.data.toReport
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.ui.components.CollapsingPage
import com.dre698.yuki.player.yuki

/** What this phone can do with audio: output, decoders, memory and storage, read from the system. */
@Composable
fun DeviceCapabilitiesScreen(bottomPadding: Dp, onBack: () -> Unit) {
    val context = LocalContext.current
    val songs by context.yuki.repo.scanned.collectAsStateWithLifecycle()
    val info by produceState<DeviceCapabilitiesInfo?>(null, songs) {
        value = DeviceCapabilities.load(context.applicationContext, songs)
    }
    CollapsingPage(tr("Device capabilities"), onBack) {
        val data = info
        if (data == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Content(data)
                Spacer(Modifier.padding(bottom = bottomPadding + 16.dp))
            }
        }
    }
}

@Composable
private fun Content(d: DeviceCapabilitiesInfo) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    fun size(bytes: Long) = if (bytes > 0) Formatter.formatFileSize(context, bytes) else "?"
    fun yesNo(on: Boolean) = if (on) tr("Supported") else tr("Not supported")

    // Header: the phone and its output rate.
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
        shape = RoundedCornerShape(28.dp),
        color = scheme.primaryContainer,
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.GraphicEq, null, Modifier.size(32.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(d.device.firstOrNull()?.second.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${d.sampleRate} Hz · ${d.framesPerBuffer} ${tr("frames")}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    Group(tr("Device")) {
        d.device.forEachIndexed { i, (k, v) ->
            InfoRow(tr(k), v, if (i == 0) Icons.Rounded.PhoneAndroid else null)
        }
        InfoRow(tr("Media3 version"), d.media3Version)
    }

    Group(tr("Audio output")) {
        InfoRow(tr("Sample rate"), "${d.sampleRate} Hz")
        InfoRow(tr("Buffer size"), "${d.framesPerBuffer} ${tr("frames")}")
        InfoRow(tr("Low latency"), yesNo(d.lowLatency))
        InfoRow(tr("Pro audio"), yesNo(d.proAudio))
        InfoRow(tr("PCM float output"), yesNo(d.pcmFloat))
    }

    Group(tr("Output routes")) {
        if (d.routes.isEmpty()) {
            InfoRow(tr("None"), "")
        } else {
            d.routes.forEach { r ->
                val (icon, label) = when (r.kind) {
                    RouteKind.BuiltIn -> Icons.Rounded.Speaker to tr("Built-in")
                    RouteKind.Bluetooth -> Icons.Rounded.Bluetooth to "Bluetooth"
                    RouteKind.Usb -> Icons.Rounded.Usb to "USB"
                    RouteKind.Wired -> Icons.Rounded.Headphones to tr("Wired")
                    RouteKind.Hdmi -> Icons.Rounded.Tv to "HDMI"
                    RouteKind.Other -> Icons.Rounded.Cable to tr("Other")
                }
                InfoRow(r.name, label, icon)
            }
        }
    }

    Group(tr("Formats"), footer = tr("Shows the decoders of the phone itself. File counts go by the file extension.")) {
        d.formats.forEach { f ->
            val parts = buildList {
                add(if (f.decoder) tr("Decoder") else tr("No decoder"))
                if (f.hardware) add(tr("Hardware"))
                if (f.offload) add(tr("Offload"))
            }
            InfoRow(f.label, parts.joinToString(" · "), trailing = if (f.songs > 0) "${f.songs} ${tr("songs")}" else null, dim = !f.decoder)
        }
    }

    Group(tr("Memory")) {
        InfoRow(tr("Free RAM"), "${size(d.availableRamBytes)} / ${size(d.totalRamBytes)}", Icons.Rounded.Memory)
        InfoRow(tr("App memory limit"), "${d.appMemoryLimitMb} MB")
        InfoRow(tr("Low RAM device"), if (d.lowRamDevice) tr("Yes") else tr("No"))
    }

    Group(tr("Storage")) {
        InfoRow(tr("Your music"), "${d.localSongs} ${tr("songs")} · ${size(d.musicBytes)}", Icons.Rounded.Storage)
        InfoRow(tr("Free space"), "${size(d.freeBytes)} / ${size(d.totalBytes)}")
    }

    var expanded by remember { mutableStateOf(false) }
    Group(tr("Installed audio decoders")) {
        InfoRow(
            "${d.decoders.size} ${tr("decoders")}",
            "",
            trailingIcon = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            onClick = { expanded = !expanded },
        )
        if (expanded) {
            d.decoders.forEach { dec ->
                InfoRow(dec.name, dec.types.joinToString { it.removePrefix("audio/") }, trailing = if (dec.hardware) "HW" else null)
            }
        }
    }

    Group("") {
        InfoRow(tr("Copy as text"), tr("A report to paste into a bug report"), Icons.Rounded.ContentCopy) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Yuki device report", d.toReport(context)))
            Toast.makeText(context, tr("Copied"), Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun Group(title: String, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    if (title.isNotEmpty()) {
        Text(
            title,
            modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
    } else {
        Spacer(Modifier.padding(top = 16.dp))
    }
    Column(
        Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(24.dp)),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
    if (footer != null) {
        Text(
            footer,
            modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One line of the screen: a title with a value (or a longer subtitle) under it, an optional icon and a count at the end. */
@Composable
private fun InfoRow(
    title: String,
    value: String,
    icon: ImageVector? = null,
    trailing: String? = null,
    trailingIcon: ImageVector? = null,
    dim: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().background(scheme.surfaceContainer).let { if (onClick != null) it.clickable(onClick = onClick) else it }) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(24.dp), tint = scheme.onSecondaryContainer)
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (dim) scheme.onSurfaceVariant else scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (value.isNotEmpty()) {
                    Text(value, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                Text(trailing, style = MaterialTheme.typography.labelLarge, color = scheme.primary, fontWeight = FontWeight.SemiBold)
            }
            if (trailingIcon != null) {
                Spacer(Modifier.width(12.dp))
                Icon(trailingIcon, null, tint = scheme.onSurfaceVariant)
            }
        }
    }
}
