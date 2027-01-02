package com.dre698.yuki.player.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.dre698.yuki.player.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the decoder reports for the song that is playing; [mediaId] says which song, as tracks lag behind a skip. */
data class LiveAudio(val mediaId: String?, val sampleRate: Int?, val bitrate: Int?, val mime: String?, val codecs: String?)

/** One queue item with its position in the player's timeline ([window]), listed in the order it will play. */
data class QueueEntry(val window: Int, val song: Song)

class PlayerController(private val context: Context, private val scope: CoroutineScope) {

    private var controller: MediaController? = null
    private val pending = ArrayList<(MediaController) -> Unit>()
    private var library: Map<String, Song> = emptyMap()
    /** Files opened from other apps; they are not in any library, so a rescan must not forget them. */
    private val external = HashMap<String, Song>()
    private val prefs = context.getSharedPreferences("yuki_playback", Context.MODE_PRIVATE)
    private var savedQueueKey = ""
    private var restored = false
    /** A saved shuffle order being put back, with the queue it belongs to; persist must not overwrite it with a transient order meanwhile. */
    private var pendingOrder: List<Int>? = null
    private var pendingIds: String? = null
    private var libraryLoaded = false

    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong: StateFlow<Song?> = _currentSong

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle

    private val _repeat = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeat: StateFlow<Int> = _repeat

    private val _queue = MutableStateFlow<List<Song>>(emptyList())
    val queue: StateFlow<List<Song>> = _queue

    private val _queueOrder = MutableStateFlow<List<QueueEntry>>(emptyList())

    /** The queue in actual play order, so a shuffled queue reads top to bottom as it will sound. */
    val queueOrder: StateFlow<List<QueueEntry>> = _queueOrder

    private val _audioFormat = MutableStateFlow<LiveAudio?>(null)

    /** Sample rate, bitrate and codec of the audio track being decoded, once the player has opened the song. */
    val audioFormat: StateFlow<LiveAudio?> = _audioFormat

    private val _queueIndex = MutableStateFlow(-1)
    val queueIndex: StateFlow<Int> = _queueIndex

    private val _speed = MutableStateFlow(1f)

    /** Playback speed, 1f is normal; pitch is left alone. */
    val speed: StateFlow<Float> = _speed

    private val _sleepEndsAt = MutableStateFlow<Long?>(null)

    /** [SystemClock.elapsedRealtime] at which the sleep timer stops playback, or null when none is running. */
    val sleepEndsAt: StateFlow<Long?> = _sleepEndsAt

    private val _sleepAfterSong = MutableStateFlow(false)

    /** True when playback will stop once the current song ends. */
    val sleepAfterSong: StateFlow<Boolean> = _sleepAfterSong

