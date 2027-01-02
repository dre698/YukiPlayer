@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.TextureView
import android.os.Build
import android.view.WindowManager
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.dre698.yuki.player.yt.StreamResolver
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import com.dre698.yuki.player.data.formatTime
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.delay

/** Whether the playing video fills the screen. */
object VideoFullscreen {
    var on by mutableStateOf(false)
}

/** The picture of the playing video, drawn by the same player that plays the queue. */
@Composable
private fun VideoSurface(modifier: Modifier = Modifier) {
    val player = LocalContext.current.yuki.controller.videoPlayer ?: return
    var ratio by remember { mutableFloatStateOf(player.videoSize.ratio() ?: (16f / 9f)) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoSize.ratio()?.let { ratio = it }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    // A TextureView follows the player page as it slides and fades.
    AndroidView(
        factory = { TextureView(it).also(player::setVideoTextureView) },
        onRelease = { player.clearVideoTextureView(it) },
        modifier = modifier.aspectRatio(ratio),
    )
}

private fun VideoSize.ratio(): Float? =
    if (width > 0 && height > 0) width * pixelWidthHeightRatio / height else null

/** Takes the cover's place on the player page. */
@Composable
internal fun VideoCover(corner: Dp) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(corner)).background(Color.Black), contentAlignment = Alignment.Center) {
            // Only one surface at a time: the full screen one takes over.
            if (!VideoFullscreen.on) VideoSurface()
            QualityButton(Modifier.align(Alignment.TopEnd).padding(8.dp))
            FilledTonalIconButton(
                shapes = IconButtonDefaults.shapes(),
                onClick = { VideoFullscreen.on = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
            ) { Icon(Icons.Rounded.Fullscreen, tr("Full screen")) }
        }
    }
}

@Composable
private fun QualityButton(modifier: Modifier = Modifier, onMenu: (Boolean) -> Unit = {}) {
    val controller = LocalContext.current.yuki.controller
    val song by controller.currentSong.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    fun show(value: Boolean) {
        open = value
        onMenu(value)
    }
    Box(modifier) {
        FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = { show(true) }) {
            Icon(Icons.Rounded.HighQuality, tr("Quality"))
        }
        DropdownMenu(expanded = open, onDismissRequest = { show(false) }) {
            val heights = StreamResolver.videoHeights[song?.videoId.orEmpty()].orEmpty()
            val current = heights.firstOrNull { it <= StreamResolver.videoMaxHeight }
            if (heights.isEmpty()) DropdownMenuItem(text = { Text(tr("No other quality")) }, onClick = { show(false) })
            heights.forEach { height ->
                DropdownMenuItem(
                    text = { Text("${height}p") },
                    trailingIcon = { if (height == current) Icon(Icons.Rounded.Check, null) },
                    onClick = {
                        show(false)
                        if (height != current) controller.setVideoQuality(height)
                    },
                )
            }
        }
    }
}

/** Shows the status and navigation bars of the dialog's window only along with the video controls. */
@Composable
private fun SystemBars(visible: Boolean) {
    val view = LocalView.current
    LaunchedEffect(view, visible) {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            if (Build.VERSION.SDK_INT >= 28) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            WindowCompat.getInsetsController(window, view).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                // White icons: they sit on the black video page.
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
                val bars = WindowInsetsCompat.Type.systemBars()
                if (visible) show(bars) else hide(bars)
            }
        }
    }
}

@Composable
fun VideoPlayerHost() {
    if (!VideoFullscreen.on) return
    var context: Context? = LocalContext.current
    while (context is ContextWrapper && context !is Activity) context = context.baseContext
    val activity = context as? Activity
    DisposableEffect(Unit) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    Dialog(
        onDismissRequest = { VideoFullscreen.on = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        FullscreenVideo(onClose = { VideoFullscreen.on = false }) {
            activity?.let {
                it.requestedOrientation =
                    if (it.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }
}

@Composable
private fun FullscreenVideo(onClose: () -> Unit, onRotate: () -> Unit) {
    val controller = LocalContext.current.yuki.controller
    val song by controller.currentSong.collectAsStateWithLifecycle()
    val playing by controller.isPlaying.collectAsStateWithLifecycle()
    val position by controller.positionMs.collectAsStateWithLifecycle()
    val duration by controller.durationMs.collectAsStateWithLifecycle()
    var dragging by remember { mutableStateOf<Float?>(null) }
    var controls by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }

    // The queue moved on to a plain song: back to the player page.
    val broken by StreamResolver.videoBroken.collectAsStateWithLifecycle()
    LaunchedEffect(song, broken) { if (song?.isVideo != true || song?.videoId in broken) onClose() }
    LaunchedEffect(controls, playing, dragging, menu) {
        if (controls && playing && dragging == null && !menu) {
            delay(3_500)
            controls = false
        }
    }

    SystemBars(controls)
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, indication = null) { controls = !controls },
        contentAlignment = Alignment.Center,
    ) {
        VideoSurface()
        if (controls) {
            Box(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)) {
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = onClose) {
                        Icon(Icons.Rounded.Close, tr("Close"))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(song?.title.orEmpty(), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song?.artist.orEmpty(), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    QualityButton(onMenu = { menu = it })
                    FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = onRotate) {
                        Icon(Icons.Rounded.ScreenRotation, tr("Rotate"))
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledIconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = { controller.togglePlay() },
                        modifier = Modifier.size(52.dp),
                    ) {
                        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, tr(if (playing) "Pause" else "Play"))
                    }
                    Text(formatTime(position), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = dragging ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                        onValueChange = { dragging = it },
                        onValueChangeFinished = {
                            dragging?.let { controller.seekTo((it * duration).toLong()) }
                            dragging = null
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(formatTime(duration), color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
