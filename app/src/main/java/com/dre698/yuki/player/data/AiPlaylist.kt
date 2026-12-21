package com.dre698.yuki.player.data

import com.dre698.yuki.player.lyrics.AiClient
import com.dre698.yuki.player.lyrics.AiConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import kotlin.random.Random

/**
 * Lets the AI choose songs from the library for a request like "calm songs for a rainy evening". The AI only
 * sees a numbered list of titles, artists and genres and answers with numbers, so it can never invent a song.
 */
object AiPlaylist {
    private const val SAMPLE = 300
    private const val SAFE_SAMPLE = 150

    /**
     * Between [min] and [max] songs of [pool] that fit [prompt], best match first. The first [keepFirst] songs of the
     * pool are always shown to the AI; when the pool is bigger than the list the AI may see, the rest is the songs
     * played most plus a random pick. Throws when the AI fails or answers with nothing usable.
     */
    internal suspend fun pick(
        cfg: AiConfig,
        kind: String,
        prompt: String,
        pool: List<Song>,
        keepFirst: Int,
        plays: List<Play>,
        min: Int,
        max: Int,
    ): List<Song> = withContext(Dispatchers.IO) {
        if (pool.isEmpty()) throw IOException("No songs to choose from")
        val counts = plays.associate { it.id to it.count }
        val sample = sample(pool, keepFirst, counts, if (cfg.safe) SAFE_SAMPLE else SAMPLE)
        val want = min.coerceAtMost(sample.size)
        val answer = AiClient.ask(cfg, buildPrompt(prompt, sample, counts, plays, pool, want, max), kind, temperature = 0.7)
        val a = answer.indexOf('[')
        val b = answer.lastIndexOf(']')
        if (a < 0 || b < a) throw IOException("Unexpected AI response")
        val arr = JSONArray(answer.substring(a, b + 1))
        val picked = LinkedHashSet<Int>()
        for (i in 0 until arr.length()) {
            val n = arr.optInt(i, -1)
            if (n in sample.indices) picked += n
        }
        if (picked.isEmpty()) throw IOException("The AI returned no matching songs")
        picked.take(max).map { sample[it] }
    }

    /** "Title - Artist" queries for songs the AI knows that fit [prompt], to be looked up on a streaming service. */
    internal suspend fun suggest(cfg: AiConfig, kind: String, prompt: String, count: Int): List<String> = withContext(Dispatchers.IO) {
        val text = """
<task>Suggest $count real, released songs that fit the request, to make a playlist.</task>

<request>$prompt</request>

<rules>
- Output ONLY a JSON array of strings, each "Title - Artist", with no text or markdown.
- Only songs you are sure exist. Every song at most once, at most 3 by one artist unless the request is about an artist.
</rules>
""".trimIndent()
        val answer = AiClient.ask(cfg, text, kind, temperature = 0.7)
        val a = answer.indexOf('[')
        val b = answer.lastIndexOf(']')
        if (a < 0 || b < a) throw IOException("Unexpected AI response")
        val arr = JSONArray(answer.substring(a, b + 1))
        List(arr.length()) { arr.optString(it).trim() }.filter { it.isNotEmpty() }.distinct().take(count)
    }

    private fun sample(pool: List<Song>, keepFirst: Int, counts: Map<Long, Int>, cap: Int): List<Song> {
        if (pool.size <= cap) return pool
        val kept = pool.take(keepFirst.coerceAtMost(cap / 2))
        val rest = pool.drop(kept.size)
        val favourites = rest.filter { (counts[it.id] ?: 0) > 0 }.sortedByDescending { counts[it.id] }.take(cap / 3)
        val taken = (kept + favourites).mapTo(HashSet()) { it.id }
        val random = rest.filter { it.id !in taken }.shuffled(Random(System.currentTimeMillis())).take(cap - kept.size - favourites.size)
        return kept + favourites + random
    }

    private fun buildPrompt(
        request: String,
        sample: List<Song>,
        counts: Map<Long, Int>,
        plays: List<Play>,
        pool: List<Song>,
        min: Int,
        max: Int,
    ): String {
        val byId = pool.associateBy { it.id }
        val topArtists = plays.sortedByDescending { it.count }.mapNotNull { byId[it.id] }.take(30)
            .groupingBy { (it.artists.firstOrNull() ?: it.artist) }.eachCount().entries.sortedByDescending { it.value }.take(5).map { it.key }
        val topGenres = plays.sortedByDescending { it.count }.mapNotNull { byId[it.id]?.genre?.takeIf { g -> g.isNotBlank() } }.take(30)
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(4).map { it.key }
        val listener = if (topArtists.isEmpty()) "" else
            "\n<listener>Plays most: ${topArtists.joinToString(", ")}. Favourite genres: ${topGenres.joinToString(", ").ifEmpty { "unknown" }}.</listener>"
        val candidates = sample.mapIndexed { i, s ->
            JSONObject().put("n", i).put("t", s.title.take(40)).put("a", s.artist.take(25)).apply {
                if (s.genre.isNotBlank()) put("g", s.genre.take(15))
                val played = counts[s.id] ?: 0
                if (played > 0) put("p", played)
            }.toString()
        }.joinToString("\n")
        return """
<task>Pick songs from the candidate list that fit the request, to make a playlist.</task>

<request>$request</request>$listener

<rules>
- Choose between $min and $max songs, the best match first.
- Use ONLY the numbers n of the candidate list. Output ONLY a JSON array of numbers such as [12,4,87], with no text, labels or markdown.
- Every song at most once. Avoid more than 3 songs by one artist unless the request is about an artist.
- Judge mood and style from the title, artist and genre (t, a, g) using what you know about the songs. p is how often the listener played it.
</rules>

<candidates>
$candidates
</candidates>
""".trimIndent()
    }
}
