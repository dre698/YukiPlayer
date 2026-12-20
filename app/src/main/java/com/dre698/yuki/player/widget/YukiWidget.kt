package com.dre698.yuki.player.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.dre698.yuki.player.MainActivity
import com.dre698.yuki.player.R
import com.dre698.yuki.player.i18n.tr

// Layout breakpoints, the same as PixelPlayer's responsive widget.
private val VERY_THIN = DpSize(200.dp, 60.dp)
private val THIN = DpSize(250.dp, 80.dp)
private val ONE_BY_ONE = DpSize(110.dp, 110.dp)
private val GABE_TWO_HEIGHT = DpSize(110.dp, 200.dp)
private val SMALL = DpSize(120.dp, 100.dp)
private val MEDIUM = DpSize(250.dp, 150.dp)
private val LARGE = DpSize(300.dp, 180.dp)
private val EXTRA_LARGE = DpSize(300.dp, 220.dp)

/** Main home screen widget: one layout per size, from a single button up to cover, controls and next songs. */
class YukiWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        WidgetStore.refresh(context)
        provideContent {
            val state by WidgetStore.state.collectAsState()
            state?.let { WidgetUi(it, LocalSize.current) }
        }
    }
}

class YukiWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = YukiWidget()
}

@Composable
private fun WidgetUi(state: WidgetState, size: DpSize) {
    val colors = state.colors
    val baseModifier = GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>())
    val background = colors.surface
    val tapToOpen = tr("Tap to open")

    Box(GlanceModifier.fillMaxSize()) {
        val isOneColumn = size.width < SMALL.width
        val isSmallHeight = size.height < SMALL.height

        if (isOneColumn) {
            when {
                size.height <= ONE_BY_ONE.height -> OneByOneLayout(baseModifier, state, background, 60.dp)
                size.height <= GABE_TWO_HEIGHT.height -> GabeTwoHeightLayout(baseModifier, state, background, 60.dp)
                else -> GabeLayout(baseModifier, state, background, 360.dp)
            }
        } else if (isSmallHeight) {
            when {
                size.width < VERY_THIN.width -> SmallHorizontalLayout(baseModifier, state, background, 60.dp)
                size.width < THIN.width -> ThinLayout(baseModifier, state, background, 60.dp, tapToOpen, gap = 10.dp)
                else -> ThinLayout(baseModifier, state, background, 60.dp, tapToOpen, gap = 14.dp)
            }
        } else {
            when {
                size.width < MEDIUM.width || size.height < MEDIUM.height -> SmallLayout(baseModifier, state, background, 28.dp)
                size.width < LARGE.width || size.height < LARGE.height -> MediumLayout(baseModifier, state, background, 28.dp)
                size.width < EXTRA_LARGE.width || size.height < EXTRA_LARGE.height -> LargeLayout(baseModifier, state, background, 28.dp)
                else -> ExtraLargeLayout(baseModifier, state, background, 28.dp)
            }
        }
    }
}

@Composable
private fun ThinLayout(
    modifier: GlanceModifier,
    state: WidgetState,
    background: ColorProvider,
    cornerRadius: Dp,
    tapToOpen: String,
    gap: Dp,
) {
    val colors = state.colors
    val artSize = LocalSize.current.height - 32.dp
    Box(modifier = modifier.background(background).cornerRadius(cornerRadius).padding(16.dp)) {
        Row(
            modifier = GlanceModifier.fillMaxSize().cornerRadius(cornerRadius),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
        ) {
            AlbumArtImage(art = state.art, colors = colors, modifier = GlanceModifier.size(artSize), cornerRadius = cornerRadius)
            Spacer(GlanceModifier.width(gap))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(text = state.title, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.onSurface), maxLines = 1)
                if (state.artist.isNotEmpty() && state.artist != tapToOpen) {
                    Text(text = state.artist, style = TextStyle(fontSize = 14.sp, color = colors.onSurface), maxLines = 1)
                }
            }
            Spacer(GlanceModifier.width(8.dp))
            PlayPauseButtonGlance(
                modifier = GlanceModifier.defaultWeight().size(48.dp, 48.dp).fillMaxHeight(),
                playing = state.playing,
                background = colors.primaryContainer,
                tint = colors.onPrimaryContainer,
                iconSize = 26.dp,
                cornerRadius = 10.dp,
            )
            Spacer(GlanceModifier.width(10.dp))
            NextButtonGlance(
                modifier = GlanceModifier.defaultWeight().size(48.dp, 48.dp).fillMaxHeight(),
                background = colors.secondaryContainer,
                tint = colors.onSecondaryContainer,
                iconSize = 26.dp,
                cornerRadius = 10.dp,
            )
        }
    }
}

