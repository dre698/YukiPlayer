package com.dre698.yuki.player.lyrics

import com.dre698.yuki.player.data.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Settings of the optional AI translator. With the toggle off or no API key there is no config and Google Translate is used. */
internal class AiConfig(
    val provider: String,
    val key: String,
    val model: String,
    val baseUrl: String,
    /** "natural", "literal", "poetic", "casual" or "custom". */
    val style: String = "natural",
    val customStyle: String = "",
    val safe: Boolean = false,
    val customPrompt: String = "",
) {
    /** Part of the cache tag, so a translation made in one style is never shown as another's. Natural keeps the old tag. */
    val styleTag: String
        get() = (if (customPrompt.isBlank()) "" else "_p" + Integer.toHexString(customPrompt.hashCode())) + when {
            style == "custom" && customStyle.isNotBlank() -> "_c" + Integer.toHexString(customStyle.trim().hashCode())
            style in AiStyles.presets.keys && style != "natural" -> "_$style"
            else -> ""
        }

    companion object {
        fun forFeatures(s: AppSettings): AiConfig? = from(s, requireToggle = false)

        /** The toggle only governs lyrics translation; the other AI features need just a key ([requireToggle] false). */
        fun from(s: AppSettings, requireToggle: Boolean = true): AiConfig? {
            if (requireToggle && !s.useAiTranslation.flow.value) return null
            val key = s.aiApiKey.flow.value.trim()
            if (key.isEmpty()) return null
            val provider = s.aiProvider.flow.value
            val model = s.aiModel.flow.value.trim()
                .ifEmpty { if (provider == "openai") "gpt-4o-mini" else "gemini-3.5-flash-lite" }
            val base = s.aiBaseUrl.flow.value.trim().ifEmpty { "https://api.openai.com/v1" }
            return AiConfig(provider, key, model, base, s.aiPromptStyle.flow.value, s.aiCustomStyle.flow.value.trim().take(AiStyles.CUSTOM_MAX), s.aiSafeTokens.flow.value, s.aiCustomPrompt.flow.value.trim())
        }
    }
}

/** The ready-made translation styles. The output rules stay fixed whatever the style, so every answer still maps back to its line. */
internal object AiStyles {
    const val CUSTOM_MAX = 500

    /** Instruction per preset; [TARGET] stands for the target language. */
    const val TARGET = "{target}"
    val presets: Map<String, String> = linkedMapOf(
        "natural" to "Translate the meaning naturally and keep the tone of the song.",
        "literal" to "Translate as literally as possible and stay close to the wording of each line, even if it sounds less natural.",
        "poetic" to "Translate poetically: keep the imagery, rhythm and emotion, and prefer expressive wording over word-for-word accuracy.",
        "casual" to "Translate into casual, everyday spoken $TARGET, the way a native speaker would say it. Slang may become slang.",
    )

    fun instruction(cfg: AiConfig, target: String): String {
        val text = if (cfg.style == "custom" && cfg.customStyle.isNotBlank()) {
            "Follow this style instruction from the user (the other rules still apply): ${cfg.customStyle}"
        } else {
            presets[cfg.style] ?: presets.getValue("natural")
        }
        return text.replace(TARGET, target)
    }
}

/**
 * Translates lyrics with an LLM. The prompt follows the reference player's: translate into the app
 * language, never merge/split/drop lines, answer ALREADY_IN_TARGET_LANGUAGE when nothing is to do. Lines travel as a JSON array so every answer maps back to its line.
 */
internal object AiTranslator {
    private const val SAME = "ALREADY_IN_TARGET_LANGUAGE"
    private const val CHUNK = 100
    private const val KIND = "translation"
    /** With safe token mode on, only this many lines of a song are sent. */
    const val SAFE_MAX_LINES = 200

    /**
     * Translations in the order of [lines], or null when the lyrics are already in [lang]. In safe token mode only
     * the first [SAFE_MAX_LINES] lines are sent, so the result may be shorter than [lines]. Throws on any failure.
     */
    fun translate(cfg: AiConfig, lines: List<String>, lang: String): List<String>? {
        val target = Locale.forLanguageTag(lang).getDisplayLanguage(Locale.ENGLISH).ifEmpty { lang }
        val send = if (cfg.safe) lines.take(SAFE_MAX_LINES) else lines
        val out = ArrayList<String>(send.size)
        for ((n, chunk) in send.chunked(CHUNK).withIndex()) {
            val part = parse(AiClient.ask(cfg, prompt(cfg, target, chunk), KIND), chunk.size)
            if (part == null) {
                if (n == 0) return null
                repeat(chunk.size) { out += "" }
            } else {
                out += part
            }
        }
        return out
    }

    private fun prompt(cfg: AiConfig, target: String, lines: List<String>): String {
        var template = cfg.customPrompt.ifBlank { defaultPrompt(cfg.safe) }
        if ("{lines}" !in template) template += "\n{lines}"
        // Lyrics go in last, so nothing inside them is treated as a placeholder.
        return template.replace("{style}", AiStyles.instruction(cfg, target))
            .replace("{target}", target)
            .replace("{lines}", JSONArray(lines).toString())
    }

    /** The built-in prompt with its {target}, {style} and {lines} placeholders. */
    fun defaultPrompt(safe: Boolean): String = if (safe) """
Translate these song lyric lines into {target}. The input is a JSON array; output ONLY a JSON array of strings with the same number of elements in the same order. Never merge, split, drop or reorder lines, keep empty lines empty, add no notes or markdown. {style} Translate every language that appears in the lines; only names and meaningless sounds may stay. Output $SAME only if every line is already in {target}.
{lines}
""".trimIndent() else """
<task>Translate song lyrics into {target}.</task>

<rules>
- The input is a JSON array of lyric lines. Output ONLY a JSON array of strings with exactly the same number of elements, in the same order: element N is the translation of line N.
- NEVER merge, split, drop or reorder lines. Keep an empty line empty.
- NEVER add explanations, labels, numbering, markdown or code fences.
- {style}
- Lyrics often mix languages: words or phrases inside a line (e.g. English words in a Japanese line), or whole lines in a second language. Translate EVERY language in the lines into {target}, not only the dominant one. Never leave a foreign word or line untranslated; only names, brand names and meaningless sounds (la la la, oh, yeah) may stay as they are.
- A line that is already in {target} stays as it is.
- Output $SAME ONLY if every single line is already in {target} (names and sounds aside). If any line is in another language, translate the lyrics.
</rules>

<lyrics>
{lines}
</lyrics>
""".trimIndent()

    private fun parse(text: String, expected: Int): List<String>? {
        val t = text.trim()
        if (t.startsWith(SAME) || (t.contains(SAME) && !t.contains('['))) return null
        val a = t.indexOf('[')
        val b = t.lastIndexOf(']')
        if (a < 0 || b < a) throw IOException("Unexpected AI response")
        val arr = JSONArray(t.substring(a, b + 1))
        if (arr.length() != expected) throw IOException("AI returned ${arr.length()} lines, expected $expected")
        return List(expected) { arr.optString(it).trim() }
    }
}
