package com.dre698.yuki.player.data

import java.text.Normalizer
import kotlin.math.abs

/** Playlists exported from Spotify as CSV (Exportify and similar tools), and how their rows are matched to songs. */
object SpotifyCsv {
    class Track(val title: String, val artists: List<String>, val durationMs: Long) {
        val query: String get() = "$title ${artists.firstOrNull().orEmpty()}".trim()
        val label: String get() = if (artists.isEmpty()) title else "${artists.joinToString(", ")} - $title"
    }

    /** Null when [text] is not such a file, so the caller can try it as M3U. */
    fun parse(text: String): List<Track>? {
        val rows = rows(text.removePrefix("\uFEFF"))
        val header = rows.firstOrNull()?.map { it.trim().lowercase() } ?: return null
        val title = header.indexOf("track name")
        val artist = header.indexOfFirst { it.startsWith("artist name") }
        val duration = header.indexOfFirst { it.endsWith("duration (ms)") }
        if (title < 0 || artist < 0) return null
        return rows.drop(1).mapNotNull { row ->
            val name = row.getOrNull(title)?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            val artists = row.getOrNull(artist).orEmpty().split(';', ',').map { it.trim() }.filter { it.isNotEmpty() }
            Track(name, artists, row.getOrNull(duration)?.trim()?.toLongOrNull() ?: 0L)
        }
    }

    private fun rows(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c != '"') {
                    field.append(c)
                } else if (text.getOrNull(i + 1) == '"') {
                    field.append('"')
                    i++
                } else {
                    quoted = false
                }
            } else if (c == '"') {
                quoted = true
            } else if (c == ',') {
                row.add(field.toString())
                field.setLength(0)
            } else if (c == '\n') {
                row.add(field.toString())
                field.setLength(0)
                rows.add(row)
                row = ArrayList()
            } else if (c != '\r') {
                field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows
    }

    private val ACCENTS = Regex("[\\u0300-\\u036f]")
    private val BRACKETS = Regex("\\(.*?\\)|\\[.*?\\]|（.*?）")

    private fun plain(text: String): String {
        val folded = Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "")
        return Normalizer.normalize(folded, Normalizer.Form.NFC).lowercase().filter { it.isLetterOrDigit() }
    }

    /** The title without "(feat. ...)" or "- Remastered" tails, which the two services write differently. */
    fun titleKey(title: String): String = plain(title.replace(BRACKETS, "").substringBefore(" - ")).ifEmpty { plain(title) }

    private fun sameArtist(track: Track, song: Song): Boolean {
        val theirs = song.artists.map { plain(it) }.filter { it.isNotEmpty() }
        return track.artists.map { plain(it) }.filter { it.isNotEmpty() }.any { a ->
            theirs.any { b -> a == b || (a.length >= 3 && b.length >= 3 && (a in b || b in a)) }
        }
    }

    private fun gap(track: Track, song: Song): Long =
        if (track.durationMs <= 0 || song.durationMs <= 0) 0L else abs(track.durationMs - song.durationMs)

    /** Same title and artist, and about the same length. */
    fun exact(track: Track, candidates: List<Song>): Song? {
        val key = titleKey(track.title)
        val full = plain(track.title)
        return candidates
            .filter { titleKey(it.title) == key && sameArtist(track, it) && gap(track, it) <= 10_000 }
            .minWithOrNull(compareBy<Song>({ plain(it.title) != full }, { gap(track, it) }))
    }

    /** For search results whose title or artist is written in another script: the length has to agree closely. */
    fun close(track: Track, results: List<Song>): Song? = results.firstOrNull {
        track.durationMs > 0 && it.durationMs > 0 && gap(track, it) <= 3_000 &&
            (sameArtist(track, it) || titleKey(it.title) == titleKey(track.title))
    }
}
