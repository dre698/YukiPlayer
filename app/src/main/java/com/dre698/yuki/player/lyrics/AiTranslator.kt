package com.dre698.yuki.player.lyrics

import com.dre698.yuki.player.data.AiCall
import com.dre698.yuki.player.data.AiUsage
import com.dre698.yuki.player.data.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Settings of the optional AI translator. With the toggle off or no API key there is no config and Google Translate is used. */
internal class AiConfig(val provider: String, val key: String, val model: String, val baseUrl: String) {
    companion object {
        fun from(s: AppSettings): AiConfig? {
            if (!s.useAiTranslation.flow.value) return null
            val key = s.aiApiKey.flow.value.trim()
            if (key.isEmpty()) return null
            val provider = s.aiProvider.flow.value
            val model = s.aiModel.flow.value.trim()
                .ifEmpty { if (provider == "openai") "gpt-4o-mini" else "gemini-3.5-flash-lite" }
            val base = s.aiBaseUrl.flow.value.trim().ifEmpty { "https://api.openai.com/v1" }
            return AiConfig(provider, key, model, base)
        }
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

    /** Translations in the order of [lines], or null when the lyrics are already in [lang]. Throws on any failure. */
    fun translate(cfg: AiConfig, lines: List<String>, lang: String): List<String>? {
        val target = Locale.forLanguageTag(lang).getDisplayLanguage(Locale.ENGLISH).ifEmpty { lang }
        val out = ArrayList<String>(lines.size)
        for ((n, chunk) in lines.chunked(CHUNK).withIndex()) {
            val part = parse(ask(cfg, prompt(target, chunk)), chunk.size)
            if (part == null) {
                if (n == 0) return null
                repeat(chunk.size) { out += "" }
            } else {
                out += part
            }
        }
        return out
    }

    private fun prompt(target: String, lines: List<String>): String = """
<task>Translate song lyrics into $target.</task>

<rules>
- The input is a JSON array of lyric lines. Output ONLY a JSON array of strings with exactly the same number of elements, in the same order: element N is the translation of line N.
- NEVER merge, split, drop or reorder lines. Keep an empty line empty.
- NEVER add explanations, labels, numbering, markdown or code fences.
- Translate the meaning naturally and keep the tone of the song.
- Lyrics often mix languages: words or phrases inside a line (e.g. English words in a Japanese line), or whole lines in a second language. Translate EVERY language in the lines into $target, not only the dominant one. Never leave a foreign word or line untranslated; only names, brand names and meaningless sounds (la la la, oh, yeah) may stay as they are.
- A line that is already in $target stays as it is.
- Output $SAME ONLY if every single line is already in $target (names and sounds aside). If any line is in another language, translate the lyrics.
</rules>

<lyrics>
${JSONArray(lines)}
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

    private fun ask(cfg: AiConfig, prompt: String): String {
        val gemini = cfg.provider != "openai"
        val url = if (gemini) {
            "https://generativelanguage.googleapis.com/v1beta/models/${cfg.model}:generateContent"
        } else {
            cfg.baseUrl.trimEnd('/') + "/chat/completions"
        }
        val body = if (gemini) {
            JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        } else {
            JSONObject()
                .put("model", cfg.model)
                .put("temperature", 0.1)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        }
        val c = URL(url).openConnection() as HttpURLConnection
        var recorded = false
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 10_000
            c.readTimeout = 60_000
            c.setRequestProperty("Content-Type", "application/json")
            if (gemini) c.setRequestProperty("x-goog-api-key", cfg.key) else c.setRequestProperty("Authorization", "Bearer ${cfg.key}")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes() }?.toString(Charsets.UTF_8).orEmpty()
            if (code !in 200..299) throw IOException("http $code ${text.take(160)}")
            val root = JSONObject(text)
            val (tin, tout, tthink) = usageOf(gemini, root)
            AiUsage.record(AiCall(System.currentTimeMillis(), cfg.provider, cfg.model, KIND, tin, tout, tthink, ok = true))
            recorded = true
            return if (gemini) {
                val parts = root.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                    ?: throw IOException("Empty AI response")
                (0 until parts.length()).joinToString("") { parts.optJSONObject(it)?.optString("text").orEmpty() }
            } else {
                root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
                    ?: throw IOException("Empty AI response")
            }
        } catch (e: Exception) {
            if (!recorded) {
                AiUsage.record(AiCall(System.currentTimeMillis(), cfg.provider, cfg.model, KIND, 0, 0, 0, ok = false, error = e.message.orEmpty().take(120)))
            }
            throw e
        } finally {
            c.disconnect()
        }
    }

    /** Prompt, output and thinking tokens as the provider reports them. Output never includes thinking. */
    private fun usageOf(gemini: Boolean, root: JSONObject): Triple<Int, Int, Int> {
        if (gemini) {
            val u = root.optJSONObject("usageMetadata") ?: return Triple(0, 0, 0)
            return Triple(u.optInt("promptTokenCount"), u.optInt("candidatesTokenCount"), u.optInt("thoughtsTokenCount"))
        }
        val u = root.optJSONObject("usage") ?: return Triple(0, 0, 0)
        val think = u.optJSONObject("completion_tokens_details")?.optInt("reasoning_tokens") ?: 0
        return Triple(u.optInt("prompt_tokens"), (u.optInt("completion_tokens") - think).coerceAtLeast(0), think)
    }
}
