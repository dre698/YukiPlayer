package com.dre698.yuki.player.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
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
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import com.dre698.yuki.player.MainActivity

/** Minimal 2x2 square: cover and play / pause on top, previous and next below. */
class GridWidget2x2 : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        WidgetStore.refresh(context)
        provideContent {
            val state by WidgetStore.state.collectAsState()
            state?.let { Content(it) }
        }
    }
}

class GridWidget2x2Receiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GridWidget2x2()
}

@Composable
private fun Content(state: WidgetState) {
    val colors = state.colors
    val itemCornerRadius = 16.dp

    val size = LocalSize.current
    val minSide = min(size.width, size.height)
    val iconSize = (minSide.value * 0.14f).dp
    val playIconSize = (minSide.value * 0.16f).dp
    val artSize = (minSide.value * 0.40f).dp

    Box(
        modifier = GlanceModifier.clickable(actionStartActivity<MainActivity>()),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = GlanceModifier
                .size(minSide)
                .background(colors.surface)
                .cornerRadius(28.dp)
                .padding(16.dp),
        ) {
            Column(modifier = GlanceModifier.fillMaxSize()) {
                Row(modifier = GlanceModifier.defaultWeight().fillMaxWidth()) {
                    AlbumArtImage(
                        art = state.art,
                        colors = colors,
                        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                        placeholderBase = artSize,
                        cornerRadius = itemCornerRadius,
                    )
                    Spacer(GlanceModifier.width(6.dp))
                    PlayPauseButton(
                        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                        playing = state.playing,
                        background = colors.playPauseBackground,
                        tint = colors.playPauseIcon,
                        cornerRadius = itemCornerRadius,
                        iconSize = playIconSize,
                    )
                }
                Spacer(GlanceModifier.height(6.dp))
                Row(modifier = GlanceModifier.defaultWeight().fillMaxWidth()) {
                    PreviousButton(GlanceModifier.defaultWeight().fillMaxHeight(), colors.prevNextBackground, colors.prevNextIcon, itemCornerRadius, iconSize)
                    Spacer(GlanceModifier.width(6.dp))
                    NextButton(GlanceModifier.defaultWeight().fillMaxHeight(), colors.prevNextBackground, colors.prevNextIcon, itemCornerRadius, iconSize)
                }
            }
        }
    }
}
