package com.dre698.yuki.player.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.yuki

const val MaxNavBarCorner = 48

/** The corner radius, in dp, the nav bar and the mini player have until the slider is moved. */
fun defaultNavBarCorner(compact: Boolean): Int = if (compact) 28 else 32

/** [stored] is the saved value; below 0 it is the default for the bar size. */
fun navBarCornerOf(stored: Int, compact: Boolean): Dp =
    (if (stored < 0) defaultNavBarCorner(compact) else stored.coerceIn(0, MaxNavBarCorner)).dp

/** Corner radius of the nav bar and the mini player on top of it (Settings > Appearance > Layout). */
@Composable
fun navBarCorner(compact: Boolean): Dp {
    val stored by LocalContext.current.yuki.settings.navBarCorner.flow.collectAsStateWithLifecycle()
    return navBarCornerOf(stored, compact)
}
