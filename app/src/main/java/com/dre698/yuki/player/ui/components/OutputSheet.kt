package com.dre698.yuki.player.ui.components

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.playback.StreamServer

/** Picks which device plays the sound: this phone or a connected browser. */
@Composable
fun OutputSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val info by StreamServer.info.collectAsStateWithLifecycle()
    val remote by StreamServer.remote.collectAsStateWithLifecycle()

    PredictiveBottomSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp)) {
            Text(
                tr("Output device"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            ListItem(
                headlineContent = { Text(tr("Stream to PC")) },
                supportingContent = { Text(info?.let { "${it.url}\nPIN ${it.pin}" } ?: tr("Play on a PC browser over the same Wi-Fi")) },
                trailingContent = {
                    Switch(info != null, onCheckedChange = { on ->
                        if (!on) StreamServer.stop()
                        else if (!StreamServer.start()) Toast.makeText(context, tr("Connect to Wi-Fi first"), Toast.LENGTH_SHORT).show()
                    })
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
            Target(Icons.Rounded.PhoneAndroid, tr("This phone"), remote.output == null) { StreamServer.select(null) }
            remote.devices.forEach { device ->
                Target(Icons.Rounded.Computer, device.name, remote.output == device.id) { StreamServer.select(device.id) }
            }
            if (remote.output != null) {
                Text(tr("Volume"), modifier = Modifier.padding(horizontal = 16.dp))
                Slider(remote.volume, onValueChange = StreamServer::setVolume, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
private fun Target(icon: ImageVector, name: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(name) },
        leadingContent = { Icon(icon, null) },
        trailingContent = { RadioButton(selected, onClick = onClick) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
