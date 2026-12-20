package com.dre698.yuki.player.lyrics

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.StringReader

/**
 * Parses Apple-Music-style TTML with per-word `<span begin end>` timing. Translations and
 * romanizations are read from `x-translation` / `x-roman` spans inside a line, or from the
 * `<translations>` / `<transliterations>` metadata keyed by `itunes:key`.
 */
object TtmlParser {

    private class Para(
        val key: String?,
        val agent: String?,
        val line: LyricLine,
        val translation: String?,
        val roman: String?,
        val background: LyricLine?,
    )

    fun parse(xml: String?, provider: String): Lyrics? {
        if (xml.isNullOrBlank()) return null
        return try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(StringReader(xml))
            val paras = ArrayList<Para>()
            val translations = HashMap<String, String>()
            val transliterations = HashMap<String, String>()
            val agentTypes = HashMap<String, String>() // `<ttm:agent xml:id="v1" type="person"/>`
            var section = 0 // 1 = translation, 2 = transliteration
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "p" -> readParagraph(parser)?.let { paras += it }
                        "agent" -> {
                            val id = parser.getAttributeValue(null, "id")
                            val type = parser.getAttributeValue(null, "type")
                            if (id != null && type != null) agentTypes[id] = type
                        }
                        "translation" -> section = 1
                        "transliteration" -> section = 2
                        "text" -> if (section != 0) {
                            val key = parser.getAttributeValue(null, "for")
                            val value = collapse(readElementText(parser))
                            if (key != null && value.isNotEmpty()) {
                                (if (section == 1) translations else transliterations).putIfAbsent(key, value)
                            }
                        }
                    }
                } else if (event == XmlPullParser.END_TAG &&
                    (parser.name == "translation" || parser.name == "transliteration")
                ) {
                    section = 0
                }
                event = parser.next()
            }
            val sides = voiceSides(paras.mapNotNull { it.agent }, agentTypes)
            val lines = paras.map { p ->
                val tr = p.translation ?: p.key?.let { translations[it] }
                val ro = p.roman ?: p.key?.let { transliterations[it] }
                p.line.copy(translation = tr, romanization = ro, agent = p.agent?.let { sides[it] ?: it }, background = p.background)
            }
            if (lines.isEmpty()) null else Lyrics.fromTimed(lines, provider)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Which side each voice sings from, as Apple Music shows it: "v1" is the base side and "v2" the
     * opposite one. When the lyrics have a "v1" it stays on the base side even if another voice sings
     * first (an intro), and every other voice goes to the opposite side. Without a "v1", people
     * alternate in the order they first sing (the first one on the base side), while an agent of type
     * "group" or "other" (a choir, a crowd or an ad-lib voice) is always on the opposite side, so such a
     * voice does not take the base side from the main singer.
     */
    private fun voiceSides(order: List<String>, types: Map<String, String>): Map<String, String> {
        val sides = LinkedHashMap<String, String>()
        val main = "v1".takeIf { it in order && types[it] != "other" && types[it] != "group" }
        var people = 0
        for (agent in order) {
            if (agent in sides) continue
            sides[agent] = when {
                main != null -> if (agent == main) "v1" else "v2"
                types[agent] == "other" || types[agent] == "group" -> "v2"
                else -> if (people++ % 2 == 0) "v1" else "v2"
            }
        }
        return sides
    }

    private fun collapse(s: String) = s.replace(Regex("\\s+"), " ").trim()

    private fun isSkippedRole(role: String?) = role == "x-bg" || role == "x-translation" || role == "x-roman"

    private fun nextEvent(p: XmlPullParser): Int {
        val e = p.next()
        if (e == XmlPullParser.END_DOCUMENT) throw XmlPullParserException("unexpected end of ttml")
        return e
    }

    private fun skipElement(p: XmlPullParser) {
        var depth = 1
        while (depth > 0) {
            when (nextEvent(p)) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
            }
        }
    }

    private fun readElementText(p: XmlPullParser): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (nextEvent(p)) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.TEXT -> sb.append(p.text)
            }
        }
        return sb.toString()
    }

    /** Reads the words nested inside the current (already-open) element into [builder], up to its end tag. */
    private fun readWordsInto(p: XmlPullParser, builder: LineBuilder) {
        var depth = 1
        while (depth > 0) {
            when (nextEvent(p)) {
                XmlPullParser.START_TAG -> {
                    val span = p.name == "span"
                    val begin = if (span) p.getAttributeValue(null, "begin") else null
                    val end = if (span) p.getAttributeValue(null, "end") else null
                    if (begin != null && end != null) {
                        builder.add(readElementText(p), parseTime(begin), parseTime(end))
                    } else {
                        depth++
                    }
                }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.TEXT -> {
                    val t = p.text
                    if (t.isBlank()) {
                        if (t.isNotEmpty()) builder.space()
                    } else {
                        builder.appendText(t)
                    }
                }
            }
        }
    }

    private fun readParagraph(p: XmlPullParser): Para? {
        if (isSkippedRole(p.getAttributeValue(null, "role"))) {
            skipElement(p)
            return null
        }
        val key = p.getAttributeValue(null, "key")
        val agent = p.getAttributeValue(null, "agent")
        val paragraphBegin = p.getAttributeValue(null, "begin")
        val paragraphEnd = p.getAttributeValue(null, "end")
        val builder = LineBuilder()
        val bgBuilder = LineBuilder()
        val translation = StringBuilder()
        val roman = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (nextEvent(p)) {
                XmlPullParser.START_TAG -> {
                    val span = p.name == "span"
                    val role = if (span) p.getAttributeValue(null, "role") else null
                    if (role == "x-translation") {
                        translation.append(' ').append(readElementText(p))
                        continue
                    }
                    if (role == "x-roman") {
                        roman.append(' ').append(readElementText(p))
                        continue
                    }
                    if (role == "x-bg") {
                        bgBuilder.space()
                        readWordsInto(p, bgBuilder)
                        continue
                    }
                    if (isSkippedRole(role)) {
                        skipElement(p)
                        continue
                    }
                    val begin = if (span) p.getAttributeValue(null, "begin") else null
                    val end = if (span) p.getAttributeValue(null, "end") else null
                    if (begin != null && end != null) {
                        builder.add(readElementText(p), parseTime(begin), parseTime(end))
                    } else {
                        depth++
                    }
                }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.TEXT -> {
                    val t = p.text
                    if (t.isBlank()) {
                        if (t.isNotEmpty()) builder.space()
                    } else {
                        builder.appendText(t)
                    }
                }
            }
        }
        val time = if (paragraphBegin != null) parseTime(paragraphBegin) else builder.firstStart()
        if (time < 0) return null
        val built = builder.build(time)
        if (built.text.isEmpty()) return null
        val lineEnd = paragraphEnd?.let { runCatching { parseTime(it) }.getOrNull() } ?: -1L
        val line = if (built.words == null && lineEnd > time) built.copy(lineEnd = lineEnd) else built
        val bg = if (bgBuilder.hasWords()) {
            bgBuilder.build(maxOf(bgBuilder.firstStart(), 0L)).takeIf { it.text.isNotEmpty() }?.let { raw ->
                // Ad-libs are shown in parentheses; some providers already include them in the
                // source text, so only add our own pair when the text isn't wrapped already.
                if (raw.text.startsWith("(") && raw.text.endsWith(")")) {
                    raw
                } else {
                    raw.copy(text = "(${raw.text})", words = raw.words?.map { it.copy(from = it.from + 1, to = it.to + 1) })
                }
            }
        } else null
        return Para(
            key = key,
            agent = agent,
            line = line,
            translation = collapse(translation.toString()).ifEmpty { null },
            roman = collapse(roman.toString()).ifEmpty { null },
            background = bg,
        )
    }

    /** Supports clock-time (`1:02.5`, `00:01:02.500`) and offset-time (`12.5s`, `1500ms`, `2m`). */
    private fun parseTime(value: String): Long {
        val t = value.trim()
        if (t.contains(':')) {
            var seconds = 0.0
            for (part in t.split(':')) seconds = seconds * 60 + part.toDouble()
            return Math.round(seconds * 1000)
        }
        if (t.endsWith("ms")) return Math.round(t.dropLast(2).toDouble())
        var multiplier = 1000.0
        var body = t
        when {
            t.endsWith("h") -> { multiplier = 3_600_000.0; body = t.dropLast(1) }
            t.endsWith("m") -> { multiplier = 60_000.0; body = t.dropLast(1) }
            t.endsWith("s") -> body = t.dropLast(1)
        }
        return Math.round(body.toDouble() * multiplier)
    }
}
