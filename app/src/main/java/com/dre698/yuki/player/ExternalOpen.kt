package com.dre698.yuki.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.dre698.yuki.player.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

private class Tags(val name: String, val title: String?, val artist: String?, val album: String?, val durationMs: Long)

/** Plays an audio file handed over by another app, using the library entry when the file is already in it. */
suspend fun playExternal(context: Context, uri: Uri) {
    val app = context.yuki
    val tags = withContext(Dispatchers.IO) { readTags(context, uri) }
    // On a cold start the library may not be loaded yet, and the file could be one of its songs.
    app.ensureLibrary()
    val library = app.repo.songs.value
    val mediaId = if (uri.authority == "media") uri.lastPathSegment?.toLongOrNull() else null
    val known = library.firstOrNull { it.id == mediaId } ?: library.firstOrNull {
        it.path?.substringAfterLast('/') == tags.name && abs(it.durationMs - tags.durationMs) < 1500
    }
    if (known != null) {
        app.controller.addToLibrary(listOf(known))
        app.controller.play(listOf(known), 0)
        return
    }
    val artist = tags.artist ?: "Unknown artist"
    app.controller.playExternal(
        Song(
            // Far below the YouTube ids, which are negative too.
            id = Long.MIN_VALUE + (uri.toString().hashCode().toLong() and 0xFFFFFFFFL),
            title = tags.title ?: tags.name.substringBeforeLast('.'),
            artist = artist,
            album = tags.album.orEmpty(),
            albumId = 0,
            durationMs = tags.durationMs,
            uri = uri,
            path = null,
            trackNo = 0,
        )
    )
}

private fun readTags(context: Context, uri: Uri): Tags {
    val name = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Audio"
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        fun tag(key: Int) = retriever.extractMetadata(key)?.takeIf { it.isNotBlank() }
        Tags(
            name,
            tag(MediaMetadataRetriever.METADATA_KEY_TITLE),
            tag(MediaMetadataRetriever.METADATA_KEY_ARTIST),
            tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
            tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
        )
    } catch (e: Exception) {
        Tags(name, null, null, null, 0L)
    } finally {
        runCatching { retriever.release() }
    }
}
