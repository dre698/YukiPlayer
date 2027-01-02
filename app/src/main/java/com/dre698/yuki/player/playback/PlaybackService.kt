package com.dre698.yuki.player.playback

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.os.SystemClock
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.dre698.yuki.player.YukiApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Timeline
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.dre698.yuki.player.stream.QualityResolver
import com.dre698.yuki.player.yt.StreamResolver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.dre698.yuki.player.playback.eq.EqualizerProcessor
import com.dre698.yuki.player.playback.eq.EqStore
import com.dre698.yuki.player.playback.eq.manualCurve
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture

/** Custom session command: a saved shuffle order is restored as an explicit [DefaultShuffleOrder] (see PlayerController's restore). */
const val SHUFFLE_ORDER_ACTION = "com.dre698.yuki.player.SET_SHUFFLE_ORDER"
const val SHUFFLE_ORDER_KEY = "order"

class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private val videoLinks = java.util.concurrent.ConcurrentHashMap<String, StreamResolver.Video>()
    private val equalizer = EqualizerProcessor()
    private val replayGain = ReplayGainProcessor()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var deviceCallback: AudioDeviceCallback? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as YukiApp
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        val cached = DataSource.Factory {
            if (app.settings.streamCacheMb.flow.value <= 0) http.createDataSource()
            else CacheDataSource.Factory()
                .setCache(StreamCache.get(app))
                .setUpstreamDataSourceFactory(http)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .createDataSource()
        }
        // DefaultDataSource only sends http(s) through the cache; local files are read directly.
        val dataSource = ResolvingDataSource.Factory(DefaultDataSource.Factory(this, cached)) { spec ->
            if (spec.uri.scheme == "ytm") {
                val id = spec.uri.lastPathSegment ?: throw java.io.IOException("bad ytm uri")
                val pin = StreamPins.resolve(app, id)
                val r = pin.resolved
                spec.buildUpon()
                    .setUri(Uri.parse(r.url))
                    .setKey(pin.cacheKey)
                    .setHttpRequestHeaders(spec.httpRequestHeaders + ("User-Agent" to r.userAgent))
                    .build()
            } else if (spec.uri.scheme == "ytmv") {
                val id = spec.uri.lastPathSegment ?: throw java.io.IOException("bad ytmv uri")
                val video = videoLinks.getOrPut("$id@${StreamResolver.videoMaxHeight}") { StreamResolver.resolveVideo(id) }
                spec.buildUpon()
                    .setUri(Uri.parse(video.videoUrl))
                    .setHttpRequestHeaders(spec.httpRequestHeaders + ("User-Agent" to video.userAgent))
                    .build()
            } else spec
        }
        // ReplayGain and the equalizer sit first in the sink's processor chain, ahead of the silence skipper.
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean,
            ): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                    .setAudioProcessorChain(DefaultAudioSink.DefaultAudioProcessorChain(replayGain, equalizer))
                    .build()
        }
        // Start sooner than the default. Keeps the last 30 s for rewinding, or the whole song (up to 10 min)
        // when the setting is on. The byte cap limits read-ahead for large files; 50 s is always buffered regardless.
        val fullSong = app.settings.bufferFullSong.flow.value
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(50_000, if (fullSong) 600_000 else 50_000, 1_000, 2_000)
            .setBackBuffer(if (fullSong) 600_000 else 30_000, true)
            .apply {
                if (fullSong) {
                    setTargetBufferBytes(32 * 1024 * 1024)
                    setPrioritizeTimeOverSizeThresholds(true)
                }
            }
            .build()
        val player = ExoPlayer.Builder(this, renderers)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(VideoSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(dataSource).setLoadErrorHandlingPolicy(VideoRetryPolicy())))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val settings = (application as YukiApp).settings

        // ReplayGain: the gain of the playing song goes to the processor; the next songs are read ahead of time.
        val gainReader = ReplayGainReader(this)
        var gainJob: Job? = null
        fun applyGain(item: MediaItem?) {
            gainJob?.cancel()
            val uri = item?.localConfiguration?.uri
            if (uri == null || !settings.replayGain.flow.value) {
                replayGain.setGain(1f)
                return
            }
            val album = settings.replayGainMode.flow.value == "album"
            val known = gainReader.cached(uri)
            if (known != null) {
                replayGain.setGain(gainReader.linear(known, album))
                return
            }
            gainJob = scope.launch {
                val gains = withContext(Dispatchers.IO) { gainReader.read(uri) }
                if (player.currentMediaItem?.localConfiguration?.uri == uri) replayGain.setGain(gainReader.linear(gains, album))
            }
        }
        fun warmGain(uri: Uri?) {
            if (uri == null || !settings.replayGain.flow.value || gainReader.cached(uri) != null) return
            scope.launch(Dispatchers.IO) { gainReader.read(uri) }
        }

        // How long each stretch of buffering lasts, to find where a slow start spends its time.
        player.addListener(object : Player.Listener {
            private var since = 0L

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_BUFFERING) {
                    since = SystemClock.elapsedRealtime()
                } else if (playbackState == Player.STATE_READY && since != 0L) {
                    Log.i("YukiTiming", "${player.currentMediaItem?.mediaId} ready after ${SystemClock.elapsedRealtime() - since} ms buffering")
                    since = 0L
                }
            }
        })

        // A stream that cannot be resolved or played should not stall the queue.
        player.addListener(object : Player.Listener {
            private var retriedId: String? = null

            /** Resolves the stream URLs of the current and next songs ahead of time, so skipping is instant. */
            private fun prefetchAhead() {
                val timeline = player.currentTimeline
                if (timeline.isEmpty) return
                var i = player.currentMediaItemIndex
                repeat(3) {
                    val uri = player.getMediaItemAt(i).localConfiguration?.uri
                    warmGain(uri)
                    if (uri?.scheme == "ytm") uri.lastPathSegment?.let { QualityResolver.prefetch(application as YukiApp, it) }
                    i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                    if (i == C.INDEX_UNSET) return
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val keep = listOf(player.currentMediaItemIndex, player.nextMediaItemIndex)
                    .filter { it != C.INDEX_UNSET && it < player.mediaItemCount }
                    .mapNotNull { player.getMediaItemAt(it).localConfiguration?.uri?.lastPathSegment }
                StreamPins.retain(keep.toSet())
                applyGain(mediaItem)
                prefetchAhead()
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                applyGain(player.currentMediaItem)
                prefetchAhead()
            }

            override fun onPlayerError(error: PlaybackException) {
                val id = player.currentMediaItem?.mediaId
                val http = error.cause
                // A cached stream URL can go stale (403): resolve it again once before giving up on the song.
                val videoId = player.currentMediaItem?.localConfiguration?.uri?.takeIf { it.scheme == "ytm" }?.lastPathSegment
                val stale = http is HttpDataSource.InvalidResponseCodeException ||
                    (videoId != null && StreamPins.isOffline(videoId))
                if (id != null && id != retriedId && stale) {
                    retriedId = id
                    videoId?.let { StreamPins.forget(app, it) }
                    StreamResolver.clearCache()
                    videoLinks.clear()
                    QualityResolver.clearCache()
                    player.prepare()
                    player.play()
                    return
                }
                // A video whose picture fails still has its sound: play that before giving the item up.
                val item = player.currentMediaItem
                val uri = item?.localConfiguration?.uri
                if (videoId != null && item != null && uri != null && item.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_VIDEO &&
                    videoId !in StreamResolver.videoBroken.value
                ) {
                    StreamResolver.videoBroken.value += videoId
                    val index = player.currentMediaItemIndex
                    val position = player.currentPosition
                    val next = uri.buildUpon().appendQueryParameter("audio", "1").build()
                    player.replaceMediaItem(index, item.buildUpon().setUri(next).build())
                    player.seekTo(index, position)
                    player.prepare()
                    player.play()
                    return
                }
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                }
            }
        })
        scope.launch { settings.pauseOnUnplug.flow.collect { player.setHandleAudioBecomingNoisy(it) } }

        // Resume on reconnect: remember a pause caused by unplugging and play again when an output device appears.
        var pausedByUnplug = false
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                pausedByUnplug = !playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
            }
        })
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                if (!pausedByUnplug || !settings.resumeOnReconnect.flow.value) return
                val headset = addedDevices.any {
                    when (it.type) {
                        AudioDeviceInfo.TYPE_WIRED_HEADSET,
                        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                        AudioDeviceInfo.TYPE_USB_HEADSET,
                        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                        -> true
                        else -> Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                }
                if (headset && player.mediaItemCount > 0) {
                    pausedByUnplug = false
                    player.play()
                }
            }
        }
        deviceCallback = callback
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        scope.launch { settings.skipSilence.flow.collect { player.setSkipSilenceEnabled(it) } }
        val sponsorBlock = SponsorBlock(scope)
        scope.launch {
            settings.skipNonMusic.flow.collectLatest { on ->
                while (on) {
                    sponsorBlock.tick(player)
                    delay(300)
                }
            }
        }
        scope.launch {
            combine(settings.replayGain.flow, settings.replayGainMode.flow) { on, mode -> on to mode }
                .collect { applyGain(player.currentMediaItem) }
        }
        scope.launch {
            combine(settings.eqEnabled.flow, settings.eqBands.flow) { on, bands -> on to bands }
                .collect { (on, bands) -> equalizer.setTuning(on, manualCurve(EqStore.parseBands(bands))) }
        }
        val wrapped = WrappingNextPlayer(player)
        // Fade between songs: the volume follows the position near the start and end of each song.
        scope.launch {
            settings.crossfadeSec.flow.collectLatest { sec ->
                if (sec <= 0) {
                    wrapped.setFade(1f)
                    return@collectLatest
                }
                while (true) {
                    wrapped.updateFade(sec * 1000L)
                    delay(100)
                }
            }
        }
        // A restored shuffle order is applied once the queue it belongs to is in the player, even if the command comes first.
        var pendingShuffle: IntArray? = null
        player.addListener(object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                val pending = pendingShuffle ?: return
                if (player.mediaItemCount == 0) return
                pendingShuffle = null
                if (pending.size == player.mediaItemCount) player.setShuffleOrder(DefaultShuffleOrder(pending, 0L))
            }
        })
        session = MediaLibrarySession.Builder(
            this,
            wrapped,
            LibraryCallback(app, BrowseTree(app), scope) { indices ->
                if (indices.size == player.mediaItemCount) {
                    pendingShuffle = null
                    player.setShuffleOrder(DefaultShuffleOrder(indices, 0L))
                } else {
                    pendingShuffle = indices
                }
            },
        ).build()
        StreamServer.attach(this, wrapped, dataSource, wrapped::setMuted)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        val keepPlaying = (application as YukiApp).settings.keepPlayingOnClose.flow.value
        if (player == null || !keepPlaying || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        StreamServer.detach()
        deviceCallback?.let { (getSystemService(Context.AUDIO_SERVICE) as AudioManager).unregisterAudioDeviceCallback(it) }
        deviceCallback = null
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

/**
 * ExoPlayer disables "next" on the last song of the (shuffled) order when repeat is off, so the button, the
 * notification and headset keys silently do nothing even though the queue list still shows songs below the
 * current one. This keeps "next" always available: at the end it reshuffles (or restarts the queue) and plays on.
 */
/** A missing picture is asked for once more right away, not three more times with growing waits: the sound is ready. */
private class VideoRetryPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        if (loadErrorInfo.exception !is StreamResolver.NoVideo) return super.getRetryDelayMsFor(loadErrorInfo)
        return if (loadErrorInfo.errorCount > 1) C.TIME_UNSET else 0L
    }
}

