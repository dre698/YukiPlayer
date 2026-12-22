package com.dre698.yuki.player.data

import android.app.ActivityManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Low-RAM mode: smaller caches and lighter effects. On by default on phones with about 2 GB of RAM or less. */
object LowRam {
    /** A "2 GB" phone reports a little under that; the margin stays well below 3 GB models. */
    private const val LIMIT_BYTES = 2_500L * 1024 * 1024

    /** Whether this phone is a small one; the default of the setting. */
    var detected = false
        private set

    /** Whether the mode is in effect; follows the setting. */
    var on by mutableStateOf(false)

    /** Called first thing in the application, before the settings and image caches are created. */
    fun init(context: Context) {
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        val info = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        detected = am.isLowRamDevice || info.totalMem <= LIMIT_BYTES
    }
}
