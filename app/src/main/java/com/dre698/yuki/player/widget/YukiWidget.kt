package com.dre698.yuki.player.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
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
import androidx.media3.common.Player
import com.dre698.yuki.player.MainActivity
import com.dre698.yuki.player.R
import com.dre698.yuki.player.data.ArtCache
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Home screen widget: cover, title, artist and the transport buttons. Reads the player's state at each update. */
class YukiWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // After a process restart the queue only comes back once the library is loaded.
        context.yuki.ensureLibrary()
        val controller = context.yuki.controller
        val song = controller.currentSong.value
        val state = WidgetState(
            title = song?.title ?: "Yuki Player",
            subtitle = if (song != null) song.artist else tr("Tap to open"),
            art = song?.let { runCatching { ArtCache.load(context, it, 192) }.getOrNull() },
            playing = controller.isPlaying.value,
            shuffle = controller.shuffle.value,
            repeat = controller.repeat.value,
        )
        val colors = Palette(context)
        provideContent { Content(state, colors) }
    }
}

class YukiWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = YukiWidget()
}

private class WidgetState(
    val title: String,
    val subtitle: String,
    val art: Bitmap?,
    val playing: Boolean,
    val shuffle: Boolean,
    val repeat: Int,
)

/** The widget colors, resolved for light and dark separately so the widget follows the system theme. */
private class Palette(context: Context) {
    private val day = themed(context, night = false)
    private val night = themed(context, night = true)

    private fun themed(context: Context, night: Boolean): Context {
        val config = Configuration(context.resources.configuration)
        val mode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode
        return context.createConfigurationContext(config)
    }

    private fun pick(@ColorRes res: Int) = ColorProvider(
        day = Color(day.getColor(res)),
        night = Color(night.getColor(res)),
    )

    val surface = pick(R.color.widget_surface)
    val onSurface = pick(R.color.widget_on_surface)
    val onSurfaceVariant = pick(R.color.widget_on_surface_variant)
    val button = pick(R.color.widget_button)
    val onButton = pick(R.color.widget_on_button)
    val primary = pick(R.color.widget_primary)
    val onPrimary = pick(R.color.widget_on_primary)
    val artPlaceholder = pick(R.color.widget_art_placeholder)
}

private val ActionKey = ActionParameters.Key<String>("yuki_widget_action")

private const val TOGGLE = "toggle"
private const val NEXT = "next"
private const val PREVIOUS = "previous"
private const val SHUFFLE = "shuffle"
private const val REPEAT = "repeat"

/** Runs a transport action in the app process; the player state then flows back into the widget. */
class WidgetActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.yuki
        // A tap can be the first thing to start the process: the queue is restored once the library is there.
        app.ensureLibrary()
        val controller = app.controller
        // The media controller must be used from the main thread; callbacks run on a background one.
        withContext(Dispatchers.Main) {
            when (parameters[ActionKey]) {
                TOGGLE -> controller.togglePlay()
                NEXT -> controller.next()
                PREVIOUS -> controller.previous()
                SHUFFLE -> controller.toggleShuffle()
                REPEAT -> controller.cycleRepeat()
            }
        }
    }
}

@Composable
private fun Content(state: WidgetState, colors: Palette) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(colors.surface)
            .cornerRadius(28.dp)
            .padding(16.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (state.art != null) {
                Image(
                    provider = ImageProvider(state.art),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = GlanceModifier.size(64.dp).cornerRadius(18.dp),
                )
            } else {
                Box(
                    modifier = GlanceModifier.size(64.dp).background(colors.artPlaceholder).cornerRadius(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_music),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colors.onSurfaceVariant),
                        modifier = GlanceModifier.size(24.dp),
                    )
                }
            }
            Spacer(GlanceModifier.width(12.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = state.title,
                    maxLines = 1,
                    style = TextStyle(color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    text = state.subtitle,
                    maxLines = 1,
                    style = TextStyle(color = colors.onSurfaceVariant, fontSize = 13.sp),
                )
            }
        }
        Spacer(GlanceModifier.height(12.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val slot = GlanceModifier.defaultWeight().fillMaxHeight()
            WidgetButton(
                icon = R.drawable.ic_widget_shuffle,
                action = SHUFFLE,
                background = if (state.shuffle) colors.onSurface else colors.button,
                tint = if (state.shuffle) colors.surface else colors.onButton,
                modifier = slot,
            )
            Spacer(GlanceModifier.width(8.dp))
            WidgetButton(R.drawable.ic_widget_prev, PREVIOUS, colors.button, colors.onButton, slot)
            Spacer(GlanceModifier.width(8.dp))
            WidgetButton(
                icon = if (state.playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                action = TOGGLE,
                background = colors.primary,
                tint = colors.onPrimary,
                modifier = slot,
                corner = if (state.playing) 14.dp else 60.dp,
            )
            Spacer(GlanceModifier.width(8.dp))
            WidgetButton(R.drawable.ic_widget_next, NEXT, colors.button, colors.onButton, slot)
            Spacer(GlanceModifier.width(8.dp))
            val repeating = state.repeat != Player.REPEAT_MODE_OFF
            WidgetButton(
                icon = if (state.repeat == Player.REPEAT_MODE_ONE) R.drawable.ic_widget_repeat_one else R.drawable.ic_widget_repeat,
                action = REPEAT,
                background = if (repeating) colors.onSurface else colors.button,
                tint = if (repeating) colors.surface else colors.onButton,
                modifier = slot,
            )
        }
    }
}

@Composable
private fun WidgetButton(
    @DrawableRes icon: Int,
    action: String,
    background: ColorProvider,
    tint: ColorProvider,
    modifier: GlanceModifier,
    corner: Dp = 60.dp,
) {
    Box(
        modifier = modifier
            .background(background)
            .cornerRadius(corner)
            .clickable(actionRunCallback<WidgetActionCallback>(actionParametersOf(ActionKey to action))),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = GlanceModifier.size(22.dp),
        )
    }
}
