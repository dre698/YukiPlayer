package com.dre698.yuki.player

import android.content.Context
import android.widget.Toast
import com.dre698.yuki.player.i18n.tr
import kotlinx.coroutines.flow.MutableStateFlow

/** The actions behind a long press on the app icon; the ids match res/xml/shortcuts.xml. */
object Shortcuts {
    const val SHUFFLE_ALL = "com.dre698.yuki.player.SHUFFLE_ALL"
    const val OPEN_FAVORITES = "com.dre698.yuki.player.OPEN_FAVORITES"

    /** Set by the activity and cleared by the UI once the favorites page is showing. */
    val favoritesRequested = MutableStateFlow(false)
}

suspend fun shuffleAll(context: Context) {
    val app = context.yuki
    app.ensureLibrary()
    val songs = app.repo.songs.value
    if (songs.isEmpty()) {
        Toast.makeText(context, tr("No songs on this device yet"), Toast.LENGTH_SHORT).show()
    } else {
        app.controller.playShuffled(songs)
    }
}