/** Adds the picture to a music video; its sound still comes through the usual audio stream. */
private class VideoSourceFactory(private val base: MediaSource.Factory) : MediaSource.Factory by base {
    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val audio = base.createMediaSource(mediaItem)
        val uri = mediaItem.localConfiguration?.uri
        if (uri?.scheme != "ytm" || mediaItem.mediaMetadata.mediaType != MediaMetadata.MEDIA_TYPE_VIDEO) return audio
        if (uri.lastPathSegment in StreamResolver.videoBroken.value) return audio
        val picture = base.createMediaSource(MediaItem.fromUri(uri.buildUpon().scheme("ytmv").clearQuery().build()))
        return MergingMediaSource(true, true, audio, picture)
    }
}

private class WrappingNextPlayer(private val exo: ExoPlayer) : ForwardingPlayer(exo) {

    /** The volume asked for (sleep timer fade, controllers); the song fade is multiplied on top of it. */
    private var userVolume = 1f
    private var fade = 1f
    private var output = 1f

    /** Silences the phone while a browser plays the song, without touching [userVolume]. */
    fun setMuted(muted: Boolean) {
        output = if (muted) 0f else 1f
        exo.volume = userVolume * fade * output
        // A browser on this phone takes audio focus when it starts; the muted player must not pause for it.
        exo.setAudioAttributes(exo.audioAttributes, !muted)
    }

