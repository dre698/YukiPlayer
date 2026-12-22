package com.dre698.yuki.player.lyrics

import android.icu.text.Transliterator
import com.atilika.kuromoji.ipadic.Tokenizer

/**
 * Romanization in two tiers. Offline: Japanese (kana and kanji) through the Kuromoji dictionary
 * tokenizer, which reads each word in context (あの日 is "ano hi") and then goes through ICU; and
 * through the platform ICU transliterator for Hangul, Cyrillic, Greek, Thai, Devanagari and Chinese
 * (pinyin). Lines of a Japanese song that Kuromoji could not read (it failed to load) are returned
 * by [onlineCandidates] for the online step in [LyricsRepository.romanizeOnline]. Readings supplied
 * by the lyrics source are never replaced.
 */
object Romanizer {
    private val ascii: Transliterator? by lazy {
        runCatching { Transliterator.getInstance("Any-Latin; Latin-ASCII") }.getOrNull()
    }
    private val withTones: Transliterator? by lazy {
        runCatching { Transliterator.getInstance("Any-Latin") }.getOrNull()
    }

    private val tokenizer: Tokenizer? by lazy {
        runCatching {
            Thread.currentThread().contextClassLoader = Romanizer::class.java.classLoader
            Tokenizer()
        }.getOrNull()
    }

    /**
     * Leaves Japanese to the online step so the dictionary (tens of MB of heap) is never loaded. Set on
     * low-RAM phones while online romanization is enabled.
     */
    @Volatile var skipDictionary = false

    fun apply(lines: List<LyricLine>): List<LyricLine> {
        val japaneseSong = isJapanese(lines)
        return lines.map { raw ->
            val line = repair(raw, japaneseSong)
            if (line.text.isBlank() || !line.romanization.isNullOrBlank()) {
                line
            } else {
                romanize(line.text, japaneseSong)?.let { line.copy(romanization = it, romanizationGenerated = true) } ?: line
            }
        }
    }

    private val trailingAdLib = Regex("""^(.*?)\s*\(([^()]*)\)\s*$""")

    private fun isLatin(text: String): Boolean = scan(text).let { !it.kana && !it.han && !it.hangul }

    /**
     * A source's reading of a line with an ad-lib is sometimes only half converted, like
     * "shitta kanjou wa (shit た 感情 は)". The part before the parentheses is kept; the ad-lib is read again
     * (reusing the main reading when it just repeats the line), or dropped when it cannot be read offline.
     * A reading that is unusable as a whole is cleared so it gets generated like any missing one.
     */
    private fun repair(line: LyricLine, japaneseSong: Boolean): LyricLine {
        val roman = line.romanization
        if (roman.isNullOrBlank() || line.romanizationGenerated || isLatin(roman)) return line
        val m = trailingAdLib.find(roman)
        val main = m?.groupValues?.get(1)?.trim().orEmpty()
        if (m == null || main.isEmpty() || !isLatin(main)) return line.copy(romanization = null)
        val adLib = line.background?.text?.trim('(', ')', ' ').orEmpty()
        val reading = when {
            adLib.isEmpty() -> null
            adLib.filter { it.isLetterOrDigit() } == line.text.filter { it.isLetterOrDigit() } -> main
            else -> romanize(adLib, japaneseSong)
        }?.replaceFirstChar { it.lowercase() }
        return line.copy(romanization = if (reading == null) main else "$main ($reading)")
    }

    fun isJapanese(lines: List<LyricLine>): Boolean = lines.any { scan(it.text).kana }

    /** Indexes of lines in a Japanese song whose reading should come from the online service. */
    fun onlineCandidates(lines: List<LyricLine>): List<Int> {
        if (!isJapanese(lines)) return emptyList()
        return lines.indices.filter { i ->
            val l = lines[i]
            if (l.text.isBlank()) return@filter false
            val s = scan(l.text)
            (s.kana || s.han) && !s.hangul && l.romanization.isNullOrBlank()
        }
    }

    fun capitalize(s: String): String = s.replaceFirstChar { it.uppercase() }

