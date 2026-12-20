package com.dre698.yuki.player.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlin.random.Random

/**
 * The daily mix: built from what was listened to, then kept for the rest of the day so it doesn't reshuffle every
 * time a song is played. It blends favourites (the very top ones already live in "Your Mix"), songs by the most
 * played artists that haven't been heard for a week, unheard songs in the favourite genres, and plain discoveries.
 */
object DailyMix {
    private const val SIZE = 30
    private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
    /** Below this the library is probably still loading, so the result is not kept. */
    private const val MIN_POOL = 20

    /** Goes up when the mix is regenerated, so screens showing it pick it up again. */
    var version by mutableIntStateOf(0)
        private set

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("yuki_daily_mix", Context.MODE_PRIVATE)

    /** Keeps [songs] as the mix of [day], for example after the AI refined it. */
    fun override(context: Context, day: Long, songs: List<Song>) {
        prefs(context).edit().putLong("day", day).putString("ids", songs.joinToString(",") { it.id.toString() }).apply()
        version++
    }

    /** Throws away today's mix and builds a different one; it is kept for the rest of the day again. */
    fun regenerate(context: Context) {
        val prefs = prefs(context)
        prefs.edit().putInt("salt", prefs.getInt("salt", 0) + 1).remove("day").remove("ids").apply()
        version++
    }

    fun get(context: Context, pool: List<Song>, plays: List<Play>, day: Long): List<Song> {
        if (pool.isEmpty()) return emptyList()
        val prefs = prefs(context)
        val salt = prefs.getInt("salt", 0)
        val byId = pool.associateBy { it.id }
        if (prefs.getLong("day", -1L) == day) {
            val ids = prefs.getString("ids", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
            val kept = ids.mapNotNull { byId[it] }
            // Songs may have been deleted since; start over if too much of the list is gone.
            if (ids.isNotEmpty() && kept.size >= ids.size * 0.6) return kept
        }
        val mix = generate(pool, plays, day, salt)
        if (pool.size >= MIN_POOL) {
            prefs.edit().putLong("day", day).putString("ids", mix.joinToString(",") { it.id.toString() }).apply()
        }
        return mix
    }

    private fun Song.mainArtist(): String = (artists.firstOrNull() ?: artist).lowercase()

    internal fun generate(pool: List<Song>, plays: List<Play>, day: Long, salt: Int = 0): List<Song> {
        val rnd = Random(day * 7919L + 13L + salt * 104729L)
        val byId = pool.associateBy { it.id }
        val playedIds = plays.map { it.id }.toHashSet()
        val lastPlayed = plays.associate { it.id to it.at }
        val ranked = plays.sortedByDescending { it.count }.mapNotNull { byId[it.id] }
        val taken = HashSet<Long>()

        val favourites = ranked.drop(8).take(32).shuffled(rnd).take(7)
        taken += favourites.map { it.id }

        val artistWeight = HashMap<String, Int>()
        for (p in plays) {
            val song = byId[p.id] ?: continue
            artistWeight.merge(song.mainArtist(), p.count, Int::plus)
        }
        val topArtists = artistWeight.entries.sortedByDescending { it.value }.take(6).map { it.key }.toHashSet()
        val staleBefore = System.currentTimeMillis() - WEEK_MS
        val rediscover = pool
            .filter { it.id !in taken && it.mainArtist() in topArtists && (lastPlayed[it.id] ?: 0L) < staleBefore }
            .shuffled(rnd)
            .take(11)
        taken += rediscover.map { it.id }

        val topGenres = ranked.take(30).map { it.genre }.filter { it.isNotBlank() }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3).map { it.key }.toHashSet()
        val unheard = pool.filter { it.id !in taken && it.id !in playedIds }
        val sameGenre = unheard.filter { it.genre in topGenres }.shuffled(rnd).take(5)
        taken += sameGenre.map { it.id }
        val discovery = unheard.filter { it.id !in taken }.shuffled(rnd).take(7)
        taken += discovery.map { it.id }

        val rest = pool.filter { it.id !in taken }.shuffled(rnd)
        return (favourites + rediscover + sameGenre + discovery + rest)
            .distinctBy { it.id }
            .take(SIZE)
            .shuffled(Random(day + 99L + salt * 31L))
    }
}