    override fun getVolume(): Float = userVolume

    override fun setVolume(volume: Float) {
        userVolume = volume
        exo.volume = userVolume * fade * output
    }

    fun setFade(value: Float) {
        if (value == fade) return
        fade = value
        exo.volume = userVolume * fade * output
    }

    /** Ramps in over the first [fadeMs] of a song and out over the last [fadeMs]; short songs are left alone. */
    fun updateFade(fadeMs: Long) {
        val duration = exo.duration
        if (duration == C.TIME_UNSET || duration <= fadeMs * 2) return setFade(1f)
        val position = exo.currentPosition
        val left = duration - position
        val value = when {
            position < fadeMs -> position.toFloat() / fadeMs
            left < fadeMs -> left.toFloat() / fadeMs
            else -> 1f
        }
        setFade(value.coerceIn(0f, 1f))
    }

    override fun getAvailableCommands(): Player.Commands =
        super.getAvailableCommands().buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .build()

    override fun isCommandAvailable(command: Int): Boolean =
        command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ||
            command == Player.COMMAND_SEEK_TO_NEXT ||
            super.isCommandAvailable(command)

    override fun seekToNextMediaItem() {
        if (!wrapToStart()) super.seekToNextMediaItem()
    }

    override fun seekToNext() {
        if (!wrapToStart()) super.seekToNext()
    }

