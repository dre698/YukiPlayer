@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.SurfaceView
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
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.data.formatTime
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yt.StreamResolver
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The song whose video was asked for; [VideoPlayerHost] shows it over whatever is on screen. */
object VideoRequest {
    var song by mutableStateOf<Song?>(null)
}

@Composable
fun VideoPlayerHost() {
    val song = VideoRequest.song ?: return
    var context: Context? = LocalContext.current
    while (context is ContextWrapper && context !is Activity) context = context.baseContext
    val activity = context as? Activity
    // Leaving the video also gives the screen back its normal rotation.
    DisposableEffect(Unit) {
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    Dialog(
        onDismissRequest = { VideoRequest.song = null },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        VideoPlayer(song, onClose = { VideoRequest.song = null }) {
            activity?.let {
                it.requestedOrientation =
                    if (it.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }
}

/** Plays with its own player, apart from the music queue, which is paused meanwhile. */
@Composable
private fun VideoPlayer(song: Song, onClose: () -> Unit, onRotate: () -> Unit) {
    val context = LocalContext.current
    val app = context.yuki
    val player = remember {
        ExoPlayer.Builder(context.applicationContext)
            .setAudioAttributes(
                AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).setUsage(C.USAGE_MEDIA).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var ratio by remember { mutableFloatStateOf(16f / 9f) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    var controls by remember { mutableStateOf(true) }
    var attempt by remember { mutableIntStateOf(0) }

    DisposableEffect(player) {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        })
        onDispose { player.release() }
    }
    LaunchedEffect(attempt) {
        app.controller.pause()
        failed = false
        buffering = true
        val id = song.videoId ?: return@LaunchedEffect
        runCatching { withContext(Dispatchers.IO) { StreamResolver.resolveVideo(id) } }
            .onSuccess { video ->
                val http = DefaultHttpDataSource.Factory().setUserAgent(video.userAgent).setAllowCrossProtocolRedirects(true)
                fun source(url: String) = ProgressiveMediaSource.Factory(http).createMediaSource(MediaItem.fromUri(url))
                val audio = video.audioUrl
                player.setMediaSource(
                    if (audio == null) source(video.videoUrl) else MergingMediaSource(source(video.videoUrl), source(audio)),
                )
                player.prepare()
                player.play()
            }
            .onFailure { failed = true }
    }
    LaunchedEffect(Unit) {
        while (true) {
            position = player.currentPosition
            duration = player.duration.coerceAtLeast(0L)
            delay(500)
        }
    }
    // Controls hide by themselves while the video runs.
    LaunchedEffect(controls, playing, dragging) {
        if (controls && playing && dragging == null) {
            delay(3_500)
            controls = false
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, indication = null) { controls = !controls },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { SurfaceView(it).also { view -> player.setVideoSurfaceView(view) } },
            update = { it.keepScreenOn = playing },
            modifier = Modifier.aspectRatio(ratio),
        )
        if (failed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr("Couldn't play this video"), color = Color.White, textAlign = TextAlign.Center)
                androidx.compose.material3.Button(
                    shapes = androidx.compose.material3.ButtonDefaults.shapes(),
                    onClick = { attempt++ },
                    modifier = Modifier.padding(top = 12.dp),
                ) { Text(tr("Retry")) }
            }
        } else if (buffering) {
            LoadingIndicator(Modifier.size(64.dp))
        }
        if (controls || failed) {
            Box(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)) {
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = onClose) {
                        Icon(Icons.Rounded.Close, tr("Close"))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(song.title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song.artist, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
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
                        onClick = {
                            if (player.isPlaying) player.pause() else {
                                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                                player.play()
                            }
                        },
                        modifier = Modifier.size(52.dp),
                    ) {
                        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, tr(if (playing) "Pause" else "Play"))
                    }
                    Text(formatTime(position), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = dragging ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                        onValueChange = { dragging = it },
                        onValueChangeFinished = {
                            dragging?.let {
                                position = (it * duration).toLong()
                                player.seekTo(position)
                            }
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