@Composable
private fun GabeTwoHeightLayout(modifier: GlanceModifier, state: WidgetState, background: ColorProvider, cornerRadius: Dp) {
    val colors = state.colors
    Box(modifier = modifier.background(background).cornerRadius(cornerRadius).padding(16.dp)) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            AlbumArtImage(art = state.art, colors = colors, modifier = GlanceModifier.defaultWeight().height(48.dp), cornerRadius = 64.dp)
            Spacer(GlanceModifier.height(14.dp))
            Column(modifier = GlanceModifier.defaultWeight().cornerRadius(cornerRadius)) {
                PlayPauseButtonGlance(
                    modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
                    playing = state.playing,
                    background = colors.primaryContainer,
                    tint = colors.onPrimaryContainer,
                    iconSize = 26.dp,
                    cornerRadius = 10.dp,
                )
                Spacer(GlanceModifier.height(10.dp))
                NextButtonGlance(
                    modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
                    background = colors.secondaryContainer,
                    tint = colors.onSecondaryContainer,
                    iconSize = 26.dp,
                    cornerRadius = 10.dp,
                )
            }
        }
    }
}

@Composable
private fun GabeLayout(modifier: GlanceModifier, state: WidgetState, background: ColorProvider, cornerRadius: Dp) {
    val colors = state.colors
    Box(modifier = modifier.background(background).cornerRadius(cornerRadius).padding(16.dp)) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            AlbumArtImage(art = state.art, colors = colors, modifier = GlanceModifier.defaultWeight().fillMaxWidth().height(48.dp), cornerRadius = 64.dp)
            Spacer(GlanceModifier.height(14.dp))
            Column(modifier = GlanceModifier.defaultWeight().cornerRadius(cornerRadius)) {
                PreviousButtonGlance(
                    modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
                    background = colors.secondaryContainer,
                    tint = colors.onSecondaryContainer,
                    iconSize = 26.dp,
                    cornerRadius = 10.dp,
                )
                Spacer(GlanceModifier.height(10.dp))
                PlayPauseButtonGlance(
                    modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
                    playing = state.playing,
                    background = colors.primaryContainer,
                    tint = colors.onPrimaryContainer,
                    iconSize = 26.dp,
                    cornerRadius = 10.dp,
                )
                Spacer(GlanceModifier.height(10.dp))
                NextButtonGlance(
                    modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
                    background = colors.secondaryContainer,
                    tint = colors.onSecondaryContainer,
                    iconSize = 26.dp,
                    cornerRadius = 10.dp,
                )
            }
        }
    }
}

@Composable
private fun OneByOneLayout(modifier: GlanceModifier, state: WidgetState, background: ColorProvider, cornerRadius: Dp) {
    val colors = state.colors
    Box(
        modifier = modifier.background(background).cornerRadius(cornerRadius).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        PlayPauseButtonGlance(
            modifier = GlanceModifier.fillMaxSize(),
            playing = state.playing,
            background = colors.primaryContainer,
            tint = colors.onPrimaryContainer,
            iconSize = 36.dp,
            cornerRadius = 30.dp,
        )
    }
}

