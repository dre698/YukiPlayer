package com.dre698.yuki.player.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.ArtCache
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.yuki
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Picks one seed color per cover; the result (including "no usable color") is cached per song. */
object AlbumSeeds {
    private val cache = LruCache<Long, Int>(128)
    private const val NONE = 0

    /** Goes up when the cached colors are dropped, so a player that is already showing re-picks its color. */
    var version by mutableIntStateOf(0)
        private set

    /** Forgets every picked seed; they are computed again from the covers when next needed. */
    fun clear() {
        cache.evictAll()
        version++
    }

    // One entry per song and accuracy, so moving the slider does not hand back a color picked with the old value.
    private fun key(song: Song, accuracy: Int) = song.id * (MaxColorAccuracy + 1) + accuracy.coerceIn(0, MaxColorAccuracy)

    /** The already computed seed, so a sheet opens in its final colors. */
    fun peek(song: Song, accuracy: Int): Color? = cache.get(key(song, accuracy))?.takeIf { it != NONE }?.let { Color(it) }

    suspend fun seed(context: Context, song: Song, accuracy: Int): Color? {
        cache.get(key(song, accuracy))?.let { return if (it == NONE) null else Color(it) }
        val bmp = ArtCache.load(context, song, 192)
        val rgb = withContext(Dispatchers.Default) {
            runCatching {
                if (bmp == null) return@runCatching null
                // Same working size as PixelPlayer.
                val scale = minOf(1f, 128f / maxOf(bmp.width, bmp.height))
                val small = Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).roundToInt().coerceAtLeast(1),
                    (bmp.height * scale).roundToInt().coerceAtLeast(1),
                    true,
                )
                val pixels = IntArray(small.width * small.height)
                small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
                selectSeedArgb(pixels, accuracy)
            }.getOrNull()
        }
        cache.put(key(song, accuracy), rgb ?: NONE)
        return rgb?.let { Color(it) }
    }
}

internal fun paletteStyleOf(key: String): PaletteStyle = when (key) {
    "vibrant" -> PaletteStyle.Vibrant
    "expressive" -> PaletteStyle.Expressive
    "fruit_salad" -> PaletteStyle.FruitSalad
    else -> PaletteStyle.TonalSpot
}

/**
 * Re-themes [content] with a Material You scheme built from the cover of [song], cross-fading
 * between songs. Falls back to the surrounding theme when the setting is off or the cover has no art.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AlbumTheme(
    song: Song?,
    // PixelPlayer's cover colors follow the 2021 spec.
    spec: ColorSpec.SpecVersion = ColorSpec.SpecVersion.SPEC_2021,
    content: @Composable () -> Unit,
) {
    val appWide by LocalContext.current.yuki.settings.albumThemeApp.flow.collectAsStateWithLifecycle()
    val playerOn by LocalContext.current.yuki.settings.albumTheme.flow.collectAsStateWithLifecycle()
    // With album colors across the app, the surrounding theme already is the cover's.
    CoverTheme(song, playerOn && !appWide, spec, root = false, content)
}

/** The app-wide part of the album colors: themes everything from the cover of the current song. */
@Composable
internal fun AppAlbumTheme(content: @Composable () -> Unit) {
    val app = LocalContext.current.yuki
    val enabled by app.settings.albumThemeApp.flow.collectAsStateWithLifecycle()
    val song by app.controller.currentSong.collectAsStateWithLifecycle()
    CoverTheme(song, enabled, ColorSpec.SpecVersion.SPEC_2025, root = true, content)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CoverTheme(
    song: Song?,
    enabled: Boolean,
    spec: ColorSpec.SpecVersion,
    root: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val settings = context.yuki.settings
    val amoled by settings.amoledBlack.flow.collectAsStateWithLifecycle()
    val paletteKey by settings.albumPalette.flow.collectAsStateWithLifecycle()
    val accuracy by settings.colorAccuracy.flow.collectAsStateWithLifecycle()
    val dark = appDarkTheme()
    val base = MaterialTheme.colorScheme

    var seed by remember { mutableStateOf(if (enabled && song != null) AlbumSeeds.peek(song, accuracy) else null) }
    LaunchedEffect(song?.id, enabled, accuracy, AlbumSeeds.version) {
        seed = if (enabled && song != null) AlbumSeeds.seed(context, song, accuracy) else null
    }
    val target = remember(seed, dark, base, paletteKey, spec, amoled) {
        seed?.let {
            val scheme = dynamicColorScheme(
                seedColor = it,
                isDark = dark,
                style = paletteStyleOf(paletteKey),
                specVersion = spec,
            )
            val colored = if (isGraySeed(it.toArgb())) scheme.toGrayscale() else scheme
            if (root && dark && amoled) colored.pureBlack() else colored
        } ?: base
    }
    MaterialExpressiveTheme(
        colorScheme = if (root) target else animated(target),
        motionScheme = MotionScheme.expressive(),
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
    ) {
        // Text without an explicit color reads LocalContentColor, which still holds the outer
        // (system) theme's color unless it is reset here.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) { content() }
    }
}

@Composable
private fun animated(t: ColorScheme): ColorScheme {
    @Composable
    fun a(c: Color): Color = animateColorAsState(c, tween(450), label = "scheme").value
    return t.copy(
        primary = a(t.primary),
        onPrimary = a(t.onPrimary),
        primaryContainer = a(t.primaryContainer),
        onPrimaryContainer = a(t.onPrimaryContainer),
        inversePrimary = a(t.inversePrimary),
        secondary = a(t.secondary),
        onSecondary = a(t.onSecondary),
        secondaryContainer = a(t.secondaryContainer),
        onSecondaryContainer = a(t.onSecondaryContainer),
        tertiary = a(t.tertiary),
        onTertiary = a(t.onTertiary),
        tertiaryContainer = a(t.tertiaryContainer),
        onTertiaryContainer = a(t.onTertiaryContainer),
        background = a(t.background),
        onBackground = a(t.onBackground),
        surface = a(t.surface),
        onSurface = a(t.onSurface),
        surfaceVariant = a(t.surfaceVariant),
        onSurfaceVariant = a(t.onSurfaceVariant),
        surfaceTint = a(t.surfaceTint),
        inverseSurface = a(t.inverseSurface),
        inverseOnSurface = a(t.inverseOnSurface),
        error = a(t.error),
        onError = a(t.onError),
        errorContainer = a(t.errorContainer),
        onErrorContainer = a(t.onErrorContainer),
        outline = a(t.outline),
        outlineVariant = a(t.outlineVariant),
        scrim = a(t.scrim),
        surfaceBright = a(t.surfaceBright),
        surfaceDim = a(t.surfaceDim),
        surfaceContainer = a(t.surfaceContainer),
        surfaceContainerHigh = a(t.surfaceContainerHigh),
        surfaceContainerHighest = a(t.surfaceContainerHighest),
        surfaceContainerLow = a(t.surfaceContainerLow),
        surfaceContainerLowest = a(t.surfaceContainerLowest),
    )
}
