package com.dre698.yuki.player.widget

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider
import com.dre698.yuki.player.data.ArtCache
import com.dre698.yuki.player.data.PlaylistStore
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.playback.QueueEntry
import com.dre698.yuki.player.ui.theme.AlbumSeeds
import com.dre698.yuki.player.ui.theme.themeStyleOf
import com.dre698.yuki.player.ui.theme.isGraySeed
import com.dre698.yuki.player.ui.theme.paletteStyleOf
import com.dre698.yuki.player.ui.theme.toGrayscale
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec

/** One of the next songs shown under the controls in the biggest layout. */
class QueueArt(val window: Int, val art: Bitmap?)

/** Everything a widget draws, read from the player in one go. */
class WidgetState(
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val playing: Boolean,
    val shuffle: Boolean,
    val repeat: Int,
    val favorite: Boolean,
    val queue: List<QueueArt>,
    val colors: WidgetPalette,
)

/**
 * Widget colors, resolved for light and dark separately so the widget follows the system theme.
 * Built from the cover of the playing song the same way PixelPlayer does it, and from the app theme
 * when there is no cover color.
 */
class WidgetPalette(private val light: ColorScheme, private val dark: ColorScheme) {
    private fun pick(role: (ColorScheme) -> Color) = ColorProvider(day = role(light), night = role(dark))

    // Roles the Bar, Control and Grid widgets use (PixelPlayer's getWidgetColors).
    val surface = pick { it.surfaceContainer }
    val onSurface = pick { it.onSurface }
    val artist = pick { it.onSurfaceVariant }
    val playPauseBackground = pick { it.primary }
    val playPauseIcon = pick { it.onPrimary }
    val prevNextBackground = pick { it.onPrimary }
    val prevNextIcon = pick { it.primary }

    // Roles the main responsive widget uses (PixelPlayer's GlanceTheme colors).
    val background = pick { it.surface }
    val surfaceVariant = pick { it.surfaceVariant }
    val onSurfaceVariant = pick { it.onSurfaceVariant }
    val primaryContainer = pick { it.primaryContainer }
    val onPrimaryContainer = pick { it.onPrimaryContainer }
    val secondaryContainer = pick { it.secondaryContainer }
    val onSecondaryContainer = pick { it.onSecondaryContainer }
    val divider = ColorProvider(day = light.onSurface.copy(alpha = 0.15f), night = dark.onSurface.copy(alpha = 0.15f))
}

private suspend fun paletteFor(context: Context, song: com.dre698.yuki.player.data.Song?): WidgetPalette {
    val settings = context.yuki.settings
    val seed = if (song != null && (settings.albumTheme.flow.value || settings.albumThemeApp.flow.value)) {
        AlbumSeeds.seed(context, song, settings.colorAccuracy.flow.value)
    } else null
    if (seed != null) {
        val style = paletteStyleOf(settings.albumPalette.flow.value)
        val gray = isGraySeed(seed.toArgb())
        fun scheme(dark: Boolean): ColorScheme {
            val s = dynamicColorScheme(
                seedColor = seed,
                isDark = dark,
                style = style,
                specVersion = ColorSpec.SpecVersion.SPEC_2021,
            )
            return if (gray) s.toGrayscale() else s
        }
        return WidgetPalette(scheme(false), scheme(true))
    }
    // Same base scheme as the app theme.
    val base = if (settings.dynamicColor.flow.value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Color(context.getColor(android.R.color.system_accent1_500))
    } else Color(settings.themeColor.flow.value)
    fun scheme(dark: Boolean) = dynamicColorScheme(
        seedColor = base,
        isDark = dark,
        style = themeStyleOf(settings.themeStyle.flow.value),
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
    )
    return WidgetPalette(scheme(false), scheme(true))
}

/** The songs that play after the current one, wrapping to the start when it is the last (at most four). */
internal fun nextQueue(order: List<QueueEntry>, currentWindow: Int): List<QueueEntry> {
    if (order.isEmpty()) return emptyList()
    val pos = order.indexOfFirst { it.window == currentWindow }
    val start = if (pos + 1 < order.size) pos + 1 else 0
    return order.subList(start, minOf(start + 4, order.size))
}

/** Reads the player and the theme into a [WidgetState]; [artPx] is the cover size the widget needs. */
internal suspend fun loadWidgetState(context: Context, artPx: Int): WidgetState {
    val app = context.yuki
    // After a process restart the queue only comes back once the library is loaded.
    app.ensureLibrary()
    val controller = app.controller
    val song = controller.currentSong.value
    val favorite = song != null && app.playlists.playlists.value.any { it.id == PlaylistStore.FAVORITES_ID && song.id in it.songIds }
    val queue = nextQueue(controller.queueOrder.value, controller.queueIndex.value).map {
        QueueArt(it.window, runCatching { ArtCache.load(context, it.song, 128) }.getOrNull())
    }
    return WidgetState(
        title = song?.title ?: "Yuki Player",
        artist = if (song != null) song.artist else tr("Tap to open"),
        art = song?.let { runCatching { ArtCache.load(context, it, artPx) }.getOrNull() },
        playing = controller.isPlaying.value,
        shuffle = controller.shuffle.value,
        repeat = controller.repeat.value,
        favorite = favorite,
        queue = queue,
        colors = paletteFor(context, song),
    )
}

/**
 * The state every widget draws from. Glance keeps a widget's session alive for a while after an update and does not
 * call provideGlance again during that time, so the widgets read this flow inside their composition instead.
 */
internal object WidgetStore {
    private val _state = MutableStateFlow<WidgetState?>(null)
    val state: StateFlow<WidgetState?> = _state
    private val lock = Mutex()

    suspend fun refresh(context: Context) = lock.withLock {
        _state.value = loadWidgetState(context, 256)
    }
}