@Composable
private fun SmallHorizontalLayout(modifier: GlanceModifier, state: WidgetState, background: ColorProvider, cornerRadius: Dp) {
    val colors = state.colors
    Box(modifier = modifier.background(background).cornerRadius(cornerRadius).padding(16.dp)) {
        Row(
            modifier = GlanceModifier.fillMaxSize().cornerRadius(cornerRadius),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
        ) {
            AlbumArtImage(art = state.art, colors = colors, modifier = GlanceModifier.padding(vertical = 6.dp), size = 58.dp, cornerRadius = 64.dp)
            Spacer(GlanceModifier.width(14.dp))
            PlayPauseButtonGlance(
                modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                playing = state.playing,
                background = colors.primaryContainer,
                tint = colors.onPrimaryContainer,
                iconSize = 26.dp,
                cornerRadius = 10.dp,
            )
        }
    }
}

@Composable
private fun SmallLayout(modifier: GlanceModifier, state: WidgetState, background: ColorProvider, cornerRadius: Dp) {
    val colors = state.colors
    val buttonCornerRadius = 16.dp
    val playButtonCornerRadius = if (state.playing) 12.dp else 60.dp
    Box(modifier = modifier.background(background).cornerRadius(cornerRadius).padding(12.dp)) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.Top,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
                verticalAlignment = Alignment.Vertical.Top,
                horizontalAlignment = Alignment.Start,
            ) {
                AlbumArtImage(art = state.art, colors = colors, modifier = GlanceModifier.defaultWeight(), cornerRadius = 64.dp)
            }
            Spacer(GlanceModifier.height(8.dp))
            PlayPauseButtonGlance(
                modifier = GlanceModifier.defaultWeight().fillMaxWidth().height(50.dp),
                playing = state.playing,
                background = colors.primaryContainer,
                tint = colors.onPrimaryContainer,
                iconSize = 26.dp,
                cornerRadius = playButtonCornerRadius,
            )
            Spacer(GlanceModifier.height(8.dp))
            Row(
                modifier = GlanceModifier.defaultWeight().fillMaxWidth().height(50.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PreviousButtonGlance(
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                    background = colors.secondaryContainer,
                    tint = colors.onSecondaryContainer,
                    iconSize = 26.dp,
                    cornerRadius = buttonCornerRadius,
                )
                Spacer(GlanceModifier.width(8.dp))
                NextButtonGlance(
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                    background = colors.secondaryContainer,
                    tint = colors.onSecondaryContainer,
                    iconSize = 26.dp,
                    cornerRadius = buttonCornerRadius,
                )
            }
        }
    }
}

/** Previous / play / next in a row, shared by the medium and large layouts. */
@Composable
private fun androidx.glance.layout.RowScope.TransportRow(state: WidgetState, playIconSize: Dp = 24.dp, sideIconSize: Dp = 24.dp, gap: Dp = 8.dp) {
    val colors = state.colors
    val playButtonCornerRadius = if (state.playing) 14.dp else 60.dp
    PreviousButtonGlance(
        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
        background = colors.secondaryContainer,
        tint = colors.onSecondaryContainer,
        iconSize = sideIconSize,
        cornerRadius = 60.dp,
    )
    Spacer(GlanceModifier.width(gap))
    PlayPauseButtonGlance(
        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
        playing = state.playing,
        background = colors.primaryContainer,
        tint = colors.onPrimaryContainer,
        iconSize = playIconSize,
        cornerRadius = playButtonCornerRadius,
    )
    Spacer(GlanceModifier.width(gap))
    NextButtonGlance(
        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
        background = colors.secondaryContainer,
        tint = colors.onSecondaryContainer,
        iconSize = sideIconSize,
        cornerRadius = 60.dp,
    )
}

