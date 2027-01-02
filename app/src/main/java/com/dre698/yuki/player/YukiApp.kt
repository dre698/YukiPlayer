package com.dre698.yuki.player

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.media3.common.Player
import com.dre698.yuki.player.data.AppSettings
import com.dre698.yuki.player.data.DownloadStore
import com.dre698.yuki.player.download.Downloads
import com.dre698.yuki.player.data.AiUsage
import com.dre698.yuki.player.data.ArtCache
import com.dre698.yuki.player.data.CrashLog
import com.dre698.yuki.player.data.MediaRepository
import com.dre698.yuki.player.data.LowRam
import com.dre698.yuki.player.data.ArtistImages
import com.dre698.yuki.player.lyrics.Romanizer
import android.content.ComponentCallbacks2
import com.dre698.yuki.player.data.RescanPhase
import com.dre698.yuki.player.data.RescanProgress
import com.dre698.yuki.player.data.PlayHistory
import com.dre698.yuki.player.i18n.I18n
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.data.PlaylistStore
import com.dre698.yuki.player.lyrics.LyricsHolder
import com.dre698.yuki.player.playback.PlayerController
import com.dre698.yuki.player.yt.YtRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import com.dre698.yuki.player.data.Song
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.dre698.yuki.player.widget.WidgetUpdater

class YukiApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var settings: AppSettings
        private set
    lateinit var addons: com.dre698.yuki.player.stream.AddonStore
        private set
    lateinit var repo: MediaRepository
        private set
    lateinit var controller: PlayerController
        private set
    lateinit var playlists: PlaylistStore
        private set
    lateinit var lyrics: LyricsHolder
        private set
    lateinit var yt: YtRepo
        private set
    lateinit var history: PlayHistory
        private set
    lateinit var downloads: Downloads
        private set
    lateinit var updater: com.dre698.yuki.player.update.Updater
        private set

    private suspend fun completeSong(song: Song) {
        val full = yt.complete(song) ?: return
        if (full.artUrl != song.artUrl) ArtCache.invalidate(this, song)
    }

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        LowRam.init(this)
        CrashLog.install(this)
        AiUsage.install(this)
        settings = AppSettings(this)
        LowRam.on = settings.lowRamMode.flow.value
        addons = com.dre698.yuki.player.stream.AddonStore(this)
        updater = com.dre698.yuki.player.update.Updater(this)
        val downloadStore = DownloadStore(this)
        repo = MediaRepository(this, settings, downloadStore)
        downloads = Downloads(
            context = this,
            store = downloadStore,
            findAlbum = { song ->
                yt.albumOf(song)?.let { (id, title) -> title to runCatching { yt.albumCover(id) }.getOrNull() }
            },
            onSaved = { scope.launch { reloadLibrary() } },
        )
        controller = PlayerController(this, scope)
        playlists = PlaylistStore(this)
        lyrics = LyricsHolder(this, scope, settings)
        yt = YtRepo(this, controller)
        controller.addToLibrary(yt.remote.all())
        history = PlayHistory(this)
        downloads.repairAlbums()
        // Autoplay: when a streamed song is the last or second to last in the queue, queue its radio.
        scope.launch {
            combine(
                controller.currentSong,
                controller.queueOrder,
                controller.queueIndex,
                controller.repeat,
                controller.isPlaying,
            ) { song, order, index, repeat, playing ->
                val left = order.size - 1 - order.indexOfFirst { it.window == index }
                song?.takeIf {
                    settings.autoplayRadio.flow.value && playing && repeat == Player.REPEAT_MODE_OFF &&
                        order.isNotEmpty() && left <= 1
                }
            }
                .distinctUntilChangedBy { it?.id }
                .filterNotNull()
                .collect { song ->
                    val videoId = song.videoId ?: return@collect
                    runCatching { yt.radio(videoId) }.onSuccess { controller.appendAutoplay(song, it) }
                }
        }
        // Streamed songs listed without album or length get the real ones: the song that plays, and once
        // per launch the ones already in the listening history.
        scope.launch {
            controller.currentSong.filterNotNull().distinctUntilChangedBy { it.id }.collect { completeSong(it) }
        }
        scope.launch {
            val played = history.plays.value.mapTo(HashSet()) { it.id }
            yt.remote.all().filter { it.id in played }.forEach { completeSong(it) }
        }
        scope.launch {
            combine(controller.currentSong, controller.isPlaying) { song, playing -> if (playing) song?.id else null }
                .filterNotNull()
                .distinctUntilChanged()
                .collect { history.record(it) }
        }
        // Time listened: counted every couple of seconds while playing, and saved when playback pauses.
        scope.launch {
            controller.isPlaying.collectLatest { playing ->
                if (!playing) return@collectLatest
                var last = SystemClock.elapsedRealtime()
                try {
                    while (true) {
                        delay(2_000)
                        val now = SystemClock.elapsedRealtime()
                        controller.currentSong.value?.let { history.addListened(it.id, now - last) }
                        last = now
                    }
                } finally {
                    controller.currentSong.value?.let { history.addListened(it.id, SystemClock.elapsedRealtime() - last) }
                    history.flush()
                }
            }
        }

        // YouTube Music history: a song is reported once it has played for 30 s, or half of a shorter one.
        scope.launch {
            controller.currentSong.distinctUntilChangedBy { it?.id }.collectLatest { song ->
                val videoId = song?.videoId ?: return@collectLatest
                val needed = if (song.durationMs > 0) minOf(30_000L, song.durationMs / 2) else 30_000L
                var played = 0L
                while (played < needed) {
                    controller.isPlaying.first { it }
                    delay(1_000)
                    if (controller.isPlaying.value) played += 1_000
                }
                if (!settings.sendHistory.flow.value || !yt.auth.loggedIn.value) return@collectLatest
                runCatching { yt.addToHistory(videoId) }
                    .onFailure { android.util.Log.w("YtHistory", "not sent: ${it.message}") }
            }
        }

        // The home screen widgets follow playback, the favorite mark and the cover color settings.
        WidgetUpdater.start(this, scope)

        // Keeps the cover cache on disk under its limit: trimmed at start and whenever the limit changes.
        scope.launch(Dispatchers.IO) {
            settings.artCacheLimitMb.flow.collect {
                ArtCache.setLimitMb(it)
                ArtCache.trim(this@YukiApp)
            }
        }

        scope.launch {
            settings.lowRamMode.flow.drop(1).collect {
                LowRam.on = it
                ArtCache.applyMemoryMode()
                ArtistImages.applyMemoryMode()
            }
        }
        scope.launch {
            combine(settings.lowRamMode.flow, settings.fetchOnline.flow, settings.onlineRomanization.flow) { low, fetch, roman ->
                low && fetch && roman
            }.collect { Romanizer.skipDictionary = it }
        }

        I18n.lang = settings.language.flow.value
        scope.launch { settings.language.flow.collect { I18n.lang = it } }

        scope.launch {
            combine(settings.excludedFolders.flow, settings.minSongSeconds.flow) { folders, min -> folders to min }.drop(1).collect {
                val visible = repo.refilter()
                val shown = visible.mapTo(HashSet()) { it.id }
                controller.removeSongs(repo.scanned.value.map { it.id }.filterNot { it in shown }.toSet())
                controller.setLibrary(visible + yt.remote.all())
            }
        }

        // Switching on "Auto-scan lyrics files" imports the ones next to the songs right away.
        scope.launch {
            settings.autoScanLrc.flow.drop(1).collect { on ->
                if (on) lyrics.scanLocal(repo.scanned.value) { n ->
                    if (n > 0) android.widget.Toast.makeText(this@YukiApp, tr("Lyrics files imported") + ": $n", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }

        // Changing the artist separators re-splits the library that is already loaded.
        scope.launch {
            combine(
                settings.artistDelimiters.flow,
                settings.artistWordDelimiters.flow,
                settings.artistFromTitle.flow,
                settings.groupByAlbumArtist.flow,
            ) { a, b, c, d -> Pair(Triple(a, b, c), d) }
                .drop(1)
                .debounce(300)
                .collect { controller.setLibrary(repo.resplit() + yt.remote.all()) }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Low-RAM phones let the covers go as soon as the app is off screen; others only once in the background list.
        val limit = if (LowRam.on) ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN else ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        if (level >= limit) {
            ArtCache.trimMemory()
            ArtistImages.trimMemory()
        }
    }

    private val libraryLock = Mutex()

    /**
     * Loads the library when nothing has yet (a widget tap or Android Auto can start the process without the
     * UI); without the audio permission it quietly stays empty.
     */
    suspend fun ensureLibrary() = withContext(Dispatchers.Main.immediate) {
        // The player's controller is main-thread only, and setLibrary touches it.
        libraryLock.withLock {
            if (!repo.loaded.value) runCatching { reloadLibrary() }
        }
    }

    suspend fun reloadLibrary() {
        val songs = repo.refresh()
        controller.setLibrary(songs + yt.remote.all())
        if (!LowRam.on) scope.launch(Dispatchers.IO) { ArtCache.prefetch(this@YukiApp, songs) }
        if (settings.autoScanLrc.flow.value) lyrics.scanLocal(songs)
    }

    /**
     * Asks Android to scan storage again, then reloads the library. [rebuild] also forgets every
     * cached cover first. Returns the number of songs afterwards.
     */
    suspend fun rescanLibrary(rebuild: Boolean, onProgress: (RescanProgress) -> Unit = {}): Int {
        if (rebuild) {
            onProgress(RescanProgress(RescanPhase.CLEARING))
            ArtCache.clearAll(this)
        }
        repo.rescanStorage(onProgress)
        onProgress(RescanProgress(RescanPhase.LOADING))
        withContext(Dispatchers.Main.immediate) { libraryLock.withLock { reloadLibrary() } }
        onProgress(RescanProgress(RescanPhase.LOADING, 1f))
        return repo.songs.value.size
    }
}

val Context.yuki: YukiApp get() = applicationContext as YukiApp
