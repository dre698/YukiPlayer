package com.dre698.yuki.player.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.media3.common.Player
import com.dre698.yuki.player.MainActivity

/** 4x2 widget with the full controls: shuffle, previous, play / pause, next and repeat. */
class ControlWidget4x2 : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        WidgetStore.refresh(context)
        provideContent {
            val state by WidgetStore.state.collectAsState()
            state?.let { Content(it) }
        }
    }
}

class ControlWidget4x2Receiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ControlWidget4x2()
}

@Composable
private fun Content(state: WidgetState) {
    val colors = state.colors
    val playButtonCornerRadius = if (state.playing) 16.dp else 20.dp
    val controlButtonCornerRadius = 16.dp

    Box(
        modifier = GlanceModifier
            .background(colors.surface)
            .cornerRadius(28.dp)
            .padding(16.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top row: cover and song info
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                AlbumArtImage(art = state.art, colors = colors, modifier = GlanceModifier.size(80.dp), size = 80.dp, cornerRadius = 16.dp)
                Spacer(GlanceModifier.width(8.dp))
                Column(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.title,
                        style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.onSurface),
                        maxLines = 2,
                    )
                    Spacer(GlanceModifier.height(2.dp))
                    Text(
                        text = state.artist,
                        style = TextStyle(fontSize = 14.sp, color = colors.artist),
                        maxLines = 1,
                    )
                }
            }

            Spacer(GlanceModifier.defaultWeight())

            // Bottom row: controls
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val button = GlanceModifier.defaultWeight().height(48.dp)

                ShuffleButton(
                    modifier = button,
                    background = if (state.shuffle) colors.onSurface else colors.prevNextBackground,
                    tint = if (state.shuffle) colors.surface else colors.prevNextIcon,
                    cornerRadius = controlButtonCornerRadius,
                )
                Spacer(GlanceModifier.width(6.dp))
                PreviousButton(button, colors.prevNextBackground, colors.prevNextIcon, controlButtonCornerRadius)
                Spacer(GlanceModifier.width(6.dp))
                PlayPauseButton(button, state.playing, colors.playPauseBackground, colors.playPauseIcon, playButtonCornerRadius)
                Spacer(GlanceModifier.width(6.dp))
                NextButton(button, colors.prevNextBackground, colors.prevNextIcon, controlButtonCornerRadius)
                Spacer(GlanceModifier.width(6.dp))
                val repeating = state.repeat != Player.REPEAT_MODE_OFF
                RepeatButton(
                    modifier = button,
                    repeat = state.repeat,
                    background = if (repeating) colors.onSurface else colors.prevNextBackground,
                    tint = if (repeating) colors.surface else colors.prevNextIcon,
                    cornerRadius = controlButtonCornerRadius,
                )
            }
        }
    }
}
