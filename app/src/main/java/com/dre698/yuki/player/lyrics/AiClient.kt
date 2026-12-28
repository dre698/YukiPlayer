package com.dre698.yuki.player.lyrics

import com.dre698.yuki.player.data.AiCall
import com.dre698.yuki.player.data.AiUsage
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** One request to the AI provider, shared by every AI feature. */
internal object AiClient {
    /** Sends [prompt] to the configured provider and returns the text of its answer. Records the tokens spent under [kind]. */
    fun ask(cfg: AiConfig, prompt: String, kind: String, temperature: Double? = null): String {
        val gemini = cfg.provider != "openai"
        val url = if (gemini) {
            "https://generativelanguage.googleapis.com/v1beta/models/${cfg.model}:generateContent"
        } else {
            cfg.baseUrl.trimEnd('/') + "/chat/completions"
        }
        val body = if (gemini) {
            JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .also { if (temperature != null) it.put("generationConfig", JSONObject().put("temperature", temperature)) }
        } else {
            JSONObject()
                .put("model", cfg.model)
                .put("temperature", temperature ?: 0.1)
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
            if (code !in 200..299) throw IOException("http $code ${errorOf(text)}")
            val root = JSONObject(text)
            val (tin, tout, tthink) = usageOf(gemini, root)
            AiUsage.record(AiCall(System.currentTimeMillis(), cfg.provider, cfg.model, kind, tin, tout, tthink, ok = true))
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
                AiUsage.record(AiCall(System.currentTimeMillis(), cfg.provider, cfg.model, kind, 0, 0, 0, ok = false, error = e.message.orEmpty().take(120)))
            }
            throw e
        } finally {
            c.disconnect()
        }
    }

    /** The provider's own message from an error body, so the reason is readable in a short toast. */
    private fun errorOf(body: String): String {
        val message = runCatching {
            val t = body.trim()
            val root = if (t.startsWith("[")) JSONArray(t).getJSONObject(0) else JSONObject(t)
            root.optJSONObject("error")?.optString("message")
        }.getOrNull()
        return (message?.takeIf { it.isNotBlank() } ?: body).replace(Regex("\\s+"), " ").trim().take(160)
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
