package com.dre698.yuki.player

import android.content.Context
import android.net.Uri
import android.widget.Toast
import com.dre698.yuki.player.data.M3u
import com.dre698.yuki.player.i18n.tr

private val URL = Regex("""https?://\S+""")

/** The playlist or album a link points at, or null for a link to a single song. */
private fun listIdOf(link: String): String? {
    val uri = Uri.parse(link)
    val host = uri.host.orEmpty()
    if (host != "youtu.be" && host != "youtube.com" && !host.endsWith(".youtube.com")) return null
    if (uri.pathSegments.firstOrNull() == "browse") {
        return uri.lastPathSegment?.takeIf { it.startsWith("MPRE") || it.startsWith("VL") }?.removePrefix("VL")
    }
    // A song shared out of its own radio carries that radio's id, which is not a playlist.
    return uri.getQueryParameter("list")?.takeIf { it.isNotBlank() && !it.startsWith("RDAMVM") }
}

/**
 * Plays the YouTube or YouTube Music link found in [text]: a playlist or album from the linked song,
 * or a single song with its radio queued after it.
 */
suspend fun playLink(context: Context, text: String) {
    val app = context.yuki
    fun toast(message: String) = Toast.makeText(context, tr(message), Toast.LENGTH_SHORT).show()
    val link = URL.findAll(text).map { it.value }.firstOrNull { M3u.videoIdOf(it) != null || listIdOf(it) != null }
        ?: return toast("Only YouTube song, playlist and album links are supported")
    toast("Opening link…")
    val videoId = M3u.videoIdOf(link)
    var songs = listIdOf(link)?.let { id -> runCatching { app.yt.songs(id).songs }.getOrNull() }.orEmpty()
    var start = songs.indexOfFirst { it.videoId == videoId }
    // No list, one that failed to load, or one that doesn't hold the linked song.
    if (videoId != null && start < 0) {
        songs = runCatching { app.yt.radio(videoId, withSeed = true) }.getOrDefault(emptyList())
        start = songs.indexOfFirst { it.videoId == videoId }
    }
    if (songs.isEmpty()) return toast("Couldn't open link")
    app.controller.play(songs, start.coerceAtLeast(0))
}
