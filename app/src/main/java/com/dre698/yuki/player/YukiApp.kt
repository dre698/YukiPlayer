package com.dre698.yuki.player

import android.app.Application
import android.content.Context
import android.os.SystemClock
import com.dre698.yuki.player.data.AppSettings
import com.dre698.yuki.player.data.DownloadStore
import com.dre698.yuki.player.download.Downloads
import com.dre698.yuki.player.data.AiUsage
import com.dre698.yuki.player.data.ArtCache
import com.dre698.yuki.player.data.CrashLog
import com.dre698.yuki.player.data.MediaRepository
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
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.glance.appwidget.updateAll
import com.dre698.yuki.player.widget.YukiWidget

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

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        AiUsage.install(this)
        settings = AppSettings(this)
        addons = com.dre698.yuki.player.stream.AddonStore(this)
        updater = com.dre698.yuki.player.update.Updater(this)
        val downloadStore = DownloadStore(this)
        repo = MediaRepository(this, settings, downloadStore)
        downloads = Downloads(this, downloadStore) { scope.launch { reloadLibrary() } }
        controller = PlayerController(this, scope)
        playlists = PlaylistStore(this)
        lyrics = LyricsHolder(this, scope, settings)
        yt = YtRepo(this, controller)
        controller.addToLibrary(yt.remote.all())
        history = PlayHistory(this)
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

        // The home screen widget follows playback. The first (empty) state is skipped so a cold start
        // does not blank a widget that still shows the last song.
        scope.launch {
            combine(controller.currentSong, controller.isPlaying, controller.shuffle, controller.repeat) { song, playing, shuffle, repeat ->
                listOf(song?.id, playing, shuffle, repeat)
            }
                .drop(1)
                .debounce(200)
                .collect { runCatching { YukiWidget().updateAll(this@YukiApp) } }
        }

        // Keeps the cover cache on disk under its limit: trimmed at start and whenever the limit changes.
        scope.launch(Dispatchers.IO) {
            settings.artCacheLimitMb.flow.collect {
                ArtCache.setLimitMb(it)
                ArtCache.trim(this@YukiApp)
            }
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
        scope.launch(Dispatchers.IO) { ArtCache.prefetch(this@YukiApp, songs) }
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
