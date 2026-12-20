package com.dre698.yuki.player.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One request to the AI provider. [outputTokens] does not include [thoughtTokens]. */
data class AiCall(
    val at: Long,
    val provider: String,
    val model: String,
    val kind: String,
    val promptTokens: Int,
    val outputTokens: Int,
    val thoughtTokens: Int,
    val ok: Boolean,
    val error: String = "",
)

/** Running totals since the report was last cleared; kept apart from the list, which only holds the latest calls. */
data class AiTotals(val calls: Int = 0, val failed: Int = 0, val prompt: Long = 0, val output: Long = 0, val thought: Long = 0) {
    val tokens: Long get() = prompt + output + thought
}

/** What the AI features spent, as reported by the provider. Stored on this phone only. */
object AiUsage {
    private const val MAX_CALLS = 200
    private var prefs: SharedPreferences? = null

    private val _calls = MutableStateFlow<List<AiCall>>(emptyList())
    /** Newest first. */
    val calls: StateFlow<List<AiCall>> = _calls

    private val _totals = MutableStateFlow(AiTotals())
    val totals: StateFlow<AiTotals> = _totals

    fun install(context: Context) {
        val p = context.applicationContext.getSharedPreferences("yuki_ai_usage", Context.MODE_PRIVATE)
        prefs = p
        _calls.value = runCatching {
            val arr = JSONArray(p.getString("calls", "[]"))
            List(arr.length()) {
                val o = arr.getJSONObject(it)
                AiCall(
                    o.getLong("t"), o.optString("p"), o.optString("m"), o.optString("k"),
                    o.optInt("i"), o.optInt("o"), o.optInt("h"), o.optBoolean("ok", true), o.optString("e"),
                )
            }
        }.getOrDefault(emptyList())
        _totals.value = AiTotals(
            p.getInt("calls_n", 0), p.getInt("failed_n", 0),
            p.getLong("tok_in", 0L), p.getLong("tok_out", 0L), p.getLong("tok_think", 0L),
        )
    }

    @Synchronized
    fun record(call: AiCall) {
        _calls.value = (listOf(call) + _calls.value).take(MAX_CALLS)
        val t = _totals.value
        _totals.value = AiTotals(
            t.calls + 1, t.failed + if (call.ok) 0 else 1,
            t.prompt + call.promptTokens, t.output + call.outputTokens, t.thought + call.thoughtTokens,
        )
        save()
    }

    @Synchronized
    fun clear() {
        _calls.value = emptyList()
        _totals.value = AiTotals()
        save()
    }

    private fun save() {
        val arr = JSONArray()
        _calls.value.forEach {
            arr.put(
                JSONObject().put("t", it.at).put("p", it.provider).put("m", it.model).put("k", it.kind)
                    .put("i", it.promptTokens).put("o", it.outputTokens).put("h", it.thoughtTokens)
                    .put("ok", it.ok).put("e", it.error),
            )
        }
        val t = _totals.value
        prefs?.edit()
            ?.putString("calls", arr.toString())
            ?.putInt("calls_n", t.calls)?.putInt("failed_n", t.failed)
            ?.putLong("tok_in", t.prompt)?.putLong("tok_out", t.output)?.putLong("tok_think", t.thought)
            ?.apply()
    }
}