@Composable
private fun MediumLayout(modifier: GlanceModifier, state: WidgetState, background: ColorProvider, cornerRadius: Dp) {
    val colors = state.colors
    Box(modifier = modifier.background(background).cornerRadius(cornerRadius).padding(16.dp)) {
        Column(modifier = GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AlbumArtImage(art = state.art, colors = colors, size = 80.dp, cornerRadius = 16.dp)
                Spacer(GlanceModifier.width(12.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(text = state.title, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.onSurface), maxLines = 2)
                    Spacer(GlanceModifier.height(4.dp))
                    Text(text = state.artist, style = TextStyle(fontSize = 13.sp, color = colors.onSurface), maxLines = 2)
                }
            }
            Spacer(GlanceModifier.height(12.dp))
            Row(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TransportRow(state)
            }
        }
    }
}

@Composable
private fun LargeLayout(modifier: GlanceModifier, state: WidgetState, background: ColorProvider, cornerRadius: Dp) {
    val colors = state.colors
    Box(modifier = modifier.background(background).cornerRadius(cornerRadius).padding(16.dp)) {
        Column(modifier = GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp)) {
                AlbumArtImage(art = state.art, colors = colors, size = 64.dp, cornerRadius = 18.dp)
                Spacer(GlanceModifier.width(12.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(text = state.title, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.onSurface), maxLines = 1)
                    Text(text = state.artist, style = TextStyle(fontSize = 13.sp, color = colors.onSurface), maxLines = 1)
                }
                Spacer(GlanceModifier.width(4.dp))
                Image(
                    provider = ImageProvider(if (state.favorite) R.drawable.round_favorite_24 else R.drawable.rounded_favorite_24),
                    contentDescription = tr("Favorite"),
                    modifier = GlanceModifier.size(28.dp).clickable(widgetAction(ACTION_FAVORITE)).padding(2.dp),
                    colorFilter = ColorFilter.tint(colors.onSurface),
                )
                Spacer(GlanceModifier.width(8.dp))
            }
            Spacer(GlanceModifier.height(4.dp))
            Spacer(GlanceModifier.height(10.dp))
            Row(modifier = GlanceModifier.fillMaxWidth().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                TransportRow(state)
            }
        }
    }
}

@Composable
private fun ExtraLargeLayout(modifier: GlanceModifier, state: WidgetState, background: ColorProvider, cornerRadius: Dp) {
    val colors = state.colors
    Box(modifier = modifier.background(background).cornerRadius(cornerRadius).padding(16.dp)) {
        Column(modifier = GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
                AlbumArtImage(art = state.art, colors = colors, size = 68.dp, cornerRadius = 16.dp)
                Spacer(GlanceModifier.width(16.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(text = state.title, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.onSurface), maxLines = 2)
                    Text(text = state.artist, style = TextStyle(fontSize = 16.sp, color = colors.onSurface), maxLines = 1)
                }
            }
            Spacer(GlanceModifier.height(14.dp))
            Row(
                modifier = GlanceModifier.defaultWeight().fillMaxWidth().height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TransportRow(state, playIconSize = 30.dp, sideIconSize = 28.dp, gap = 10.dp)
            }

            Spacer(GlanceModifier.defaultWeight())
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(horizontal = 30.dp)
                    .background(colors.divider)
                    .height(2.dp)
                    .cornerRadius(60.dp),
            ) {}
            Spacer(GlanceModifier.height(12.dp))

            Row(modifier = GlanceModifier.fillMaxWidth().height(58.dp), verticalAlignment = Alignment.CenterVertically) {
                val itemSize = 58.dp
                val itemCorner = 14.dp
                for (i in 0 until 4) {
                    Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                        val item = state.queue.getOrNull(i)
                        if (item != null) {
                            AlbumArtImage(
                                art = item.art,
                                colors = colors,
                                modifier = GlanceModifier.clickable(queueAction(item.window)),
                                size = itemSize,
                                cornerRadius = itemCorner,
                            )
                        } else {
                            Box(
                                modifier = GlanceModifier.size(itemSize).background(colors.surfaceVariant).cornerRadius(itemCorner),
                            ) {}
                        }
                    }
                    if (i < 3) Spacer(GlanceModifier.width(8.dp))
                }
            }
        }
    }
}
