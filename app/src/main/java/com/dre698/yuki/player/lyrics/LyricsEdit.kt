package com.dre698.yuki.player.lyrics

import java.util.Locale

/** Moves a line, with its words and ad-lib, by [delta] ms. */
fun LyricLine.shifted(delta: Long): LyricLine {
    val d = maxOf(delta, -time)
    fun move(t: Long) = maxOf(0L, t + d)
    return copy(
        time = move(time),
        words = words?.map { it.copy(start = move(it.start), end = move(it.end)) },
        lineEnd = if (lineEnd >= 0) move(lineEnd) else -1L,
        background = background?.shifted(d),
    )
}

/**
 * Replaces the text, keeping word timing. Unchanged words at both ends keep their times; the changed
 * part in between shares the time of what it replaced, by length.
 */
fun LyricLine.withText(value: String): LyricLine {
    val new = value.trim().replace(Regex("\\s+"), " ")
    if (new == text) return this
    // A reading or translation made by the app no longer matches.
    val base = copy(
        text = new,
        romanization = romanization.takeUnless { romanizationGenerated },
        translation = translation.takeUnless { translationGenerated },
    )
    val old = words
    if (old.isNullOrEmpty()) return base

    class Token(val from: Int, val to: Int, val text: String)
    fun tokens(s: String) = Regex("\\S+").findAll(s).map { Token(it.range.first, it.range.last + 1, it.value) }.toList()
    val before = tokens(text)
    val after = tokens(new)
    if (after.isEmpty()) return base.copy(words = null)
    val spans = before.map { t -> old.filter { it.from >= t.from && it.from < t.to } }

    var head = 0
    while (head < minOf(before.size, after.size) && before[head].text == after[head].text) head++
    var tail = 0
    while (tail < minOf(before.size, after.size) - head && before[before.lastIndex - tail].text == after[after.lastIndex - tail].text) tail++
    // Words only added or only removed: redo a neighbor too, so there is time to share.
    while ((head == before.size - tail || head == after.size - tail) && (head > 0 || tail > 0)) {
        if (head > 0) head-- else tail--
    }

    val out = ArrayList<LyricWord>()
    fun keep(oldIndex: Int, newIndex: Int) {
        val shift = after[newIndex].from - before[oldIndex].from
        spans[oldIndex].forEach { out += it.copy(from = it.from + shift, to = it.to + shift) }
    }
    for (i in 0 until head) keep(i, i)

    val oldMiddle = spans.subList(head, before.size - tail).flatten()
    val newMiddle = after.subList(head, after.size - tail)
    if (newMiddle.isNotEmpty()) {
        val sameShape = before.size - tail - head == newMiddle.size &&
            newMiddle.indices.all { before[head + it].text.length == newMiddle[it].text.length }
        if (sameShape) {
            // A typo fix: every syllable stays where it was.
            newMiddle.indices.forEach { keep(head + it, head + it) }
        } else {
            val start = oldMiddle.firstOrNull()?.start ?: out.lastOrNull()?.end ?: time
            val end = maxOf(oldMiddle.lastOrNull()?.end ?: (start + Lyrics.DEFAULT_WORD_MS), start)
            val total = newMiddle.sumOf { it.text.length }
            var done = 0
            for (t in newMiddle) {
                val from = start + (end - start) * done / total
                done += t.text.length
                out += LyricWord(from, start + (end - start) * done / total, t.from, t.to)
            }
        }
    }
    for (i in 0 until tail) keep(before.size - tail + i, after.size - tail + i)
    return base.copy(words = out)
}

/** File extension and content that reads back as these lines. */
fun serializeLyrics(lines: List<LyricLine>, synced: Boolean): Pair<String, String> {
    if (!synced) return "txt" to lines.joinToString("\n") { it.text }
    fun LyricLine.ownTranslation() = translation?.takeUnless { translationGenerated || it.isBlank() }
    fun LyricLine.ownRoman() = romanization?.takeUnless { romanizationGenerated || it.isBlank() }
    // LRC is enough for plain timed lines, and keeps the empty lines that mark breaks.
    val rich = lines.any { it.words != null || it.background != null || it.agent != null || it.lineEnd >= 0 || it.ownRoman() != null }
    if (!rich) {
        return "lrc" to buildString {
            for (l in lines) {
                val stamp = "[%02d:%02d.%03d]".format(Locale.ROOT, l.time / 60000, l.time / 1000 % 60, l.time % 1000)
                append(stamp).append(l.text).append('\n')
                l.ownTranslation()?.let { append(stamp).append(it).append('\n') }
            }
        }
    }

    fun time(ms: Long) = "%d.%03ds".format(Locale.ROOT, ms / 1000, ms % 1000)
    fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    fun StringBuilder.words(l: LyricLine) {
        var at = 0
        for (w in l.words.orEmpty()) {
            val from = w.from.coerceIn(at, l.text.length)
            val to = w.to.coerceIn(from, l.text.length)
            append(esc(l.text.substring(at, from)))
            append("<span begin=\"").append(time(w.start)).append("\" end=\"").append(time(w.end)).append("\">")
            append(esc(l.text.substring(from, to))).append("</span>")
            at = to
        }
        append(esc(l.text.substring(at)))
    }
    return "ttml" to buildString {
        append("<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><div>")
        for (l in lines) {
            if (l.text.isEmpty()) continue
            append("<p begin=\"").append(time(l.time)).append('"')
            val end = if (l.words != null) l.end else l.lineEnd
            if (end > l.time) append(" end=\"").append(time(end)).append('"')
            l.agent?.let { append(" agent=\"").append(esc(it)).append('"') }
            append('>')
            words(l)
            l.background?.let { bg ->
                append("<span role=\"x-bg\">")
                words(bg)
                append("</span>")
            }
            l.ownTranslation()?.let { append("<span role=\"x-translation\">").append(esc(it)).append("</span>") }
            l.ownRoman()?.let { append("<span role=\"x-roman\">").append(esc(it)).append("</span>") }
            append("</p>")
        }
        append("</div></body></tt>")
    }
}

private const val CJK = "\\u3040-\\u30ff\\u3400-\\u4dbf\\u4e00-\\u9fff々"
private const val SMALL_KANA = "ぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮー"
/** A kana or kanji with its small kana and punctuation, or a run of other characters. */
private val SYNC_UNIT = Regex("[$CJK][$SMALL_KANA]*[\\u3000-\\u303f！？]*|[^\\s$CJK]+")

/** The parts of the line that get their own time: the source's words, or else each word or CJK character. */
fun LyricLine.syncUnits(): List<Pair<Int, Int>> =
    words?.takeIf { it.isNotEmpty() }?.map { it.from to it.to }
        ?: SYNC_UNIT.findAll(text).map { it.range.first to it.range.last + 1 }.toList()

/** Times [units] from tapped positions: the start of each one, then the end of the last. */
fun LyricLine.withTaps(units: List<Pair<Int, Int>>, taps: List<Long>): LyricLine {
    require(taps.size == units.size + 1)
    val times = taps.runningReduce { last, t -> maxOf(last, t) }
    return copy(
        time = times[0],
        words = units.mapIndexed { i, (from, to) -> LyricWord(times[i], times[i + 1], from, to) },
        lineEnd = -1L,
    )
}
