package com.dre698.yuki.player.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.size
import androidx.glance.unit.ColorProvider
import androidx.media3.common.Player
import com.dre698.yuki.player.R
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val WidgetActionKey = ActionParameters.Key<String>("yuki_widget_action")
internal val WidgetWindowKey = ActionParameters.Key<Int>("yuki_widget_window")

internal const val ACTION_TOGGLE = "toggle"
internal const val ACTION_NEXT = "next"
internal const val ACTION_PREVIOUS = "previous"
internal const val ACTION_SHUFFLE = "shuffle"
internal const val ACTION_REPEAT = "repeat"
internal const val ACTION_FAVORITE = "favorite"
internal const val ACTION_PLAY_FROM_QUEUE = "play_from_queue"

/** Runs a transport action in the app process; the player state then flows back into the widgets. */
class WidgetActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.yuki
        // A tap can be the first thing to start the process: the queue is restored once the library is there.
        app.ensureLibrary()
        val controller = app.controller
        // The media controller must be used from the main thread; callbacks run on a background one.
        withContext(Dispatchers.Main) {
            when (parameters[WidgetActionKey]) {
                ACTION_TOGGLE -> controller.togglePlay()
                ACTION_NEXT -> controller.next()
                ACTION_PREVIOUS -> controller.previous()
                ACTION_SHUFFLE -> controller.toggleShuffle()
                ACTION_REPEAT -> controller.cycleRepeat()
                ACTION_FAVORITE -> controller.currentSong.value?.let { app.playlists.toggleFavorite(it.id, tr("Favorites")) }
                ACTION_PLAY_FROM_QUEUE -> parameters[WidgetWindowKey]?.let { controller.skipTo(it) }
            }
        }
    }
}

internal fun widgetAction(action: String): Action =
    actionRunCallback<WidgetActionCallback>(actionParametersOf(WidgetActionKey to action))

internal fun queueAction(window: Int): Action =
    actionRunCallback<WidgetActionCallback>(
        actionParametersOf(WidgetActionKey to ACTION_PLAY_FROM_QUEUE, WidgetWindowKey to window),
    )

/** Cover with rounded corners; shows a note on the variant surface when there is no cover. */
@Composable
internal fun AlbumArtImage(
    art: Bitmap?,
    colors: WidgetPalette,
    modifier: GlanceModifier = GlanceModifier,
    size: Dp? = null,
    placeholderBase: Dp? = null,
    cornerRadius: Dp = 16.dp,
) {
    val sizing = if (size != null) modifier.size(size) else modifier
    val widgetSize = LocalSize.current
    Box(modifier = sizing) {
        if (art != null) {
            Image(
                provider = ImageProvider(art),
                contentDescription = tr("Album art"),
                modifier = GlanceModifier.fillMaxSize().cornerRadius(cornerRadius),
                contentScale = ContentScale.Crop,
            )
        } else {
            val base = size ?: placeholderBase ?: minOf(widgetSize.width, widgetSize.height)
            val resolved = if (base <= 0.dp) 72.dp else base
            val placeholder = (resolved * 0.65f).coerceIn(36.dp, 96.dp)
            Box(
                modifier = GlanceModifier.fillMaxSize().cornerRadius(cornerRadius).background(colors.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_music_placeholder),
                    contentDescription = tr("Album art placeholder"),
                    modifier = GlanceModifier.size(placeholder),
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(colors.onSurfaceVariant),
                )
            }
        }
    }
}

@Composable
internal fun WidgetIconButton(
    @DrawableRes icon: Int,
    description: String,
    action: String,
    background: ColorProvider,
    tint: ColorProvider,
    modifier: GlanceModifier,
    cornerRadius: Dp,
    iconSize: Dp = 20.dp,
) {
    Box(
        modifier = modifier.background(background).cornerRadius(cornerRadius).clickable(widgetAction(action)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = description,
            modifier = GlanceModifier.size(iconSize),
            colorFilter = ColorFilter.tint(tint),
        )
    }
}

