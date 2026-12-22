package com.dre698.yuki.player.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.dre698.yuki.player.YukiApp
import com.dre698.yuki.player.data.PlaylistStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Keeps every home screen widget in step with playback, the favorite mark and the cover color settings. */
object WidgetUpdater {

    suspend fun updateAll(context: Context) {
        runCatching { WidgetStore.refresh(context) }
        runCatching { YukiWidget().updateAll(context) }
        runCatching { BarWidget4x1().updateAll(context) }
        runCatching { ControlWidget4x2().updateAll(context) }
        runCatching { GridWidget2x2().updateAll(context) }
    }

    /**
     * The first (empty) state is skipped so a cold start does not blank a widget that still shows the last song.
     */
    @OptIn(FlowPreview::class)
    fun start(app: YukiApp, scope: CoroutineScope) {
        val controller = app.controller
        val settings = app.settings
        scope.launch {
            val playback = combine(controller.currentSong, controller.isPlaying, controller.shuffle, controller.repeat) { song, playing, shuffle, repeat ->
                listOf(song?.id, playing, shuffle, repeat)
            }
            val upNext = combine(controller.queueOrder, controller.queueIndex) { order, index ->
                nextQueue(order, index).map { it.song.id }
            }
            val favorite = combine(controller.currentSong, app.playlists.playlists) { song, lists ->
                song != null && lists.any { it.id == PlaylistStore.FAVORITES_ID && song.id in it.songIds }
            }
            val colors = combine(
                settings.albumTheme.flow,
                settings.albumPalette.flow,
                settings.colorAccuracy.flow,
                settings.dynamicColor.flow,
            ) { enabled, palette, accuracy, dynamic -> listOf(enabled, palette, accuracy, dynamic) }
            val theme = combine(
                settings.themeColor.flow,
                settings.themeStyle.flow,
                settings.albumThemeApp.flow,
            ) { color, style, appWide -> listOf(color, style, appWide) }
            val allColors = combine(colors, theme) { a, b -> a + b }
            combine(playback, upNext, favorite, allColors) { a, b, c, d -> listOf(a, b, c, d) }
                .drop(1)
                .debounce(200)
                .collect { updateAll(app) }
        }
    }
}
