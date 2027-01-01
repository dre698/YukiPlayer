package com.dre698.yuki.player.lyrics

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import com.dre698.yuki.player.data.AppSettings
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.awaitAll
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

sealed interface LyricsUi {
    data object Idle : LyricsUi
    data object Loading : LyricsUi
    data class Ready(val lyrics: Lyrics) : LyricsUi
    data object NotFound : LyricsUi
    data object Error : LyricsUi
}

/**
 * Resolution order: manually saved/chosen file -> local cache (a previous fetch) -> the user's
 * lyrics-source priority order (settings.lyricsSourceOrder, see [LyricsSourceCatalog]), which
 * interleaves the local sidecar file with the online providers and races them in parallel,
 * keeping the result from whichever ranks highest. Everything found online is cached.
 */
class LyricsRepository(private val context: Context, private val settings: AppSettings) {

    private val root = File(context.filesDir, "lyrics")
    private val manualDir = File(root, "manual")
    private val cacheDir = File(root, "cache")
    private val romanDir = File(root, "roman")
    private val transDir = File(root, "trans")
    private val sources = LyricsSources(context)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        manualDir.mkdirs()
        cacheDir.mkdirs()
        romanDir.mkdirs()
        transDir.mkdirs()
    }

    suspend fun load(song: Song, force: Boolean): LyricsUi = withContext(Dispatchers.IO) {
        if (!force) {
            // Saved lyrics short-circuit only while they rank first; lower down they join the race below.
            val order = LyricsSourceCatalog.normalize(settings.lyricsSourceOrder.flow.value)
            if (order.first() == LyricsSourceCatalog.SAVED) {
                readStored(manualDir, song)?.let { return@withContext LyricsUi.Ready(it) }
            }
            // A memoized previous fetch always short-circuits; it already reflects whatever the
            // priority order produced the last time this song was resolved. Reordering the
            // settings, or dropping a new sidecar file next to the song, applies on the next
            // actual resolution (a refetch, or after clearing the lyrics cache).
            readStored(cacheDir, song)?.let { return@withContext LyricsUi.Ready(it) }
            if (negativeFresh(song)) return@withContext LyricsUi.NotFound
            if (!settings.fetchOnline.flow.value) {
                for (id in order) {
                    val offline = when (id) {
                        LyricsSourceCatalog.SAVED -> readStored(manualDir, song)
                        LyricsSourceCatalog.LOCAL -> readSidecar(song)
                        else -> null
                    }
                    if (offline != null) return@withContext LyricsUi.Ready(offline)
                }
                return@withContext LyricsUi.NotFound
            }
        }
        fetchOnline(song, includeSaved = !force)
    }

    /** Imports a user-chosen .ttml/.lrc/.txt file and makes it the lyrics for [song]. */
    suspend fun importFrom(song: Song, uri: Uri): Lyrics? = withContext(Dispatchers.IO) {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull() ?: return@withContext null
        val isTtml = text.trimStart().startsWith("<") && text.contains("<tt", ignoreCase = true)
        val lyrics = if (isTtml) TtmlParser.parse(text, "Chosen file") else LrcParser.parse(text, "Chosen file")
        if (lyrics == null) return@withContext null
        deleteStored(manualDir, song)
        File(manualDir, "${song.id}.${if (isTtml) "ttml" else "lrc"}").writeText(text)
        setOrigin(manualDir, song, "Chosen file")
        // Drop the older fetch so the saved file takes part in the next resolution whatever its rank.
        deleteStored(cacheDir, song)
        File(cacheDir, "${song.id}.none").delete()
        lyrics
    }

    /** Stores lyrics edited in the app. Files next to the song are not touched. */
    suspend fun saveEdited(song: Song, lines: List<LyricLine>, synced: Boolean): Boolean = withContext(Dispatchers.IO) {
        val (ext, text) = serializeLyrics(lines, synced)
        val savedFirst = LyricsSourceCatalog.normalize(settings.lyricsSourceOrder.flow.value).first() == LyricsSourceCatalog.SAVED
        // Read before the old files go: an edit keeps the source of what was on screen.
        val from = (if (savedFirst) listOf(manualDir, cacheDir) else listOf(cacheDir, manualDir))
            .firstOrNull { hasStored(it, song) }?.let { origin(it, song) }
        runCatching {
            deleteStored(manualDir, song)
            File(manualDir, "${song.id}.$ext").writeText(text)
            setOrigin(manualDir, song, from)
            // Also as the cached result, so the edit shows even when saved files don't rank first.
            deleteStored(cacheDir, song)
            File(cacheDir, "${song.id}.$ext").writeText(text)
            setOrigin(cacheDir, song, from)
            File(cacheDir, "${song.id}.none").delete()
        }.isSuccess
    }

    /**
     * Imports the .ttml/.lrc files that sit next to [songs] (same name, or "Artist - Title") as saved
     * lyrics, so they stay even if the file is moved. Songs that already have saved or fetched
     * lyrics are left alone. Returns how many songs got lyrics.
     */
    suspend fun scanLocal(songs: List<Song>): Int = withContext(Dispatchers.IO) {
        val gate = Semaphore(8)
        coroutineScope {
            songs.map { song -> async { gate.withPermit { if (importSidecar(song)) 1 else 0 } } }.awaitAll().sum()
        }
    }

    private fun hasStored(dir: File, song: Song) = EXTS.any { File(dir, "${song.id}.$it").isFile }

    private fun importSidecar(song: Song): Boolean {
        val path = song.path ?: return false
        if (song.videoId != null || hasStored(manualDir, song) || hasStored(cacheDir, song)) return false
        val base = path.substringBeforeLast('.', path)
        val artist = song.artist.trim().takeUnless { it.isEmpty() || it == "Unknown artist" }
        val named = File(File(path).parentFile, (if (artist != null) "$artist - ${song.title}" else song.title).replace(Regex("[\\\\/:*?\"<>|]"), "_"))
        for (stem in listOf(base, named.path)) {
            for (ext in listOf("ttml", "lrc")) {
                val f = File("$stem.$ext")
                val text = runCatching { if (f.isFile) f.readText() else null }.getOrNull() ?: continue
                val parsed = if (ext == "ttml") TtmlParser.parse(text, "Saved file") else LrcParser.parse(text, "Saved file")
                if (parsed == null) continue
                val saved = runCatching { File(manualDir, "${song.id}.$ext").writeText(text) }.isSuccess
                if (!saved) return false
                setOrigin(manualDir, song, "Local file")
                File(cacheDir, "${song.id}.none").delete()
                return true
            }
        }
        return false
    }

    /** Deletes every saved lyric (imported, kept or auto-scanned); fetched ones are untouched. Returns how many songs lost theirs. */
    suspend fun clearSaved(): Int = withContext(Dispatchers.IO) {
        val ids = HashSet<String>()
        manualDir.listFiles()?.forEach { f ->
            if (f.isFile && f.delete()) ids.add(f.name.substringBefore('.'))
        }
        ids.size
    }

    /** Deletes every cached (fetched) lyric; files the user chose or saved are kept. */
    suspend fun clearCache() = withContext(Dispatchers.IO) {
        cacheDir.listFiles()?.forEach { it.delete() }
        romanDir.listFiles()?.forEach { it.delete() }
        transDir.listFiles()?.forEach { it.delete() }
    }

    /** Removes the saved file and cached lyrics for [song]. */
    suspend fun clear(song: Song) = withContext(Dispatchers.IO) {
        deleteStored(manualDir, song)
        deleteStored(cacheDir, song)
        File(cacheDir, "${song.id}.none").delete()
        File(romanDir, "${song.id}.json").delete()
        transDir.listFiles { f -> f.name.startsWith("${song.id}_") }?.forEach { it.delete() }
    }

    /** Raw file content (extension, text) currently backing [song]'s lyrics, if any. */
    suspend fun raw(song: Song): Pair<String, String>? = withContext(Dispatchers.IO) {
        val savedFirst = LyricsSourceCatalog.normalize(settings.lyricsSourceOrder.flow.value).first() == LyricsSourceCatalog.SAVED
        for (dir in if (savedFirst) listOf(manualDir, cacheDir) else listOf(cacheDir, manualDir)) {
            for (ext in EXTS) {
                val f = File(dir, "${song.id}.$ext")
                if (f.isFile) runCatching { f.readText() }.getOrNull()?.let { return@withContext ext to it }
            }
        }
        null
    }

    /** Moves fetched lyrics to the permanent folder so clearing the cache or refetching leaves them alone. */
    suspend fun keep(song: Song): Boolean = withContext(Dispatchers.IO) {
        for (ext in EXTS) {
            val f = File(cacheDir, "${song.id}.$ext")
            if (!f.isFile) continue
            deleteStored(manualDir, song)
            setOrigin(manualDir, song, origin(cacheDir, song))
            return@withContext runCatching { f.copyTo(File(manualDir, f.name), overwrite = true); true }.getOrDefault(false)
        }
        File(manualDir, "${song.id}.ttml").isFile || File(manualDir, "${song.id}.lrc").isFile || File(manualDir, "${song.id}.txt").isFile
    }

    suspend fun exportTo(song: Song, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val (_, text) = raw(song) ?: return@withContext false
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
        }.getOrDefault(false)
    }

    /**
     * Writes the lyrics currently backing [song] as a .ttml/.lrc/.txt file: next to the song file
     * with the same name for local songs, or into Music/Yuki Player/Saved Lyrics for streamed
     * ones. Returns the written file, or null when there is nothing to export or writing failed.
     */
    suspend fun exportAuto(song: Song): File? = withContext(Dispatchers.IO) {
        val (ext, text) = raw(song) ?: return@withContext null
        val target = exportTarget(song, ext)
        runCatching {
            target.parentFile?.mkdirs()
            target.writeText(text)
            target
        }.getOrNull()
    }

    private fun exportTarget(song: Song, ext: String): File {
        val path = song.path
        if (song.videoId == null && path != null) return File(path.substringBeforeLast('.', path) + ".$ext")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Yuki Player/Saved Lyrics")
        val artist = song.artist.trim().takeUnless { it.isEmpty() || it == "Unknown artist" }
        val name = (if (artist != null) "$artist - ${song.title}" else song.title).replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return File(dir, "$name.$ext")
    }

    // ---- romanization ------------------------------------------------------------------

    /**
     * Fills in readings for the lines of a Japanese song that the offline transliterator cannot
     * do (kanji) or does poorly (particles, long vowels). Returns null when nothing changed.
     */
    suspend fun romanizeOnline(song: Song, lyrics: Lyrics): Lyrics? = withContext(Dispatchers.IO) {
        val idx = Romanizer.onlineCandidates(lyrics.lines)
        if (idx.isEmpty()) return@withContext null
        val file = File(romanDir, "${song.id}.json")
        val known = HashMap<String, String>()
        runCatching {
            val o = JSONObject(file.readText())
            o.keys().forEach { known[it] = o.getString(it) }
        }
        val missing = idx.map { lyrics.lines[it].text }.distinct().filter { it !in known }
        if (missing.isNotEmpty()) {
            val gate = Semaphore(3)
            val results = missing.map { text ->
                ioScope.async {
                    gate.withPermit { text to runCatching { RomanizeOnline.japanese(text) }.getOrNull() }
                }
            }.awaitAll()
            var changed = false
            for ((t, r) in results) if (!r.isNullOrBlank()) { known[t] = r; changed = true }
            if (changed) runCatching { file.writeText(JSONObject(known as Map<*, *>).toString()) }
        }
        var any = false
        val lines = lyrics.lines.mapIndexed { i, l ->
            val r = if (i in idx) known[l.text] else null
            if (r != null && r != l.romanization) {
                any = true
                l.copy(romanization = r, romanizationGenerated = true)
            } else l
        }
        if (!any) null else Lyrics(lines, lyrics.synced, lyrics.instrumental, lyrics.provider)
    }

    sealed interface TranslateResult {
        /** [note] is set when the AI translator failed and Google Translate was used instead. */
        class Done(val lines: Map<Int, String>, val engine: String, val note: String? = null) : TranslateResult
        data object SameLanguage : TranslateResult
        data object Failed : TranslateResult
    }

    private fun aiConfig(): AiConfig? = AiConfig.from(settings)

    /** Name of the translator the settings currently select, as shown to the user. */
    internal fun engineLabel(ai: AiConfig? = aiConfig()): String = if (ai != null) "AI · ${ai.model}" else GOOGLE

    /** Cache tag per engine and model, so a saved translation is never credited to another one. */
    private fun cacheTag(ai: AiConfig?) = if (ai != null) "ai2_" + ai.model.replace(Regex("[^A-Za-z0-9._-]"), "_") + ai.styleTag else "g"

    private fun transFile(song: Song, lang: String, tag: String) = File(transDir, "${song.id}_${lang}_$tag.json")

    private fun readKnown(file: File): HashMap<String, String> {
        val known = HashMap<String, String>()
        runCatching {
            val o = JSONObject(file.readText())
            o.keys().forEach { known[it] = o.getString(it) }
        }
        return known
    }

    private fun saveKnown(file: File, known: Map<String, String>) {
        runCatching { file.writeText(JSONObject(known as Map<*, *>).toString()) }
    }

    /** Text of the ad-lib sung alongside [line] without its brackets, or null when it has none worth translating. */
    private fun adLibOf(line: LyricLine): String? =
        line.background?.text?.trim('(', ')', ' ')?.takeIf { t -> t.any { it.isLetter() } }

    /** Every text to translate for the lines [idx]: the line itself and its ad-lib, each once. */
    private fun sourceTexts(lyrics: Lyrics, idx: List<Int>): List<String> =
        idx.flatMap { listOfNotNull(lyrics.lines[it].text, adLibOf(lyrics.lines[it])) }.distinct()

    /** The saved translation of a line; with an ad-lib it reads "main (ad-lib)", which the lyrics view splits again. */
    private fun translationOf(known: Map<String, String>, line: LyricLine): String? {
        val main = known[line.text]?.takeIf { it.isNotBlank() } ?: return null
        val adLib = adLibOf(line)?.let { known[it] }?.takeIf { it.isNotBlank() }
        return if (adLib != null) "$main ($adLib)" else main
    }

    private fun collect(known: Map<String, String>, lyrics: Lyrics, idx: List<Int>, engine: String): TranslateResult {
        val out = HashMap<Int, String>()
        for (i in idx) translationOf(known, lyrics.lines[i])?.let { out[i] = it }
        return if (out.isEmpty()) TranslateResult.SameLanguage else TranslateResult.Done(out, engine)
    }

    /** Left when the AI failed and Google's result was saved, so loading the song again does not spend tokens. */
    private fun failMark(song: Song, lang: String, ai: AiConfig) = File(transDir, "${song.id}_${lang}_${cacheTag(ai)}.failed")

    /** Which engine the saved translation of [song] comes from. */
    fun cachedLabel(song: Song, lang: String): String {
        val ai = aiConfig()
        return if (ai != null && failMark(song, lang, ai).isFile) GOOGLE else engineLabel(ai)
    }

    /** Translation saved earlier for [song] by the engine now in use, by line index; no network. */
    suspend fun cachedTranslation(song: Song, lyrics: Lyrics, lang: String): Map<Int, String>? = withContext(Dispatchers.IO) {
        val ai = aiConfig()
        val failed = ai != null && failMark(song, lang, ai).isFile
        val known = readKnown(transFile(song, lang, cacheTag(if (failed) null else ai)))
        if (known.isEmpty() || SAME_LANGUAGE in known) return@withContext null
        // A translation saved before ad-libs were translated lacks them: translate again, only the missing texts.
        if (lyrics.lines.any { l -> adLibOf(l)?.let { it !in known } == true }) return@withContext null
        val out = HashMap<Int, String>()
        lyrics.lines.forEachIndexed { i, l -> translationOf(known, l)?.let { out[i] = it } }
        if (out.isEmpty()) null else out
    }

    /**
     * Translates every line of [lyrics] into [lang] (the app language) and saves the result per song,
     * language and engine. With an API key set the AI translator is used and Google Translate only
     * backs it up when it fails; without one Google Translate is used. Lyrics already in [lang] give
     * [TranslateResult.SameLanguage] (remembered, so they are not checked again).
     */
    suspend fun translateOnline(song: Song, lyrics: Lyrics, lang: String): TranslateResult = withContext(Dispatchers.IO) {
        val idx = lyrics.lines.indices.filter { lyrics.lines[it].text.any { c -> c.isLetter() } }
        if (idx.isEmpty()) return@withContext TranslateResult.SameLanguage
        var note: String? = null
        val ai = aiConfig()
        if (ai != null) {
            try {
                return@withContext viaAi(song, lyrics, idx, lang, ai).also { failMark(song, lang, ai).delete() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note = e.message ?: e.javaClass.simpleName
            }
        }
        val r = viaGoogle(song, lyrics, idx, lang)
        if (ai != null && r is TranslateResult.Done) runCatching { failMark(song, lang, ai).createNewFile() }
        if (note != null && r is TranslateResult.Done) TranslateResult.Done(r.lines, r.engine, note) else r
    }

    private fun viaAi(song: Song, lyrics: Lyrics, idx: List<Int>, lang: String, ai: AiConfig): TranslateResult {
        val file = transFile(song, lang, cacheTag(ai))
        val known = readKnown(file)
        if (SAME_LANGUAGE in known) return TranslateResult.SameLanguage
        val missing = sourceTexts(lyrics, idx).filter { it !in known }
        if (missing.isNotEmpty()) {
            val out = AiTranslator.translate(ai, missing, lang)
            if (out == null) {
                saveKnown(file, mapOf(SAME_LANGUAGE to ""))
                return TranslateResult.SameLanguage
            }
            // In safe token mode only the first lines were sent; the rest stay unknown so they can be translated later.
            out.forEachIndexed { i, text -> known[missing[i]] = text.takeUnless { it.equals(missing[i], ignoreCase = true) }.orEmpty() }
            saveKnown(file, known)
        }
        return collect(known, lyrics, idx, engineLabel(ai))
    }

    private suspend fun viaGoogle(song: Song, lyrics: Lyrics, idx: List<Int>, lang: String): TranslateResult {
        val file = transFile(song, lang, cacheTag(null))
        val known = readKnown(file)
        if (SAME_LANGUAGE in known) return TranslateResult.SameLanguage
        if (known.isEmpty()) {
            // One request on a sample tells whether the song is already in the target language.
            val sample = idx.take(6).joinToString("\n") { lyrics.lines[it].text }
            val probe = runCatching { TranslateOnline.translate(sample, lang) }.getOrNull() ?: return TranslateResult.Failed
            if (probe.source == lang) {
                saveKnown(file, mapOf(SAME_LANGUAGE to ""))
                return TranslateResult.SameLanguage
            }
        }
        val missing = sourceTexts(lyrics, idx).filter { it !in known }
        if (missing.isNotEmpty()) {
            val gate = Semaphore(4)
            val results = missing.map { text ->
                ioScope.async {
                    gate.withPermit { text to runCatching { TranslateOnline.translate(text, lang) }.getOrNull() }
                }
            }.awaitAll()
            // A failed request fails the run, so a half-translated song is never saved.
            if (results.any { it.second == null }) return TranslateResult.Failed
            for ((t, r) in results) {
                r ?: continue
                known[t] = if (r.source == lang || r.text.equals(t, ignoreCase = true)) "" else r.text
            }
            saveKnown(file, known)
        }
        return collect(known, lyrics, idx, GOOGLE)
    }

    // ---- local sources -----------------------------------------------------------------

    /** Where the stored lyrics in [dir] first came from, kept in a small .src file beside them. */
    private fun origin(dir: File, song: Song): String? =
        runCatching { File(dir, "${song.id}.src").readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }

    private fun setOrigin(dir: File, song: Song, value: String?) {
        if (value != null) runCatching { File(dir, "${song.id}.src").writeText(value) }
    }

    private fun readStored(dir: File, song: Song): Lyrics? {
        for (ext in EXTS) {
            val f = File(dir, "${song.id}.$ext")
            if (!f.isFile) continue
            val text = runCatching { f.readText() }.getOrNull() ?: continue
            val kind = if (dir == manualDir) "Saved file" else "Cached"
            val label = origin(dir, song)?.let { "$kind · $it" } ?: kind
            val parsed = when (ext) {
                "ttml" -> TtmlParser.parse(text, label)
                "lrc" -> LrcParser.parse(text, label)
                else -> Lyrics.plain(text, label)
            }
            if (parsed != null) return parsed
        }
        return null
    }

    /** Best effort: scoped storage often hides non-media files, so a chosen file is the reliable path. */
    private fun readSidecar(song: Song): Lyrics? {
        val path = song.path ?: return null
        val base = path.substringBeforeLast('.', path)
        for (ext in listOf("ttml", "lrc")) {
            val f = File("$base.$ext")
            val text = runCatching { if (f.isFile) f.readText() else null }.getOrNull() ?: continue
            val parsed = if (ext == "ttml") TtmlParser.parse(text, "Local file") else LrcParser.parse(text, "Local file")
            if (parsed != null) return parsed
        }
        return null
    }

    private fun deleteStored(dir: File, song: Song) {
        for (ext in EXTS) File(dir, "${song.id}.$ext").delete()
        File(dir, "${song.id}.src").delete()
    }

    private fun negativeFresh(song: Song): Boolean {
        val f = File(cacheDir, "${song.id}.none")
        return f.isFile && System.currentTimeMillis() - f.lastModified() < NEGATIVE_TTL_MS
    }

    private fun store(song: Song, ext: String, text: String, from: String) {
        deleteStored(cacheDir, song)
        File(cacheDir, "${song.id}.none").delete()
        runCatching { File(cacheDir, "${song.id}.$ext").writeText(text) }
        setOrigin(cacheDir, song, from.takeIf { it.isNotEmpty() })
    }

    // ---- online ------------------------------------------------------------------------

    /**
     * The local sidecar file plus the online providers, in the order [order] says (unknown or
     * missing ids are normalized against [LyricsSourceCatalog] first) — filtered down to TTML
     * providers only when [includeTtml] is on, and to the local file alone when [onlineOk] is
     * false (nothing to search online for).
     */
    private fun raceSources(song: Song, order: List<String>, includeTtml: Boolean, onlineOk: Boolean, includeSaved: Boolean): List<Source> {
        val local = Source("Local file", false) { _ -> readSidecar(song)?.let { Found(it, null, null) } }
        val saved = Source("Saved file", false) { _ -> readStored(manualDir, song)?.let { Found(it, null, null) } }
        val all = sources.byId() + (LyricsSourceCatalog.LOCAL to local) + (LyricsSourceCatalog.SAVED to saved)
        val ids = LyricsSourceCatalog.normalize(order)
            .filter { includeTtml || it !in LyricsSourceCatalog.TTML_IDS }
            .filter { includeSaved || it != LyricsSourceCatalog.SAVED }
            .filter { onlineOk || it == LyricsSourceCatalog.LOCAL || it == LyricsSourceCatalog.SAVED }
        return ids.mapNotNull { all[it] }
    }

    private suspend fun fetchOnline(song: Song, includeSaved: Boolean = true): LyricsUi {
        val q = completed(song, queryFor(song))
        val avoidCensored = settings.avoidCensored.flow.value
        sources.avoidCensored = avoidCensored
        val wordFirst = settings.preferTtml.flow.value
        val list = raceSources(song, settings.lyricsSourceOrder.flow.value, wordFirst, q.title.isNotEmpty(), includeSaved)
        if (list.isEmpty()) return LyricsUi.NotFound
        val tasks: List<Deferred<Result<Found?>>> = list.map { s -> ioScope.async { runCatching { search(s, q) } } }
        var failed = false
        val found = arrayOfNulls<Found>(list.size)
        try {
            val deadline = SystemClock.elapsedRealtime() + RESOLVE_TIMEOUT_MS
            for (i in list.indices) {
                val left = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
                val res = withTimeoutOrNull(left) { tasks[i].await() }
                if (res == null) {
                    if (list[i].core) failed = true
                    continue
                }
                res.onSuccess { f ->
                    android.util.Log.i("Lyrics", "${list[i].name}: " + (f?.lyrics?.let { "${it.provider}, words=${it.wordSynced}" } ?: "none"))
                    if (f != null && fits(q, f.lyrics)) found[i] = f
                }
                    .onFailure { e ->
                        if (e is CancellationException) throw e
                        android.util.Log.w("Lyrics", "${list[i].name} failed", e)
                        if (list[i].core) failed = true
                    }
                // The user's priority order decides the winner (see settings.lyricsSourceOrder), so
                // stop as soon as the highest-ranked usable hit arrives. With word-synced lyrics
                // preferred, a line-only online hit is not final: lower sources may still have
                // per-word timing. The user's own files (saved, local) always end the search.
                val hit = found[i]
                val own = list[i].name == "Saved file" || list[i].name == "Local file"
                if (hit != null && !(avoidCensored && LyricsSources.censored(hit.lyrics)) &&
                    (own || !wordFirst || hit.lyrics.wordSynced)
                ) break
            }
        } finally {
            tasks.forEach { it.cancel() }
        }
        // First hit in priority order wins; a censored one is kept only as a last resort when
        // "Avoid censored lyrics" is on and nothing further down the order was clean.
        val usable = found.filterNotNull()
        val clean = usable.filter { !(avoidCensored && LyricsSources.censored(it.lyrics)) }
        // Per-word timing first (when preferred), otherwise line timing, each in priority order.
        fun pick(pool: List<Found>): Found? =
            (if (wordFirst) pool.firstOrNull { it.lyrics.wordSynced } else null) ?: pool.firstOrNull()
        val best = pick(clean) ?: pick(usable)
        if (best != null) {
            if (best.ext != null && best.raw != null) store(song, best.ext, best.raw, best.lyrics.provider)
            return LyricsUi.Ready(best.lyrics)
        }
        if (failed) return LyricsUi.Error
        runCatching { File(cacheDir, "${song.id}.none").writeText("") }
        return LyricsUi.NotFound
    }

    /**
     * Runs [source] with the tags as they are; on a miss, retries with each artist name on its own and
     * no album, since a file tag often lists the franchise, the unit and every singer in one string.
     */
    private suspend fun search(source: Source, q: Query): Found? {
        if (source.name == "Saved file" || source.name == "Local file") return source.run(q)
        val first = runCatching { source.run(q) }
        first.getOrNull()?.let { return it }
        val retries = coroutineScope {
            alternates(q).map { alt -> async { runCatching { source.run(alt) }.getOrNull() } }.awaitAll()
        }
        return retries.firstNotNullOfOrNull { it } ?: first.getOrThrow()
    }

    private fun alternates(q: Query): List<Query> {
        if (q.artist.isEmpty()) return emptyList()
        val names = q.artist.split(ARTIST_NAMES).map { it.trim() }.filter { it.length >= 2 }.take(3)
        return (listOf(q.artist) + names).map { Query(it, q.title, "", q.durationSec) }.distinct().filter { it != q }
    }

    private fun fits(q: Query, lyrics: Lyrics): Boolean {
        if (q.durationSec <= 0 || !lyrics.synced || lyrics.lines.isEmpty()) return true
        return lyrics.lines.last().time / 1000 <= q.durationSec + LATE_LYRICS_SECONDS
    }

    /**
     * Streamed songs are often listed without their album or length. Providers need the length to
     * match a track whose artist is written in another script, so ask YouTube Music for both first.
     */
    private suspend fun completed(song: Song, q: Query): Query {
        val videoId = song.videoId ?: return q
        if (!settings.fetchOnline.flow.value) return q
        var album = q.album
        var seconds = q.durationSec
        if (seconds <= 0) {
            seconds = ask { context.yuki.yt.durationOf(videoId) }?.let { (it / 1000).toInt() } ?: 0
        }
        if (album.isEmpty()) {
            album = ask { context.yuki.yt.albumOf(song)?.second }?.takeUnless { it == NO_ALBUM }.orEmpty()
        }
        return Query(q.artist, q.title, album, seconds)
    }

    private suspend fun <T> ask(block: suspend () -> T): T? = try {
        withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { block() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun queryFor(song: Song): Query {
        var artist = song.artist.takeUnless { it == "Unknown artist" }.orEmpty().trim()
        var title = song.title.replace(AUDIO_EXT, "").replace('_', ' ').trim()
        if (artist.isEmpty()) {
            val dash = title.indexOf(" - ")
            if (dash > 0) {
                artist = title.substring(0, dash).trim()
                title = title.substring(dash + 3).trim()
            }
        }
        title = title.replace(DECORATION, "").trim()
        val album = song.album.takeUnless { it == "Unknown album" || it == NO_ALBUM }.orEmpty()
        return Query(artist, title, album, (song.durationMs / 1000).toInt())
    }

    companion object {
        private val EXTS = listOf("ttml", "lrc", "txt")
        private const val LATE_LYRICS_SECONDS = 20
        private const val RESOLVE_TIMEOUT_MS = 12_000L
        private const val LOOKUP_TIMEOUT_MS = 6_000L
        /** What the YouTube Music parser puts in place of a missing album. */
        private const val NO_ALBUM = "YouTube Music"
        const val GOOGLE = "Google Translate"
        private const val SAME_LANGUAGE = "\u0000same"
        private const val NEGATIVE_TTL_MS = 7L * 24 * 3600 * 1000

        private val ARTIST_NAMES = Regex("""[,、，;；/／|｜&＆・･()（）\[\]]|\s(?:feat\.?|ft\.?|x|×)\s""", RegexOption.IGNORE_CASE)
        private val AUDIO_EXT = Regex("""\.(mp3|m4a|flac|ogg|oga|opus|wav|aac|alac|wma)$""", RegexOption.IGNORE_CASE)
        private val DECORATION = Regex(
            """\s*[(\[][^)\]]*(official|lyric|video|audio|visualizer|remaster|hq|hd)[^)\]]*[)\]]""",
            RegexOption.IGNORE_CASE,
        )
    }
}

/** Reading of Japanese text (kanji included) from the Google Translate web endpoint. */
internal object RomanizeOnline {
    fun japanese(text: String): String? {
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=ja&tl=en&dt=t&dt=rm&q=${Http.enc(text)}"
        val body = Http.get(url) ?: return null
        val root = JSONArray(body)
        val segments = root.optJSONArray(0) ?: return null
        val sb = StringBuilder()
        for (i in 0 until segments.length()) {
            val seg = segments.optJSONArray(i) ?: continue
            if (seg.length() >= 4 && seg.isNull(0) && !seg.isNull(3)) {
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(seg.optString(3))
            }
        }
        val out = sb.toString().replace(Regex("\\s+"), " ").trim()
        if (out.isEmpty() || out.equals(text, ignoreCase = true)) return null
        return Romanizer.capitalize(out)
    }
}

/** Translation through the Google Translate web endpoint; [source] is the language it detected. */
internal object TranslateOnline {
    class Result(val text: String, val source: String)

    fun translate(text: String, target: String): Result? {
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$target&dt=t&q=${Http.enc(text)}"
        val body = Http.get(url) ?: return null
        val root = JSONArray(body)
        val segments = root.optJSONArray(0) ?: return null
        val sb = StringBuilder()
        for (i in 0 until segments.length()) {
            val seg = segments.optJSONArray(i) ?: continue
            if (!seg.isNull(0)) sb.append(seg.optString(0))
        }
        val out = sb.toString().trim()
        if (out.isEmpty()) return null
        return Result(out, root.optString(2))
    }
}
