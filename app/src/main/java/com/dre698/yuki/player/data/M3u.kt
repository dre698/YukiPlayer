package com.dre698.yuki.player.data

import android.net.Uri
import com.dre698.yuki.player.yt.remoteSong
import com.dre698.yuki.player.yt.ytId

/** Extended M3U playlists. Local songs are written as file paths, streamed songs as YouTube Music links. */
object M3u {
    class Result(val songIds: List<Long>, val remote: List<Song>, val missing: Int)

    fun write(songs: List<Song>): String = buildString {
        appendLine("#EXTM3U")
        for (s in songs) {
            val location = s.videoId?.let { "https://music.youtube.com/watch?v=$it" } ?: s.path ?: continue
            val info = "${s.artist} - ${s.title}".replace('\n', ' ').replace('\r', ' ')
            appendLine("#EXTINF:${s.durationMs / 1000},$info")
            appendLine(location)
        }
    }

    /** [library] is every song already known; entries are matched by path, then by file name. */
    fun read(text: String, library: List<Song>): Result {
        val byPath = library.mapNotNull { s -> s.path?.let { it.lowercase() to s } }.toMap()
        val byName = byPath.entries.groupBy({ it.key.substringAfterLast('/') }, { it.value })
        val known = library.filter { it.videoId != null }.associateBy { it.videoId }
        val ids = LinkedHashSet<Long>()
        val remote = ArrayList<Song>()
        var missing = 0
        var info: String? = null
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                if (line.startsWith("#EXTINF:")) info = line.removePrefix("#EXTINF:")
                continue
            }
            val videoId = videoIdOf(line)
            val id = if (videoId != null) {
                if (known[videoId] == null) remote += remoteOf(videoId, info)
                ytId(videoId)
            } else {
                localOf(line, byPath, byName)?.id
            }
            if (id != null) ids += id else missing++
            info = null
        }
        return Result(ids.toList(), remote, missing)
    }

    fun videoIdOf(line: String): String? {
        if (!line.startsWith("http://") && !line.startsWith("https://")) return null
        val uri = Uri.parse(line)
        val host = uri.host.orEmpty()
        val id = when {
            host == "youtu.be" -> uri.lastPathSegment
            host == "youtube.com" || host.endsWith(".youtube.com") ->
                if (uri.pathSegments.firstOrNull() == "shorts") uri.lastPathSegment else uri.getQueryParameter("v")
            else -> null
        }
        return id?.takeIf { it.isNotBlank() }
    }

    private fun remoteOf(videoId: String, info: String?): Song {
        val seconds = info?.substringBefore(',')?.trim()?.toLongOrNull() ?: 0L
        val label = info?.substringAfter(',', "").orEmpty()
        val artist = label.substringBefore(" - ", "")
        val title = if (artist.isEmpty()) label else label.substringAfter(" - ")
        return remoteSong(
            videoId, title.ifBlank { videoId }, artist.split(", ").filter { it.isNotBlank() }, "",
            seconds.coerceAtLeast(0L) * 1000, "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
        )
    }

    private fun localOf(line: String, byPath: Map<String, Song>, byName: Map<String, List<Song>>): Song? {
        val path = (if (line.startsWith("file://")) Uri.parse(line).path.orEmpty() else line)
            .replace('\\', '/').lowercase()
        byPath[path]?.let { return it }
        // Playlists from another device or with relative paths: take the file that shares the most folders.
        val parts = path.split('/').asReversed()
        return byName[parts.first()]?.maxByOrNull { song ->
            song.path.orEmpty().lowercase().split('/').asReversed().zip(parts).takeWhile { it.first == it.second }.size
        }
    }
}
