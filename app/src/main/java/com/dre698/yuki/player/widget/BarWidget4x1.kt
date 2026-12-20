package com.dre698.yuki.player.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.dre698.yuki.player.MainActivity

/** Compact 4x1 player bar: cover, title, artist and previous / play / next. */
class BarWidget4x1 : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        WidgetStore.refresh(context)
        provideContent {
            val state by WidgetStore.state.collectAsState()
            state?.let { Content(it) }
        }
    }
}

class BarWidget4x1Receiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BarWidget4x1()
}

@androidx.compose.runtime.Composable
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
        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.Horizontal.Start,
        ) {
            AlbumArtImage(art = state.art, colors = colors, modifier = GlanceModifier.size(44.dp), size = 44.dp, cornerRadius = 16.dp)
            Spacer(GlanceModifier.width(8.dp))
            Column(
                modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Text(
                    text = state.title,
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.onSurface),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.height(2.dp))
                Text(
                    text = state.artist,
                    style = TextStyle(fontSize = 12.sp, color = colors.artist),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            PreviousButton(GlanceModifier.size(40.dp), colors.prevNextBackground, colors.prevNextIcon, controlButtonCornerRadius)
            Spacer(GlanceModifier.width(6.dp))
            PlayPauseButton(GlanceModifier.size(40.dp), state.playing, colors.playPauseBackground, colors.playPauseIcon, playButtonCornerRadius)
            Spacer(GlanceModifier.width(6.dp))
            NextButton(GlanceModifier.size(40.dp), colors.prevNextBackground, colors.prevNextIcon, controlButtonCornerRadius)
        }
    }
}