    private class Scripts(var kana: Boolean = false, var han: Boolean = false, var hangul: Boolean = false, var other: Boolean = false)

    private fun scan(text: String): Scripts {
        val r = Scripts()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            when (Character.UnicodeScript.of(cp)) {
                Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> r.kana = true
                Character.UnicodeScript.HAN -> r.han = true
                Character.UnicodeScript.HANGUL -> r.hangul = true
                Character.UnicodeScript.CYRILLIC,
                Character.UnicodeScript.GREEK,
                Character.UnicodeScript.DEVANAGARI,
                Character.UnicodeScript.GURMUKHI,
                Character.UnicodeScript.THAI -> r.other = true
                else -> {}
            }
            i += Character.charCount(cp)
        }
        return r
    }

    /**
     * Japanese through Kuromoji: each word gets its dictionary reading in katakana (particles は, へ, を
     * are read as wa, e, o), the words are joined with spaces, and ICU turns the katakana into Latin.
     * Returns null when the tokenizer is unavailable or fails.
     */
    private fun romanizeJapanese(text: String): String? {
        val tok = tokenizer ?: return null
        val latin = ascii ?: return null
        return runCatching {
            val tokens = tok.tokenize(text)
            val parts = ArrayList<Triple<String, String, String>>()
            var i = 0
            while (i < tokens.size) {
                val t = tokens[i]
                val next = tokens.getOrNull(i + 1)
                val surface = t.surface ?: ""
                when {
                    surface == "一" && next?.surface == "人" -> { parts += Triple("ヒトリ", "名詞", "一般"); i += 2; continue }
                    surface == "二" && next?.surface == "人" -> { parts += Triple("フタリ", "名詞", "一般"); i += 2; continue }
                    surface == "今日" -> { parts += Triple("キョウ", "名詞", "一般"); i++; continue }
                    surface == "明日" -> { parts += Triple("アシタ", "名詞", "一般"); i++; continue }
                    surface == "昨日" -> { parts += Triple("キノウ", "名詞", "一般"); i++; continue }
                }
                val pos1 = t.partOfSpeechLevel1 ?: ""
                val pos2 = t.partOfSpeechLevel2 ?: ""
                val reading = t.reading?.takeIf { it.isNotBlank() && it != "*" }
                val kata = if (pos1 == "助詞") {
                    when (surface) {
                        "は" -> "ワ"
                        "へ" -> "エ"
                        "を" -> "オ"
                        else -> reading ?: surface
                    }
                } else reading ?: surface
                parts += Triple(kata, pos1, pos2)
                i++
            }
            val sb = StringBuilder()
            parts.forEachIndexed { idx, (kata, pos1, pos2) ->
                val prev = parts.getOrNull(idx - 1)?.first.orEmpty()
                val joined = idx == 0 || prev.endsWith("ッ") || prev.endsWith("っ") ||
                    pos1 == "助動詞" || pos2 == "接尾" || pos1 == "記号" || pos2 == "非自立"
                if (!joined) sb.append(' ')
                sb.append(kata)
            }
            val kana = sb.toString().replace(Regex("\\s+"), " ").trim()
            val out = synchronized(this) { latin.transliterate(kana) }.lowercase()
                .replace(Regex("n(?=[bp])"), "m")
                .replace(Regex("\\s+"), " ")
                .trim()
            out.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun romanize(text: String, japaneseSong: Boolean): String? {
        val s = scan(text)
        if (!s.hangul && !s.other && (s.kana || (s.han && japaneseSong))) {
            if (skipDictionary) return null
            romanizeJapanese(text)?.let { return capitalize(it) }
        }
        val transliterator = when {
            s.kana && s.han -> return null
            s.han && !s.kana && !s.hangul && !s.other -> if (japaneseSong) return null else withTones
            s.kana || s.hangul || s.other -> ascii
            else -> return null
        } ?: return null
        val out = synchronized(this) { runCatching { transliterator.transliterate(text) }.getOrNull() }
            ?.replace(Regex("\\s+"), " ")?.trim()
        if (out.isNullOrEmpty() || out.equals(text, ignoreCase = true)) return null
        return capitalize(out)
    }
}
