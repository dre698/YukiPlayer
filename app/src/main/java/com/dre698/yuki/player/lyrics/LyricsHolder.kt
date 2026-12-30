package com.dre698.yuki.player.lyrics

import android.content.Context
import android.net.Uri
import com.dre698.yuki.player.data.AppSettings
import com.dre698.yuki.player.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import com.dre698.yuki.player.i18n.I18n
import com.dre698.yuki.player.i18n.tr
import kotlinx.coroutines.launch

/** Holds the lyrics state for whichever song the lyrics view last asked for. */
class LyricsHolder(context: Context, private val scope: CoroutineScope, private val settings: AppSettings) {

    private val repo = LyricsRepository(context, settings)
    private val prefs = context.getSharedPreferences("yuki_lyrics", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<LyricsUi>(LyricsUi.Idle)
    val state: StateFlow<LyricsUi> = _state

    /** Per-song timing offset in ms. Positive shows lines earlier, negative later. */
    private val _offsetMs = MutableStateFlow(0)
    val offsetMs: StateFlow<Int> = _offsetMs

    /** Who made the translation on screen; null when it came with the lyrics or there is none. */
    private val _translator = MutableStateFlow<String?>(null)
    val translator: StateFlow<String?> = _translator

    private var songId = -1L
    private var job: Job? = null
    private var romanJob: Job? = null
    private var transJob: Job? = null
    private var lastSong: Song? = null

    fun ensure(song: Song) {
        if (song.id == songId) return
        start(song, force = false)
    }

    fun refetch(song: Song) = start(song, force = true)

    fun setOffset(song: Song, ms: Int) {
        val v = ms.coerceIn(-10_000, 10_000)
        _offsetMs.value = v
        prefs.edit().apply { if (v == 0) remove("offset_${song.id}") else putInt("offset_${song.id}", v) }.apply()
    }

    /** Imports the lyrics files next to [songs] in the background; [onDone] gets the number imported. */
    fun scanLocal(songs: List<Song>, onDone: (Int) -> Unit = {}) {
        scope.launch { onDone(repo.scanLocal(songs)) }
    }

    /** Removes every saved lyric file; [onDone] gets the number of songs affected. */
    fun clearAllSaved(onDone: (Int) -> Unit = {}) {
        scope.launch { onDone(repo.clearSaved()) }
    }

    fun clearAllCache(onDone: () -> Unit = {}) {
        scope.launch {
            repo.clearCache()
            onDone()
        }
    }

    fun clear(song: Song) {
        job?.cancel()
        romanJob?.cancel()
        transJob?.cancel()
        songId = song.id
        job = scope.launch {
            repo.clear(song)
            _state.value = LyricsUi.NotFound
        }
    }

    fun import(song: Song, uri: Uri) {
        job?.cancel()
        romanJob?.cancel()
        transJob?.cancel()
        songId = song.id
        _state.value = LyricsUi.Loading
        job = scope.launch {
            val lyrics = repo.importFrom(song, uri)
            if (lyrics != null) setReady(song, lyrics) else _state.value = LyricsUi.Error
        }
    }

    /** Saves lyrics edited in the app and shows them. */
    fun saveEdited(song: Song, lines: List<LyricLine>, synced: Boolean, onDone: (Boolean) -> Unit) {
        scope.launch {
            val saved = repo.saveEdited(song, lines, synced)
            // Don't switch the view back if another song is showing by now.
            if (saved && songId == song.id) start(song, force = false)
            onDone(saved)
        }
    }

    /** Keeps the current lyrics permanently. */
    fun keep(song: Song, onDone: (Boolean) -> Unit) {
        scope.launch { onDone(repo.keep(song)) }
    }

    suspend fun rawExtension(song: Song): String? = repo.raw(song)?.first

    /** Exports next to the song (or into Saved Lyrics for streams); [onDone] gets the file path, null on failure. */
    fun exportAuto(song: Song, onDone: (String?) -> Unit) {
        scope.launch { onDone(repo.exportAuto(song)?.path) }
    }

    fun export(song: Song, uri: Uri, onDone: (Boolean) -> Unit) {
        scope.launch { onDone(repo.exportTo(song, uri)) }
    }

    private fun start(song: Song, force: Boolean) {
        songId = song.id
        _offsetMs.value = prefs.getInt("offset_${song.id}", 0)
        job?.cancel()
        romanJob?.cancel()
        transJob?.cancel()
        _state.value = LyricsUi.Loading
        job = scope.launch {
            val result = repo.load(song, force)
            if (result is LyricsUi.Ready) setReady(song, result.lyrics) else _state.value = result
        }
    }

    private fun targetLang() = settings.translationLang.flow.value.ifBlank { settings.language.flow.value }

    /** Whether auto-translate covers the script these lyrics are written in. */
    private fun fromAllowed(lyrics: Lyrics): Boolean {
        val from = settings.translateFrom.flow.value
        if (from == "all") return true
        val text = lyrics.lines.joinToString("") { it.text }
        val kana = text.any { it in '\u3040'..'\u30ff' }
        val hangul = text.any { it in '\uac00'..'\ud7a3' }
        val han = text.any { it in '\u4e00'..'\u9fff' }
        return when (from) {
            "ja" -> kana
            "ko" -> hangul
            "zh" -> han && !kana
            else -> !kana && !hangul && !han
        }
    }

    init {
        scope.launch { settings.translationLang.flow.drop(1).collect { reenrich() } }
        scope.launch { settings.translateFrom.flow.drop(1).collect { reenrich() } }
        scope.launch { settings.useAiTranslation.flow.drop(1).collect { reenrich() } }
        // Switching the app language, or turning translation on, redoes the translation of the open lyrics.
        scope.launch { settings.language.flow.drop(1).collect { reenrich() } }
        scope.launch { settings.showTranslation.flow.drop(1).collect { if (it) reenrich() } }
    }

    private fun reenrich() {
        val song = lastSong ?: return
        val ready = _state.value as? LyricsUi.Ready ?: return
        setReady(song, ready.lyrics)
    }

    /** Lyrics that have no translation yet. English keeps a translation shipped with the lyrics. */
    private fun wantsTranslation(lyrics: Lyrics, lang: String): Boolean =
        lyrics.lines.isNotEmpty() && !lyrics.instrumental && lyrics.lines.none { it.translationGenerated } &&
            !(lang == I18n.EN && lyrics.hasTranslation)

    /**
     * Translates the open lyrics into the app language right now and reports each step; this is the
     * manual counterpart of the automatic translation, e.g. to retry after being offline. Like the
     * reference player it refuses lyrics that already carry a translation and says so when the lyrics
     * are already in the target language.
     */
    fun translate(song: Song, onMessage: (String) -> Unit) {
        val lyrics = (_state.value as? LyricsUi.Ready)?.lyrics
        if (songId != song.id || lyrics == null || lyrics.lines.isEmpty()) {
            onMessage(tr("No lyrics loaded"))
            return
        }
        val lang = targetLang()
        // A translation made by another engine than the selected one may be redone.
        val base = if (_translator.value != null && _translator.value != repo.engineLabel()) stripGenerated(lyrics) else lyrics
        if (!wantsTranslation(base, lang)) {
            onMessage(tr("Lyrics are already translated"))
            return
        }
        onMessage(tr("Translating lyrics…"))
        transJob?.cancel()
        transJob = scope.launch {
            when (val r = repo.translateOnline(song, base, lang)) {
                is LyricsRepository.TranslateResult.Done -> {
                    applyTranslation(song, base.lines.size, r.lines, r.engine)
                    onMessage(
                        if (r.note != null) tr("AI translation failed, used Google Translate") + ": " + r.note
                        else tr("Lyrics translated") + " (" + r.engine + ")"
                    )
                }
                LyricsRepository.TranslateResult.SameLanguage -> onMessage(tr("Lyrics are already in the target language"))
                LyricsRepository.TranslateResult.Failed -> onMessage(tr("Couldn't translate lyrics. Check your connection."))
            }
        }
    }

    private fun stripGenerated(lyrics: Lyrics) = lyrics.mapLines { _, l ->
        if (l.translationGenerated) l.copy(translation = null, translationGenerated = false) else l
    }

    private fun applyTranslation(song: Song, size: Int, found: Map<Int, String>, engine: String) {
        if (songId == song.id) _translator.value = engine
        _state.update { cur ->
            if (songId != song.id || cur !is LyricsUi.Ready || cur.lyrics.lines.size != size) cur
            else LyricsUi.Ready(cur.lyrics.mapLines { i, l ->
                found[i]?.let { l.copy(translation = it, translationGenerated = true) } ?: l
            })
        }
    }

    private fun setReady(song: Song, lyrics: Lyrics) {
        lastSong = song
        val base = stripGenerated(lyrics)
        _translator.value = null
        _state.value = LyricsUi.Ready(base)
        romanJob?.cancel()
        transJob?.cancel()
        // Saved translation first (no request); otherwise translate automatically when allowed.
        transJob = scope.launch {
            val lang = targetLang()
            val saved = repo.cachedTranslation(song, base, lang)
            if (saved != null) {
                applyTranslation(song, base.lines.size, saved, repo.cachedLabel(song, lang))
                return@launch
            }
            if (settings.fetchOnline.flow.value && settings.showTranslation.flow.value && wantsTranslation(base, lang) && fromAllowed(base)) {
                val r = repo.translateOnline(song, base, lang)
                if (r is LyricsRepository.TranslateResult.Done) {
                    val label = if (r.note != null) r.engine + " · " + tr("AI failed") else r.engine
                    applyTranslation(song, base.lines.size, r.lines, label)
                }
            }
        }
        if (settings.fetchOnline.flow.value && settings.onlineRomanization.flow.value &&
            Romanizer.onlineCandidates(base.lines).isNotEmpty()
        ) {
            romanJob = scope.launch {
                val better = repo.romanizeOnline(song, base) ?: return@launch
                _state.update { cur ->
                    if (songId != song.id || cur !is LyricsUi.Ready || cur.lyrics.lines.size != better.lines.size) cur
                    else LyricsUi.Ready(cur.lyrics.mapLines { i, l ->
                        l.copy(romanization = better.lines[i].romanization, romanizationGenerated = better.lines[i].romanizationGenerated)
                    })
                }
            }
        }
    }
}