// Filled icons, as the Bar, Control and Grid widgets of PixelPlayer use.
@Composable
internal fun PreviousButton(modifier: GlanceModifier, background: ColorProvider, tint: ColorProvider, cornerRadius: Dp, iconSize: Dp = 20.dp) =
    WidgetIconButton(R.drawable.rounded_skip_previous_filled_24, tr("Previous"), ACTION_PREVIOUS, background, tint, modifier, cornerRadius, iconSize)

@Composable
internal fun NextButton(modifier: GlanceModifier, background: ColorProvider, tint: ColorProvider, cornerRadius: Dp, iconSize: Dp = 20.dp) =
    WidgetIconButton(R.drawable.rounded_skip_next_filled_24, tr("Next"), ACTION_NEXT, background, tint, modifier, cornerRadius, iconSize)

@Composable
internal fun PlayPauseButton(modifier: GlanceModifier, playing: Boolean, background: ColorProvider, tint: ColorProvider, cornerRadius: Dp, iconSize: Dp = 22.dp) =
    WidgetIconButton(
        icon = if (playing) R.drawable.rounded_pause_filled_24 else R.drawable.rounded_play_arrow_filled_24,
        description = if (playing) tr("Pause") else tr("Play"),
        action = ACTION_TOGGLE,
        background = background,
        tint = tint,
        modifier = modifier,
        cornerRadius = cornerRadius,
        iconSize = iconSize,
    )

@Composable
internal fun ShuffleButton(modifier: GlanceModifier, background: ColorProvider, tint: ColorProvider, cornerRadius: Dp) =
    WidgetIconButton(R.drawable.rounded_shuffle_24, tr("Shuffle"), ACTION_SHUFFLE, background, tint, modifier, cornerRadius)

@Composable
internal fun RepeatButton(modifier: GlanceModifier, repeat: Int, background: ColorProvider, tint: ColorProvider, cornerRadius: Dp) =
    WidgetIconButton(
        icon = if (repeat == Player.REPEAT_MODE_ONE) R.drawable.rounded_repeat_one_24 else R.drawable.rounded_repeat_24,
        description = tr("Repeat"),
        action = ACTION_REPEAT,
        background = background,
        tint = tint,
        modifier = modifier,
        cornerRadius = cornerRadius,
    )

// Plain (non filled) icons, as the main responsive widget of PixelPlayer uses.
@Composable
internal fun PlayPauseButtonGlance(
    modifier: GlanceModifier,
    playing: Boolean,
    background: ColorProvider,
    tint: ColorProvider,
    iconSize: Dp = 24.dp,
    cornerRadius: Dp = 0.dp,
) = WidgetIconButton(
    icon = if (playing) R.drawable.rounded_pause_24 else R.drawable.rounded_play_arrow_24,
    description = if (playing) tr("Pause") else tr("Play"),
    action = ACTION_TOGGLE,
    background = background,
    tint = tint,
    modifier = modifier,
    cornerRadius = cornerRadius,
    iconSize = iconSize,
)

@Composable
internal fun NextButtonGlance(modifier: GlanceModifier, background: ColorProvider, tint: ColorProvider, iconSize: Dp = 24.dp, cornerRadius: Dp = 8.dp) =
    WidgetIconButton(R.drawable.rounded_skip_next_24, tr("Next"), ACTION_NEXT, background, tint, modifier, cornerRadius, iconSize)

@Composable
internal fun PreviousButtonGlance(modifier: GlanceModifier, background: ColorProvider, tint: ColorProvider, iconSize: Dp = 24.dp, cornerRadius: Dp = 8.dp) =
    WidgetIconButton(R.drawable.rounded_skip_previous_24, tr("Previous"), ACTION_PREVIOUS, background, tint, modifier, cornerRadius, iconSize)
