package com.dre698.yuki.player.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

// Cover seed color selection, ported from PixelPlayer (ColorRoles.kt). Color accuracy runs from 0 to 10:
// 0 is its default pick (vivid, common hue), 10 stays as close as it can to the cover's own colors.

private const val OPAQUE = 0xFF shl 24

/** Highest value of the color accuracy setting. */
const val MaxColorAccuracy = 10

private fun lerp(start: Double, stop: Double, t: Double) = start + (stop - start) * t.coerceIn(0.0, 1.0)

private fun lerp(start: Float, stop: Float, t: Double) = start + (stop - start) * t.coerceIn(0.0, 1.0).toFloat()

internal fun selectSeedArgb(pixels: IntArray, accuracy: Int = 0): Int {
    val a = accuracy.coerceIn(0, MaxColorAccuracy) / MaxColorAccuracy.toDouble()
    val average = averageArgb(pixels)
    val quantized = QuantizerCelebi.quantize(pixels, 128)
    if (isMostlyNeutral(quantized) && isNearGray(average)) return average

    val representative = representativeArgb(pixels, a)
    val best = bestScored(quantized, representative?.let { Hct.fromInt(it) }, a) ?: average
    return refine(best, pixels, representative, a)
}

/** True when the seed comes from a black, white or gray cover, which gets a colorless scheme. */
internal fun isGraySeed(argb: Int): Boolean = Hct.fromInt(argb).chroma <= 12.0 && isNearGray(argb)

/** Highest ranked quantized color: common hue, colorful enough, and close to the cover's overall color. */
private fun bestScored(colors: Map<Int, Int>, representative: Hct?, a: Double): Int? {
    val total = colors.values.sum().toDouble()
    if (total <= 0.0) return null

    val huePopulation = IntArray(360)
    for ((argb, count) in colors) huePopulation[floor(Hct.fromInt(argb).hue).toInt().mod(360)] += count

    val excited = DoubleArray(360)
    for (hue in 0 until 360) {
        for (neighbor in hue - 14..hue + 15) excited[neighbor.mod(360)] += huePopulation[hue] / total
    }

    val cutoffChroma = lerp(5.0, 3.5, a)
    val targetChroma = representative?.let { lerp(48.0, it.chroma.coerceIn(12.0, 72.0), a * 0.92) } ?: 48.0
    val chromaAbove = lerp(0.3, 0.14, a)
    val chromaBelow = lerp(0.1, 0.04, a)
    val hueWindow = lerp(90.0, 52.0, a)
    val chromaWindow = lerp(32.0, 18.0, a)
    val toneWindow = lerp(28.0, 18.0, a)
    val hueWeight = lerp(18.0, 28.0, a)
    val chromaWeight = lerp(7.0, 14.0, a)
    val toneWeight = lerp(3.0, 6.0, a)
    val penaltyStart = lerp(18.0, 8.0, a)
    val penaltyWeight = lerp(0.18, 0.38, a)

    var best: Int? = null
    var bestScore = -Double.MAX_VALUE
    for (argb in colors.keys) {
        val hct = Hct.fromInt(argb)
        val proportion = excited[hct.hue.roundToInt().mod(360)]
        if (hct.chroma < cutoffChroma || proportion <= 0.01) continue

        var score = proportion * 100.0 * 0.7 +
            (hct.chroma - targetChroma) * (if (hct.chroma < targetChroma) chromaBelow else chromaAbove)
        if (representative != null) {
            score += closeness(hueDistance(hct.hue, representative.hue), hueWindow) * hueWeight
            score += closeness(abs(hct.chroma - representative.chroma), chromaWindow) * chromaWeight
            score += closeness(abs(hct.tone - representative.tone), toneWindow) * toneWeight
            score -= (hct.chroma - representative.chroma - penaltyStart).coerceAtLeast(0.0) * penaltyWeight
        }
        if (score > bestScore) {
            best = argb
            bestScore = score
        }
    }
    return best
}

private fun closeness(distance: Double, window: Double) = (window - distance).coerceAtLeast(0.0) / window

/** Weighted average of the colorful pixels, or null when they cover too little of the image. */
private fun representativeArgb(pixels: IntArray, a: Double): Int? {
    val threshold = lerp(10.0, 6.0, a)
    val chromaMultiplier = lerp(1.0, 0.42, a)
    val sum = WeightedRgb()
    for (argb in pixels) {
        if (!isVisible(argb)) continue
        val hct = Hct.fromInt(argb)
        if (hct.chroma < threshold) continue
        sum.add(argb, 1.0 + ((hct.chroma - threshold) / 24.0).coerceAtLeast(0.0) * chromaMultiplier + hct.tone / 100.0)
    }
    return if (sum.count < pixels.size * 0.04) null else sum.argb()
}

