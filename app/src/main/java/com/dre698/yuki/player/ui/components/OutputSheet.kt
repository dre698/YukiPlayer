package com.dre698.yuki.player.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.dre698.yuki.player.playback.PhoneLink
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.playback.StreamServer

/** Casting: turns the server on and picks which device plays the sound. */
@Composable
fun OutputSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val info by StreamServer.info.collectAsStateWithLifecycle()
    val remote by StreamServer.remote.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val toggle: () -> Unit = {
        if (info != null) StreamServer.stop()
        else if (!StreamServer.start()) Toast.makeText(context, tr("Connect to Wi-Fi first"), Toast.LENGTH_SHORT).show()
    }

    val receiving by PhoneLink.receiving.collectAsStateWithLifecycle()
    val joined by PhoneLink.joined.collectAsStateWithLifecycle()
    val phones by PhoneLink.phones.collectAsStateWithLifecycle()
    // Android 17 asks before an app may talk to the local network; search again once it is allowed.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            PhoneLink.stopDiscovery(context)
            PhoneLink.startDiscovery(context)
        }
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 37) permission.launch("android.permission.ACCESS_LOCAL_NETWORK")
    }
    DisposableEffect(Unit) {
        PhoneLink.startDiscovery(context)
        onDispose { PhoneLink.stopDiscovery(context) }
    }

    PredictiveBottomSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp)) {
            Surface(
                color = if (info != null) colors.primaryContainer else colors.surfaceContainerHighest,
                contentColor = if (info != null) colors.onPrimaryContainer else colors.onSurface,
                shape = RoundedCornerShape(32.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (info != null) Icons.Rounded.CastConnected else Icons.Rounded.Cast, null, Modifier.size(32.dp))
                        Text(
                            tr("Cast"),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                        )
                        ExpressiveSwitch(info != null) { toggle() }
                    }
                    val server = info
                    if (server == null) {
                        Text(tr("Play on any browser on the same Wi-Fi"), modifier = Modifier.padding(top = 8.dp))
                    } else {
                        Text(
                            tr("Open this address in a browser, then enter the PIN"),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Text(server.url, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            FilledTonalIconButton(onClick = {
                                context.getSystemService(ClipboardManager::class.java)
                                    .setPrimaryClip(ClipData.newPlainText("Yuki Player", server.url))
                            }) { Icon(Icons.Rounded.ContentCopy, tr("Copy address")) }
                        }
                        Text("PIN ${server.pin}", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(Modifier.padding(horizontal = 12.dp).padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(tr("Receive from other phones"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        joined?.let { "${tr("Playing from")} $it" } ?: tr("Lets Yuki Player on the same Wi-Fi play through this phone"),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                ExpressiveSwitch(receiving) { on ->
                    if (on) PhoneLink.startReceiving(context) else PhoneLink.stopReceiving(context)
                }
            }

            if (phones.isNotEmpty()) {
                Text(
                    tr("Nearby phones"),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primary,
                    modifier = Modifier.padding(start = 12.dp, top = 20.dp, bottom = 8.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    phones.forEachIndexed { i, phone ->
                        Target(Icons.Rounded.Smartphone, phone.name, false, i, phones.size) {
                            if (info == null) toggle()
                            StreamServer.info.value?.let { server ->
                                PhoneLink.invite(phone, server.pin) {
                                    Toast.makeText(context, tr("Couldn't reach that phone"), Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                }
            }

            Text(
                tr("Play on"),
                style = MaterialTheme.typography.titleMedium,
                color = colors.primary,
                modifier = Modifier.padding(start = 12.dp, top = 20.dp, bottom = 8.dp),
            )
            val count = remote.devices.size + 1
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Target(Icons.Rounded.PhoneAndroid, tr("This phone"), remote.output == null, 0, count) { StreamServer.select(null) }
                remote.devices.forEachIndexed { i, device ->
                    val mobile = listOf("Android", "iPhone", "iPad").any { device.name.startsWith(it) }
                    Target(
                        if (mobile) Icons.Rounded.Smartphone else Icons.Rounded.Computer,
                        device.name, remote.output == device.id, i + 1, count,
                    ) { StreamServer.select(device.id) }
                }
            }
            if (remote.output != null) {
                Spacer(Modifier.height(16.dp))
                Text(tr("Volume"), modifier = Modifier.padding(horizontal = 12.dp))
                Slider(remote.volume, onValueChange = StreamServer::setVolume, modifier = Modifier.padding(horizontal = 12.dp))
            }
        }
    }
}

/** One row of the connected device list: round outer corners, small inner ones, a pill when selected. */
@Composable
private fun Target(icon: ImageVector, name: String, selected: Boolean, index: Int, count: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val top = if (selected || index == 0) 28.dp else 6.dp
    val bottom = if (selected || index == count - 1) 28.dp else 6.dp
    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    Surface(
        color = if (selected) colors.primary else colors.surfaceContainerHighest,
        contentColor = if (selected) colors.onPrimary else colors.onSurface,
        shape = shape,
        modifier = Modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null) }
            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            if (selected) Icon(Icons.Rounded.CheckCircle, null)
        }
    }
}
