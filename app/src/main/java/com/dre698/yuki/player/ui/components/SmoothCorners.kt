package com.dre698.yuki.player.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.translate
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.yuki
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape

private const val Smoothness = 60

/** Whether corners are drawn as squircles (Settings > Appearance > Layout). */
@Composable
fun smoothCornersEnabled(): Boolean {
    val on by LocalContext.current.yuki.settings.smoothCorners.flow.collectAsStateWithLifecycle()
    return on
}

/** Rounded rectangle with the given corner radii: a squircle when [smooth] is on, a plain circular arc otherwise. */
fun cornerShape(smooth: Boolean, topStart: Dp, topEnd: Dp, bottomEnd: Dp, bottomStart: Dp): Shape =
    if (!smooth) RoundedCornerShape(topStart = topStart, topEnd = topEnd, bottomEnd = bottomEnd, bottomStart = bottomStart)
    else AbsoluteSmoothCornerShape(
        cornerRadiusTL = topStart, smoothnessAsPercentTL = Smoothness,
        cornerRadiusTR = topEnd, smoothnessAsPercentTR = Smoothness,
        cornerRadiusBR = bottomEnd, smoothnessAsPercentBR = Smoothness,
        cornerRadiusBL = bottomStart, smoothnessAsPercentBL = Smoothness,
    )

/** The same outline moved by ([dx], [dy]); the morph reveals the player at a position inside its layer. */
fun Outline.translated(dx: Float, dy: Float): Outline = when (this) {
    is Outline.Rectangle -> Outline.Rectangle(rect.translate(Offset(dx, dy)))
    is Outline.Rounded -> Outline.Rounded(roundRect.translate(Offset(dx, dy)))
    is Outline.Generic -> Outline.Generic(Path().apply { addPath(path, Offset(dx, dy)) })
}