/** Pulls the picked color toward the real pixels around its hue. */
private fun refine(candidate: Int, pixels: IntArray, representative: Int?, a: Double): Int {
    val hue = Hct.fromInt(candidate).hue
    val cutoffChroma = lerp(5.0, 3.5, a)
    val window = lerp(32.0, 18.0, a)
    val localBlend = lerp(0.42f, 0.72f, a)
    val representativeBlend = lerp(0.21f, 0.42f, a)
    val sum = WeightedRgb()
    for (argb in pixels) {
        if (!isVisible(argb)) continue
        val hct = Hct.fromInt(argb)
        if (hct.chroma < cutoffChroma) continue
        val distance = hueDistance(hue, hct.hue)
        if (distance > window) continue
        sum.add(argb, 1.0 + (window - distance) / window + ((hct.chroma - cutoffChroma) / 32.0).coerceAtLeast(0.0))
    }
    if (sum.count == 0 || sum.count < pixels.size * 0.08) return candidate

    val local = sum.argb()
    val localHue = Hct.fromInt(local).hue
    if (hueDistance(hue, localHue) > window) return candidate

    val refined = ColorUtils.blendARGB(candidate, local, localBlend)
    if (representative == null || hueDistance(localHue, Hct.fromInt(representative).hue) > lerp(90.0, 52.0, a)) return refined
    return ColorUtils.blendARGB(refined, representative, representativeBlend)
}

private class WeightedRgb {
    private var red = 0.0
    private var green = 0.0
    private var blue = 0.0
    private var weight = 0.0
    var count = 0
        private set

    fun add(argb: Int, w: Double) {
        red += ((argb shr 16) and 0xFF) * w
        green += ((argb shr 8) and 0xFF) * w
        blue += (argb and 0xFF) * w
        weight += w
        count++
    }

    fun argb(): Int = OPAQUE or
        ((red / weight).roundToInt() shl 16) or
        ((green / weight).roundToInt() shl 8) or
        (blue / weight).roundToInt()
}

private fun isVisible(argb: Int): Boolean =
    (argb ushr 24) >= 28 && ((argb shr 16) and 0xFF) + ((argb shr 8) and 0xFF) + (argb and 0xFF) > 36

private fun hueDistance(a: Double, b: Double) = 180.0 - abs(abs(a - b) - 180.0)

private fun averageArgb(pixels: IntArray): Int {
    val sum = WeightedRgb()
    for (argb in pixels) sum.add(argb, 1.0)
    return sum.argb()
}

private fun isMostlyNeutral(colors: Map<Int, Int>): Boolean {
    val total = colors.values.sum().toDouble()
    if (total <= 0.0) return false
    var neutral = 0.0
    var vivid = 0.0
    var chroma = 0.0
    for ((argb, count) in colors) {
        val c = Hct.fromInt(argb).chroma
        if (c <= 8.0) neutral += count
        if (c >= 18.0) vivid += count
        chroma += c * count
    }
    return neutral / total >= 0.92 && vivid / total <= 0.03 && chroma / total <= 9.0
}

private fun isNearGray(argb: Int): Boolean {
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    return maxOf(abs(r - g), abs(g - b), abs(r - b)) <= 10
}

private fun Color.gray(): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    hsl[0] = 0f
    hsl[1] = 0f
    return Color(ColorUtils.HSLToColor(hsl))
}

internal fun ColorScheme.toGrayscale(): ColorScheme = copy(
    primary = primary.gray(),
    onPrimary = onPrimary.gray(),
    primaryContainer = primaryContainer.gray(),
    onPrimaryContainer = onPrimaryContainer.gray(),
    inversePrimary = inversePrimary.gray(),
    secondary = secondary.gray(),
    onSecondary = onSecondary.gray(),
    secondaryContainer = secondaryContainer.gray(),
    onSecondaryContainer = onSecondaryContainer.gray(),
    tertiary = tertiary.gray(),
    onTertiary = onTertiary.gray(),
    tertiaryContainer = tertiaryContainer.gray(),
    onTertiaryContainer = onTertiaryContainer.gray(),
    background = background.gray(),
    onBackground = onBackground.gray(),
    surface = surface.gray(),
    onSurface = onSurface.gray(),
    surfaceVariant = surfaceVariant.gray(),
    onSurfaceVariant = onSurfaceVariant.gray(),
    surfaceTint = surfaceTint.gray(),
    inverseSurface = inverseSurface.gray(),
    inverseOnSurface = inverseOnSurface.gray(),
    outline = outline.gray(),
    outlineVariant = outlineVariant.gray(),
    surfaceBright = surfaceBright.gray(),
    surfaceDim = surfaceDim.gray(),
    surfaceContainer = surfaceContainer.gray(),
    surfaceContainerHigh = surfaceContainerHigh.gray(),
    surfaceContainerHighest = surfaceContainerHighest.gray(),
    surfaceContainerLow = surfaceContainerLow.gray(),
    surfaceContainerLowest = surfaceContainerLowest.gray(),
)
