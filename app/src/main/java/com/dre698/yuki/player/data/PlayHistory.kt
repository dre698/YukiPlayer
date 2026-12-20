package com.dre698.yuki.player.data

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

/**
 * [ms] is the time actually listened to this song since time tracking began. [base] is how many of [count] came
 * before that, so their time can only be estimated from the song's length.
 */
data class Play(val id: Long, val count: Int, val at: Long, val ms: Long = 0L, val base: Int = 0)

/** What was listened to, newest first, plus the days with at least one play (for the streak). */
class PlayHistory(context: Context) {
    private val prefs = context.getSharedPreferences("yuki_history", Context.MODE_PRIVATE)

    private val _plays = MutableStateFlow(load())
    val plays: StateFlow<List<Play>> = _plays

    private var dayList: Set<Long> = days()

    private val _streak = MutableStateFlow(countStreak(dayList))
    val streak: StateFlow<Int> = _streak

    /** Plays per local calendar day (see [today]); counting starts from the version that added it. */
    private val _daily = MutableStateFlow(loadDaily("daily").mapValues { it.value.toInt() })
    val daily: StateFlow<Map<Long, Int>> = _daily

    /** Milliseconds listened per local calendar day, counted while music is actually playing. */
    private val _dailyMs = MutableStateFlow(loadDaily("daily_ms"))
    val dailyMs: StateFlow<Map<Long, Long>> = _dailyMs

    private var lastSave = 0L

    fun activeDays(): Int = dayList.size

    fun record(id: Long) {
        val old = _plays.value.firstOrNull { it.id == id }
        val play = Play(id, (old?.count ?: 0) + 1, System.currentTimeMillis(), old?.ms ?: 0L, old?.base ?: 0)
        _plays.value = (listOf(play) + _plays.value.filter { it.id != id }).take(MAX)
        val today = today()
        dayList = (dayList + today).sorted().takeLast(MAX_DAYS).toSet()
        _streak.value = countStreak(dayList)
        _daily.value = trim(_daily.value + (today to ((_daily.value[today] ?: 0) + 1)))
        persist()
    }

    /** Adds time spent listening to a song that was already recorded. Written out now and then, and on [flush]. */
    fun addListened(id: Long, ms: Long) {
        // A tick that arrives long after the last one means the process was frozen, not that music played.
        val add = ms.coerceIn(0L, MAX_TICK_MS)
        if (add == 0L || _plays.value.none { it.id == id }) return
        _plays.value = _plays.value.map { if (it.id == id) it.copy(ms = it.ms + add) else it }
        val today = today()
        _dailyMs.value = trim(_dailyMs.value + (today to ((_dailyMs.value[today] ?: 0L) + add)))
        if (SystemClock.elapsedRealtime() - lastSave > SAVE_EVERY_MS) persist()
    }

    fun flush() = persist()

    /**
     * Rebuilds what is derived from the saved plays and repairs the counters: unusable entries are dropped, the
     * active days include every day that has a play or listening time, and the streak is counted again.
     * Plays and listening time are never removed. Returns true if anything had to be repaired.
     */
    fun recalculate(): Boolean {
        val oldPlays = _plays.value
        val oldDays = dayList
        val oldDaily = _daily.value
        val oldMs = _dailyMs.value

        val plays = oldPlays
            .filter { it.count > 0 }
            .map { it.copy(ms = it.ms.coerceAtLeast(0L), base = it.base.coerceIn(0, it.count)) }
        val daily = trim(oldDaily.filterValues { it > 0 })
        val ms = trim(oldMs.filterValues { it > 0L })
        val days = (oldDays + daily.keys + ms.keys).sorted().takeLast(MAX_DAYS).toSet()

        _plays.value = plays
        _daily.value = daily
        _dailyMs.value = ms
        dayList = days
        _streak.value = countStreak(days)
        persist()
        return plays != oldPlays || daily != oldDaily || ms != oldMs || days != oldDays
    }

    /** Reads everything again, after a restore wrote the preferences. */
    fun reload() {
        _plays.value = load()
        dayList = days()
        _streak.value = countStreak(dayList)
        _daily.value = loadDaily("daily").mapValues { it.value.toInt() }
        _dailyMs.value = loadDaily("daily_ms")
    }

    private fun <T> trim(map: Map<Long, T>): Map<Long, T> =
        map.entries.sortedBy { it.key }.takeLast(MAX_DAYS).associate { it.key to it.value }

    private fun persist() {
        val arr = JSONArray()
        _plays.value.forEach {
            arr.put(JSONObject().put("i", it.id).put("c", it.count).put("a", it.at).put("m", it.ms).put("b", it.base))
        }
        prefs.edit()
            .putString("plays", arr.toString())
            .putString("days", dayList.joinToString(","))
            .putString("daily", _daily.value.entries.joinToString(",") { "${it.key}:${it.value}" })
            .putString("daily_ms", _dailyMs.value.entries.joinToString(",") { "${it.key}:${it.value}" })
            .apply()
        lastSave = SystemClock.elapsedRealtime()
    }

    private fun load(): List<Play> = runCatching {
        val arr = JSONArray(prefs.getString("plays", "[]"))
        List(arr.length()) {
            val o = arr.getJSONObject(it)
            val count = o.getInt("c")
            // Entries from before time tracking have no "b": all of their plays are estimated.
            Play(o.getLong("i"), count, o.getLong("a"), o.optLong("m", 0L), if (o.has("b")) o.getInt("b") else count)
        }
    }.getOrDefault(emptyList())

    private fun loadDaily(key: String): Map<Long, Long> = prefs.getString(key, "").orEmpty().split(',').mapNotNull {
        val (d, c) = it.split(':').takeIf { p -> p.size == 2 } ?: return@mapNotNull null
        val day = d.toLongOrNull() ?: return@mapNotNull null
        val value = c.toLongOrNull() ?: return@mapNotNull null
        day to value
    }.toMap()

    private fun days(): Set<Long> = prefs.getString("days", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.toSet()

    /** Local calendar day number. */
    fun today(): Long {
        val now = System.currentTimeMillis()
        return (now + TimeZone.getDefault().getOffset(now)) / 86_400_000L
    }

    /** Consecutive days up to today; yesterday still counts, the streak isn't lost until today ends. */
    private fun countStreak(days: Set<Long>): Int {
        var day = today()
        if (day !in days) day--
        var n = 0
        while (day in days) {
            n++
            day--
        }
        return n
    }

    private companion object {
        const val MAX = 500
        const val MAX_DAYS = 400
        const val MAX_TICK_MS = 10_000L
        const val SAVE_EVERY_MS = 30_000L
    }
}