    private var sleepJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val ended = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            if (ended && _sleepAfterSong.value) {
                _sleepAfterSong.value = false
                controller?.let { it.pause(); it.seekTo(0) }
            }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            refresh(player)
            if (events.containsAny(Player.EVENT_TRACKS_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) readAudioFormat(player)
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) {
                persist(player)
            }
        }
    }

    init {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            runCatching { future.get() }.onSuccess { c ->
                controller = c
                c.addListener(listener)
                refresh(c)
                restoreIfEmpty()
                pending.forEach { it(c) }
                pending.clear()
            }
        }, ContextCompat.getMainExecutor(context))

        scope.launch {
            _isPlaying.collectLatest { playing ->
                var tick = 0
                while (playing && isActive) {
                    controller?.let {
                        _positionMs.value = it.currentPosition
                        if (++tick % 25 == 0 && !hasExternal(it)) {
                            prefs.edit()
                                .putLong("position", it.currentPosition)
                                .putInt("index", it.currentMediaItemIndex)
                                .apply()
                        }
                    }
                    delay(200)
                }
            }
        }
    }

    /** The song behind a queue item's media id, or null when it is not in the library. */
    fun songById(mediaId: String): Song? = library[mediaId]

    fun setLibrary(songs: List<Song>) {
        library = songs.associateBy { it.id.toString() } + external
        libraryLoaded = true
        controller?.let { refresh(it) }
        restoreIfEmpty()
    }

    /** Takes songs that left the library out of the queue, the playing one included. */
    fun removeSongs(ids: Set<Long>) = withController { c ->
        val keys = ids.mapTo(HashSet()) { it.toString() }
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (c.getMediaItemAt(i).mediaId in keys) c.removeMediaItem(i)
        }
    }

    /** Plays a file from another app. It is left out of the saved queue: its access ends with this session. */
    fun playExternal(song: Song) {
        external[song.id.toString()] = song
        library = library + (song.id.toString() to song)
        play(listOf(song), 0)
    }

    private fun hasExternal(p: Player) = (0 until p.mediaItemCount).any { p.getMediaItemAt(it).mediaId in external }

    /** Makes extra songs (YouTube Music) known to the queue without replacing the local library. */
    fun addToLibrary(songs: List<Song>) {
        library = library + songs.associateBy { it.id.toString() }
        controller?.let { refresh(it) }
    }

    /** Saves the queue, current item, position and modes so the next launch can pick up where it stopped. */
    private fun persist(p: Player) {
        if (p.mediaItemCount == 0 || hasExternal(p)) return
        val ids = (0 until p.mediaItemCount).joinToString(",") { p.getMediaItemAt(it).mediaId }
        val edit = prefs.edit()
        if (ids != savedQueueKey) {
            edit.putString("queue", ids)
            savedQueueKey = ids
        }
        // The exact shuffled play order (original-index sequence), so a restart doesn't re-shuffle to a new order.
        val shuffleOrder = if (p.shuffleModeEnabled && p.mediaItemCount > 1) {
            val t = p.currentTimeline
            val order = ArrayList<Int>(p.mediaItemCount)
            var w = t.getFirstWindowIndex(true)
            while (w != C.INDEX_UNSET && order.size < p.mediaItemCount) {
                order.add(w)
                w = t.getNextWindowIndex(w, Player.REPEAT_MODE_OFF, true)
            }
            order.joinToString(",")
        } else ""
        // While a saved order is being restored, the controller first reports a masked or random order; keep the saved one until the real one arrives.
        val pending = pendingOrder
        if (pending != null && (ids != pendingIds || !p.shuffleModeEnabled || shuffleOrder == pending.joinToString(","))) {
            pendingOrder = null
            pendingIds = null
        }
        edit.putInt("index", p.currentMediaItemIndex)
            .putLong("position", p.currentPosition)
            .putBoolean("shuffle", p.shuffleModeEnabled)
            .putInt("repeat", p.repeatMode)
        if (pendingOrder == null) edit.putString("shuffle_order", shuffleOrder)
        edit.apply()
    }

    /** Puts the last queue back, paused, when the player is empty. Needs both the controller and the full library. */
    private fun restoreIfEmpty() {
        if (restored) return
        val c = controller ?: return
        // Cached remote songs are registered before the local scan; restoring then would drop every local song.
        if (!libraryLoaded) return
        restored = true
        if (c.mediaItemCount > 0) return
        val ids = prefs.getString("queue", null)?.split(',')?.filter { it.isNotEmpty() } ?: return
        val songs = ids.mapNotNull { library[it] }
        if (songs.isEmpty()) return
        val currentId = ids.getOrNull(prefs.getInt("index", 0))
        val index = songs.indexOfFirst { it.id.toString() == currentId }.coerceAtLeast(0)
        val shuffleOn = prefs.getBoolean("shuffle", false) &&
            (context.applicationContext as com.dre698.yuki.player.YukiApp).settings.rememberShuffle.flow.value
        // Read before touching the player: setMediaItems makes the controller report a new timeline at once, and persist() would overwrite the saved order.
        val order = if (shuffleOn && songs.size == ids.size) {
            prefs.getString("shuffle_order", null)?.split(',')?.mapNotNull { it.toIntOrNull() }
                ?.takeIf { it.size == songs.size && it.toSet().size == songs.size && it.all { w -> w in songs.indices } }
        } else null
        if (order != null) {
            pendingOrder = order
            pendingIds = songs.joinToString(",") { it.id.toString() }
        }
        c.shuffleModeEnabled = shuffleOn
        c.repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
        c.setMediaItems(songs.map { it.toMediaItem() }, index, prefs.getLong("position", 0L))
        c.prepare()
        // Reapplies the exact shuffle order from before, instead of letting ExoPlayer roll a new random one.
        if (order != null) {
            val args = Bundle().apply { putIntArray(SHUFFLE_ORDER_KEY, order.toIntArray()) }
            c.sendCustomCommand(SessionCommand(SHUFFLE_ORDER_ACTION, Bundle.EMPTY), args)
        }
    }

    /** Smooth, locally-extrapolated position for per-frame consumers like lyrics. */
    fun livePosition(): Long = controller?.currentPosition ?: _positionMs.value

    private fun readAudioFormat(p: Player) {
        var found: LiveAudio? = null
        for (group in p.currentTracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until group.length) {
                if (!group.isTrackSelected(i)) continue
                val f = group.getTrackFormat(i)
                found = LiveAudio(
                    p.currentMediaItem?.mediaId,
                    f.sampleRate.takeIf { it > 0 },
                    f.bitrate.takeIf { it > 0 },
                    f.sampleMimeType,
                    f.codecs,
                )
            }
        }
        _audioFormat.value = found
    }

    private fun refresh(p: Player) {
        _isPlaying.value = p.isPlaying
        _shuffle.value = p.shuffleModeEnabled
        _repeat.value = p.repeatMode
        _speed.value = p.playbackParameters.speed
        _positionMs.value = p.currentPosition
        val items = List(p.mediaItemCount) { p.getMediaItemAt(it) }
        _queue.value = items.mapNotNull { library[it.mediaId] }
        val timeline = p.currentTimeline
        val order = ArrayList<QueueEntry>()
        if (!timeline.isEmpty) {
            var w = timeline.getFirstWindowIndex(p.shuffleModeEnabled)
            while (w != C.INDEX_UNSET && order.size < timeline.windowCount) {
                library[items.getOrNull(w)?.mediaId]?.let { order += QueueEntry(w, it) }
                w = timeline.getNextWindowIndex(w, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
            }
        }
        _queueOrder.value = order
        val idx = p.currentMediaItemIndex
        _queueIndex.value = if (idx in items.indices) idx else -1
        val song = p.currentMediaItem?.let { library[it.mediaId] }
        _currentSong.value = song
        val d = p.duration
        _durationMs.value = if (d == C.TIME_UNSET || d <= 0) song?.durationMs ?: 0L else d
    }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else pending += block
    }

    /** The session's player, for putting the picture of a video on a surface. */
    val videoPlayer: Player? get() = controller

    fun play(songs: List<Song>, index: Int) = withController { c ->
        addToLibrary(songs.filter { it.isVideo })
        c.setMediaItems(songs.map { it.toMediaItem() }, index.coerceIn(0, (songs.size - 1).coerceAtLeast(0)), 0L)
        c.prepare()
        c.play()
    }

    fun playShuffled(songs: List<Song>) {
        if (songs.isEmpty()) return
        withController { it.shuffleModeEnabled = true }
        play(songs, songs.indices.random())
    }

    /** After a failed stream the player sits in IDLE; skipping must re-prepare it or nothing plays. */
    private fun Player.resume() {
        if (playbackState == Player.STATE_IDLE) prepare()
        play()
    }

    fun pause() = withController { it.pause() }

    /** Loads the playing video again at [height], from where it was. */
    fun setVideoQuality(height: Int) = withController { c ->
        com.dre698.yuki.player.yt.StreamResolver.videoMaxHeight = height
        val item = c.currentMediaItem ?: return@withController
        val uri = item.localConfiguration?.uri ?: return@withController
        val index = c.currentMediaItemIndex
        val position = c.currentPosition
        // A new address makes the player build the source again.
        val next = uri.buildUpon().clearQuery().appendQueryParameter("h", height.toString()).build()
        c.replaceMediaItem(index, item.buildUpon().setUri(next).build())
        c.seekTo(index, position)
        c.prepare()
    }

    fun togglePlay() = withController { c -> if (c.isPlaying) c.pause() else c.resume() }

    /** The service keeps "next" available at the end of the queue; the fallback covers an old or unavailable session. */
    fun next() = withController { c ->
        if (c.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)) {
            c.seekToNextMediaItem()
        } else if (c.mediaItemCount > 0) {
            val first = c.currentTimeline.getFirstWindowIndex(c.shuffleModeEnabled)
            c.seekToDefaultPosition(if (first == C.INDEX_UNSET) 0 else first)
        }
        c.resume()
    }

    /** Always goes to the previous track, unlike [previous] which first restarts the current one. */
    fun skipPrevious() = withController {
        it.seekToPreviousMediaItem()
        it.resume()
    }

    fun previous() = withController { c ->
        if (c.currentPosition > 3000) c.seekTo(0) else c.seekToPreviousMediaItem()
        c.resume()
    }

    fun seekTo(ms: Long) = withController {
        it.seekTo(ms)
        _positionMs.value = ms
    }

    fun skipTo(index: Int) = withController {
        it.seekToDefaultPosition(index)
        it.resume()
    }

    /** Drops an upcoming or played song from the queue; the playing one stays. */
    fun removeFromQueue(window: Int) = withController {
        if (window in 0 until it.mediaItemCount && window != it.currentMediaItemIndex) it.removeMediaItem(window)
    }

    /** Drops every song except the playing one. */
    fun clearQueue() = withController {
        val current = it.currentMediaItemIndex
        val n = it.mediaItemCount
        if (current in 0 until n) {
            if (current + 1 < n) it.removeMediaItems(current + 1, n)
            if (current > 0) it.removeMediaItems(0, current)
        }
    }

    /** Moves an upcoming song to another upcoming position; both are timeline windows. */
    fun moveInQueue(from: Int, to: Int) = withController {
        val n = it.mediaItemCount
        val current = it.currentMediaItemIndex
        if (from in 0 until n && to in 0 until n && from != to && from != current && to != current) it.moveMediaItem(from, to)
    }

    fun setSpeed(value: Float) = withController { c ->
        c.setPlaybackParameters(PlaybackParameters(value, 1f))
        _speed.value = value
    }

    /** Pauses after [minutes], fading the volume out over the last seconds. */
    fun sleepIn(minutes: Int) {
        cancelSleep()
        val end = SystemClock.elapsedRealtime() + minutes * 60_000L
        _sleepEndsAt.value = end
        sleepJob = scope.launch {
            while (isActive) {
                val left = end - SystemClock.elapsedRealtime()
                if (left <= 0) break
                if (left < SLEEP_FADE_MS) controller?.volume = left.toFloat() / SLEEP_FADE_MS
                delay(250)
            }
            controller?.let { it.pause(); it.volume = 1f }
            _sleepEndsAt.value = null
        }
    }

    fun sleepAfterCurrentSong() {
        cancelSleep()
        _sleepAfterSong.value = true
    }

    fun cancelSleep() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepEndsAt.value = null
        _sleepAfterSong.value = false
        controller?.volume = 1f
    }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun playNext(song: Song) = withController { c ->
        if (c.mediaItemCount == 0) {
            c.setMediaItem(song.toMediaItem()); c.prepare(); c.play()
        } else {
            c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
        }
    }

    /** Queues the songs right after the playing one, keeping their order. */
    fun playNextAll(songs: List<Song>) = withController { c ->
        if (songs.isEmpty()) return@withController
        val items = songs.map { it.toMediaItem() }
        if (c.mediaItemCount == 0) {
            c.setMediaItems(items); c.prepare(); c.play()
        } else {
            c.addMediaItems(c.currentMediaItemIndex + 1, items)
        }
    }

    /** Queues the songs at the end, keeping their order. */
    fun enqueueAll(songs: List<Song>) = withController { c ->
        if (songs.isEmpty()) return@withController
        val items = songs.map { it.toMediaItem() }
        if (c.mediaItemCount == 0) {
            c.setMediaItems(items); c.prepare(); c.play()
        } else {
            c.addMediaItems(items)
        }
    }

    fun enqueue(song: Song) = withController { c ->
        if (c.mediaItemCount == 0) {
            c.setMediaItem(song.toMediaItem()); c.prepare(); c.play()
        } else {
            c.addMediaItem(song.toMediaItem())
        }
    }

    /** Puts the radio of [seed] after the queue, leaving out songs that are already in it. */
    fun appendAutoplay(seed: Song, more: List<Song>) = withController { c ->
        if (c.currentMediaItem?.mediaId != seed.id.toString()) return@withController
        val count = c.mediaItemCount
        val queued = (0 until count).mapTo(HashSet()) { c.getMediaItemAt(it).mediaId }
        val fresh = more.filter { queued.add(it.id.toString()) }
        if (fresh.isEmpty()) return@withController
        // The play order before adding, so shuffle can't drop the new songs in front of the current one.
        val order = ArrayList<Int>(count + fresh.size)
        if (c.shuffleModeEnabled) {
            val timeline = c.currentTimeline
            var w = timeline.getFirstWindowIndex(true)
            while (w != C.INDEX_UNSET && order.size < count) {
                order += w
                w = timeline.getNextWindowIndex(w, Player.REPEAT_MODE_OFF, true)
            }
        }
        val ended = c.playbackState == Player.STATE_ENDED
        c.addMediaItems(fresh.map { it.toMediaItem() })
        if (order.size == count) {
            for (i in count until count + fresh.size) order += i
            val args = Bundle().apply { putIntArray(SHUFFLE_ORDER_KEY, order.toIntArray()) }
            c.sendCustomCommand(SessionCommand(SHUFFLE_ORDER_ACTION, Bundle.EMPTY), args)
        }
        if (ended) {
            c.seekToNextMediaItem()
            c.play()
        }
    }

    /** Extends a one-song queue with its radio, unless something else was queued meanwhile. */
    fun appendRadio(seed: Song, more: List<Song>) = withController { c ->
        if (more.isEmpty() || c.mediaItemCount != 1 || c.getMediaItemAt(0).mediaId != seed.id.toString()) return@withController
        val ended = c.playbackState == Player.STATE_ENDED
        c.addMediaItems(more.map { it.toMediaItem() })
        if (ended) {
            c.seekToNextMediaItem()
            c.play()
        }
    }
}

/** The queue item for a song; the media id is the song id, which [PlayerController] maps back to the song. */
fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(Uri.parse(artUrl ?: "content://media/external/audio/albumart/$albumId"))
            .setMediaType(if (isVideo) MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
    )
    .build()

private const val SLEEP_FADE_MS = 8_000L