    /** Returns true when there was no next song and it jumped to a new start instead. */
    private fun wrapToStart(): Boolean {
        val count = exo.mediaItemCount
        if (count == 0 || exo.hasNextMediaItem()) return false
        val shuffle = exo.shuffleModeEnabled
        if (shuffle && count > 1) exo.setShuffleOrder(DefaultShuffleOrder(count))
        val timeline = exo.currentTimeline
        var target = timeline.getFirstWindowIndex(shuffle)
        if (target == C.INDEX_UNSET) target = 0
        // A fresh shuffle can put the current song first; skip it so next never replays the same song.
        if (target == exo.currentMediaItemIndex && count > 1) {
            val after = timeline.getNextWindowIndex(target, Player.REPEAT_MODE_OFF, shuffle)
            if (after != C.INDEX_UNSET) target = after
        }
        exo.seekToDefaultPosition(target)
        exo.play()
        return true
    }
}

/**
 * Lets Android Auto (and other media browsers) browse the library and start songs from it. Items the app's own
 * controller sends already carry a URI and pass through untouched.
 */
private class LibraryCallback(
    private val app: YukiApp,
    private val tree: BrowseTree,
    private val scope: CoroutineScope,
    private val setShuffleOrder: (IntArray) -> Unit,
) : MediaLibraryService.MediaLibrarySession.Callback {

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
            .add(SessionCommand(SHUFFLE_ORDER_ACTION, Bundle.EMPTY))
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(commands)
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        if (customCommand.customAction == SHUFFLE_ORDER_ACTION) {
            args.getIntArray(SHUFFLE_ORDER_KEY)?.let(setShuffleOrder)
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        return super.onCustomCommand(session, controller, customCommand, args)
    }

    private fun <T> async(block: suspend () -> T): ListenableFuture<T> {
        val future = SettableFuture.create<T>()
        scope.launch {
            try {
                future.set(block())
            } catch (e: Exception) {
                future.setException(e)
            }
        }
        return future
    }

    override fun onGetLibraryRoot(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(tree.root(), params))

    override fun onGetChildren(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = async {
        app.ensureLibrary()
        val all = tree.children(parentId)
        if (all == null) {
            LibraryResult.ofError<ImmutableList<MediaItem>>(SessionError.ERROR_BAD_VALUE)
        } else {
            LibraryResult.ofItemList(ImmutableList.copyOf(paged(all, page, pageSize)), params)
        }
    }

    override fun onGetItem(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = async {
        app.ensureLibrary()
        tree.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError<MediaItem>(SessionError.ERROR_BAD_VALUE)
    }

    override fun onSearch(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = async {
        app.ensureLibrary()
        session.notifySearchResultChanged(browser, query, tree.search(query).size, params)
        LibraryResult.ofVoid()
    }

    override fun onGetSearchResult(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = async {
        app.ensureLibrary()
        val items = tree.search(query).map { tree.songItem(it, BrowseTree.SONGS) }
        LibraryResult.ofItemList(ImmutableList.copyOf(paged(items, page, pageSize)), params)
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        // The app's own controller: items are complete already.
        if (mediaItems.isNotEmpty() && mediaItems.all { it.localConfiguration != null }) {
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
        }
        return async {
            app.ensureLibrary()
            val picked = mediaItems.getOrNull(startIndex.coerceAtLeast(0)) ?: mediaItems.firstOrNull()
            val parsed = picked?.mediaId?.let { BrowseTree.parseSong(it) }
            val query = picked?.requestMetadata?.searchQuery
            if (mediaItems.size == 1 && parsed != null) {
                // A song picked from a list queues that whole list, starting at the song.
                val (songId, parent) = parsed
                val list = tree.songsOf(parent).orEmpty()
                val at = list.indexOfFirst { it.id == songId }
                if (at >= 0) {
                    return@async MediaSession.MediaItemsWithStartPosition(list.map { it.toMediaItem() }, at, C.TIME_UNSET)
                }
            }
            if (mediaItems.size == 1 && !query.isNullOrBlank()) {
                // A voice request such as "play <song or artist>".
                val found = tree.search(query)
                if (found.isNotEmpty()) {
                    return@async MediaSession.MediaItemsWithStartPosition(found.map { it.toMediaItem() }, 0, C.TIME_UNSET)
                }
            }
            MediaSession.MediaItemsWithStartPosition(resolve(mediaItems), 0, C.TIME_UNSET)
        }
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> {
        if (mediaItems.all { it.localConfiguration != null }) return Futures.immediateFuture(mediaItems)
        return async {
            app.ensureLibrary()
            resolve(mediaItems).toMutableList()
        }
    }

    /** Turns browse ids (a song, or a list that stands for its songs) into playable queue items. */
    private fun resolve(items: List<MediaItem>): List<MediaItem> = items.flatMap { item ->
        when {
            item.localConfiguration != null -> listOf(item)
            else -> {
                val parsed = BrowseTree.parseSong(item.mediaId)
                if (parsed != null) {
                    listOfNotNull(app.controller.songById(parsed.first.toString())?.toMediaItem())
                } else {
                    (tree.songsOf(item.mediaId) ?: listOfNotNull(app.controller.songById(item.mediaId))).map { it.toMediaItem() }
                }
            }
        }
    }

    private fun <T> paged(all: List<T>, page: Int, pageSize: Int): List<T> {
        val from = (page.toLong() * pageSize).coerceIn(0L, all.size.toLong()).toInt()
        return all.subList(from, all.size).take(pageSize.coerceAtLeast(0))
    }
}
