package com.dre698.yuki.player.lyrics

/** A single timed word. [from]/[to] are character offsets into the owning line's text. */
data class LyricWord(val start: Long, val end: Long, val from: Int, val to: Int)

data class LyricLine(
    val time: Long,
    val text: String,
    val words: List<LyricWord>? = null,
    val translation: String? = null,
    val romanization: String? = null,
    /** True when [romanization] was produced by the app (not supplied by the lyrics source). */
    val romanizationGenerated: Boolean = false,
    /** True when [translation] was produced online in the app language (not supplied by the lyrics source). */
    val translationGenerated: Boolean = false,
    /** Singer/voice id from the lyrics source (e.g. TTML `ttm:agent`, "v1"/"v2"). Null when unknown. */
    val agent: String? = null,
    /** Background vocal / ad-lib line (TTML `role="x-bg"`) sung alongside this one, if any. */
    val background: LyricLine? = null,
    /** End of the line from the source's own `end` (TTML `<p end>`); -1 when unknown. Lets line-only lyrics overlap too. */
    val lineEnd: Long = -1L,
) {
    /** End of the last word, or -1 when the line has no word timing. */
    val end: Long get() = words?.lastOrNull()?.end ?: -1L
    /** When every voice of the line is done, ad-libs included; -1 without word timing. */
    val sungUntil: Long get() = maxOf(end, background?.end ?: -1L, lineEnd)
    val isInterlude: Boolean get() = text.isEmpty()
}

class Lyrics(
    val lines: List<LyricLine>,
    val synced: Boolean,
    val instrumental: Boolean = false,
    val provider: String = "",
) {
    val wordSynced: Boolean = synced && lines.any { it.words != null }
    val hasTranslation: Boolean = lines.any { !it.translation.isNullOrBlank() }
    val hasRomanization: Boolean = lines.any { !it.romanization.isNullOrBlank() }

    fun mapLines(f: (Int, LyricLine) -> LyricLine): Lyrics =
        Lyrics(lines.mapIndexed(f), synced, instrumental, provider)

    /** Index of the last line whose start time is <= [ms], or -1 before the first line. */
    fun indexAt(ms: Long): Int {
        if (!synced) return -1
        var lo = 0
        var hi = lines.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].time <= ms) {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }

    /**
     * Every line being sung at [ms], oldest first: the latest one started, plus earlier ones whose words
     * are still running or that started together with it (duets, overlapping vocals).
     */
    fun activeAt(ms: Long): List<Int> {
        val last = indexAt(ms)
        if (last < 0) return emptyList()
        val start = lines[last].time
        return (maxOf(0, last - OVERLAP_LOOKBACK)..last).filter { i ->
            val l = lines[i]
            i == last || (!l.isInterlude && (l.sungUntil > ms || l.time == start))
        }
    }

    companion object {
        private const val OVERLAP_LOOKBACK = 6
        const val INTERLUDE_GAP_MS = 5000L
        const val DEFAULT_WORD_MS = 300L

        fun instrumental(provider: String) = Lyrics(emptyList(), false, true, provider)

        fun plain(text: String?, provider: String): Lyrics? {
            if (text.isNullOrBlank()) return null
            val out = ArrayList<LyricLine>()
            for (raw in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
                val line = raw.trim()
                if (line.isEmpty() && (out.isEmpty() || out.last().text.isEmpty())) continue
                out += LyricLine(-1, line)
            }
            while (out.isNotEmpty() && out.last().text.isEmpty()) out.removeAt(out.size - 1)
            return if (out.isEmpty()) null else Lyrics(out, false, false, provider)
        }

        /** Sorts, drops stray blank lines and inserts an interlude where a long instrumental gap exists. */
        fun fromTimed(input: List<LyricLine>, provider: String): Lyrics? {
            val timed = input.sortedBy { it.time }
            val out = ArrayList<LyricLine>(timed.size)
            var sungUntil = -1L
            for (i in timed.indices) {
                val l = timed[i]
                val blank = l.text.isEmpty()
                if (blank && (out.isEmpty() || out.last().text.isEmpty() || i == timed.size - 1)) continue
                if (!blank && out.isNotEmpty()) {
                    // The longest-running line decides, not just the previous one (overlapping vocals).
                    if (sungUntil > 0 && out.last().text.isNotEmpty() && l.time - sungUntil >= INTERLUDE_GAP_MS) {
                        out += LyricLine(sungUntil, "")
                    }
                }
                out += l
                sungUntil = maxOf(sungUntil, l.sungUntil)
            }
            if (out.isEmpty()) return null
            // "TTML" is only the file format; say so when it has no per-word timing.
            // A cached result is labelled from the saved name of its source, which may carry the mark already.
            val plain = provider.replace(" (line)", "")
            val label = if (out.any { it.words != null }) plain else plain.replaceFirst("TTML", "TTML (line)")
            return Lyrics(Romanizer.apply(out), true, false, label)
        }
    }
}

/** Accumulates words (with timing) into one line while tracking character offsets. */
class LineBuilder {
    private val text = StringBuilder()
    private val spans = ArrayList<LongArray>() // start, end, from, to

    fun space() {
        if (text.isNotEmpty() && text.last() != ' ') text.append(' ')
    }

    fun appendText(value: String) {
        if (value.isEmpty()) return
        if (value.first().isWhitespace()) space()
        text.append(value.trim())
        if (value.last().isWhitespace()) space()
    }

    fun add(token: String, start: Long, end: Long) {
        if (token.isEmpty()) return
        if (token.first().isWhitespace()) space()
        val body = token.trim()
        if (body.isNotEmpty()) {
            val from = text.length
            text.append(body)
            spans += longArrayOf(start, end, from.toLong(), text.length.toLong())
        }
        if (token.last().isWhitespace()) space()
    }

    fun hasWords() = spans.isNotEmpty()

    fun firstStart(): Long = if (spans.isEmpty()) -1L else spans[0][0]

    fun build(time: Long): LyricLine {
        val value = text.toString().trim()
        if (spans.none { it[0] > 0 }) return LyricLine(time, value)
        val words = ArrayList<LyricWord>(spans.size)
        for (i in spans.indices) {
            val s = spans[i]
            val start = maxOf(0L, s[0])
            val next = if (i + 1 < spans.size) spans[i + 1][0] else -1L
            val end = when {
                s[1] > start -> s[1]
                next > start -> next
                else -> start + Lyrics.DEFAULT_WORD_MS
            }
            words += LyricWord(start, end, s[2].toInt(), minOf(s[3].toInt(), value.length))
        }
        return LyricLine(time, value, words)
    }
}
