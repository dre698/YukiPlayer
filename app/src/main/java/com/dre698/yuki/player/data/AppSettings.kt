package com.dre698.yuki.player.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

class BoolPref(private val prefs: SharedPreferences, private val key: String, default: Boolean) {
    private val _flow = MutableStateFlow(prefs.getBoolean(key, default))
    val flow: StateFlow<Boolean> = _flow

    fun set(value: Boolean) {
        _flow.value = value
        prefs.edit().putBoolean(key, value).apply()
    }
}

class IntPref(private val prefs: SharedPreferences, private val key: String, default: Int) {
    private val _flow = MutableStateFlow(prefs.getInt(key, default))
    val flow: StateFlow<Int> = _flow

    fun set(value: Int) {
        _flow.value = value
        prefs.edit().putInt(key, value).apply()
    }
}

class StringPref(private val prefs: SharedPreferences, private val key: String, default: String) {
    private val _flow = MutableStateFlow(prefs.getString(key, default) ?: default)
    val flow: StateFlow<String> = _flow

    fun set(value: String) {
        _flow.value = value
        prefs.edit().putString(key, value).apply()
    }
}

class StringListPref(private val prefs: SharedPreferences, private val key: String, private val default: List<String>) {
    private val _flow = MutableStateFlow(read())
    val flow: StateFlow<List<String>> = _flow

    private fun read(): List<String> {
        val raw = prefs.getString(key, null) ?: return default
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.getString(it) }
        }.getOrDefault(default)
    }

    fun set(value: List<String>) {
        _flow.value = value
        prefs.edit().putString(key, JSONArray(value).toString()).apply()
    }

    fun reset() = set(default)
}

/** The app's own blue, used until another theme color is picked. */
const val DefaultThemeColor = 0xFF1E3A8A.toInt()

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("yuki_settings", Context.MODE_PRIVATE)

    /** Kept in its own file so Android backup can leave it out; moves a key saved by older versions. */
    private val secrets = context.getSharedPreferences("yuki_secrets", Context.MODE_PRIVATE).also { target ->
        val old = prefs.getString(SECRET_KEY, null) ?: return@also
        if (target.contains(SECRET_KEY) || target.edit().putString(SECRET_KEY, old).commit()) {
            prefs.edit().remove(SECRET_KEY).apply()
        }
    }

    /** App language ("en" or "id"); also the target language of translated lyrics. */
    val language = StringPref(
        prefs, "language",
        com.dre698.yuki.player.i18n.I18n.defaultFor(java.util.Locale.getDefault().language),
    )

    /** Lyrics are translated by Google Translate unless this is on and an API key is set. */
    val useAiTranslation = BoolPref(prefs, "use_ai_translation", false)
    val aiProvider = StringPref(prefs, "ai_provider", "gemini")
    val aiApiKey = StringPref(secrets, SECRET_KEY, "")
    val aiModel = StringPref(prefs, "ai_model", "")
    val aiBaseUrl = StringPref(prefs, "ai_base_url", "https://api.openai.com/v1")
    /** How the AI translates: "natural", "literal", "poetic", "casual" or "custom" (then [aiCustomStyle] is the instruction). */
    val aiPromptStyle = StringPref(prefs, "ai_prompt_style", "natural")
    val aiCustomStyle = StringPref(prefs, "ai_custom_style", "")
    /** The user's edited prompt; blank uses the built-in one. */
    val aiCustomPrompt = StringPref(prefs, "ai_custom_prompt", "")
    /** Language lyrics are translated into; blank follows the app language. */
    val translationLang = StringPref(prefs, "translation_lang", "")
    /** Only auto-translate lyrics written in this: "all", "ja", "ko", "zh" or "latin". */
    val translateFrom = StringPref(prefs, "translate_from", "all")
    /** Shorter instructions and a cap on the lines sent per song, to spend fewer tokens. */
    val aiSafeTokens = BoolPref(prefs, "ai_safe_tokens", false)

    /** "system", "light" or "dark". */
    val themeMode = StringPref(prefs, "theme_mode", "system")

    /** Pure black backgrounds in the dark theme. */
    val amoledBlack = BoolPref(prefs, "amoled_black", false)

    /** A smaller floating nav bar and mini player. */
    val compactBars = BoolPref(prefs, "compact_bars", false)

    /** The draggable scroll handle on long lists. */
    val showScrollbar = BoolPref(prefs, "show_scrollbar", true)

    /** The nav bar spans the whole screen width and sits flush at the bottom, instead of floating as a capsule. */
    val navFullWidth = BoolPref(prefs, "nav_full_width", false)

    /** Corner radius in dp of the nav bar and the mini player; below 0 means the default for the bar size. */
    val navBarCorner = IntPref(prefs, "nav_bar_corner", -1)

    /** Speed of every animation in the app, in percent; 100 is the normal speed. */
    val animationSpeed = IntPref(prefs, "animation_speed", 100)

    /** Squircle corners (continuous curvature) on the nav bar and the player instead of plain circular arcs. */
    val smoothCorners = BoolPref(prefs, "smooth_corners", false)

    /** Tapping an empty spot of the full player closes it. */
    val tapBackgroundCloses = BoolPref(prefs, "tap_background_closes", false)

    /** Tab the app opens on: 0 Home, 1 Stream, 2 Library. */
    val startTab = IntPref(prefs, "start_tab", 0)
    /** Long titles scroll (marquee) instead of being cut off with an ellipsis. */
    val marqueeText = BoolPref(prefs, "marquee_text", true)

    /** Shows the songs that already played above the current one in the queue. */
    val showQueueHistory = BoolPref(prefs, "show_queue_history", true)

    /** Keeps shuffle on (with the same order) after the app is closed; when off, the app always starts with shuffle off. */
    val rememberShuffle = BoolPref(prefs, "remember_shuffle", true)

    /** Pause when headphones are unplugged or the Bluetooth device disconnects. */
    val pauseOnUnplug = BoolPref(prefs, "pause_on_unplug", true)
    /** Play again when headphones or Bluetooth reconnect after a pause caused by unplugging. */
    val resumeOnReconnect = BoolPref(prefs, "resume_on_reconnect", false)
    val skipSilence = BoolPref(prefs, "skip_silence", false)

    /** Skips intros and talk in streamed videos, as marked on SponsorBlock. */
    val skipNonMusic = BoolPref(prefs, "skip_non_music", false)

    /** Reports played songs to the signed-in account, so its recommendations follow them. */
    val sendHistory = BoolPref(prefs, "send_yt_history", false)

    /** Adds similar songs from YouTube Music when the queue is about to run out. */
    val autoplayRadio = BoolPref(prefs, "autoplay_radio", true)

    /** When off, closing the app from recents always stops playback instead of only when paused. */
    val keepPlayingOnClose = BoolPref(prefs, "keep_playing_on_close", true)

    /** Even out song volume with the ReplayGain tags in the files; [replayGainMode] is "track" or "album". */
    val replayGain = BoolPref(prefs, "replay_gain", false)
    val replayGainMode = StringPref(prefs, "replay_gain_mode", "track")

    /** Seconds a song fades out at its end and the next one fades in at its start; 0 is off (plain gapless). */
    val crossfadeSec = IntPref(prefs, "crossfade_sec", 0)

    /** Size limit of the streaming cache in MB; 0 is off. */
    val streamCacheMb = IntPref(prefs, "stream_cache_mb", 512)

    /** Buffers the whole song for instant seeking; read when the player is created. */
    val bufferFullSong = BoolPref(prefs, "buffer_full_song", false)

    /** Equalizer on/off, the seven band gains in dB (comma separated, see EqStore), and the saved custom presets as JSON. */
    val eqEnabled = BoolPref(prefs, "eq_enabled", false)
    val eqBands = StringPref(prefs, "eq_bands", "0.0,0.0,0.0,0.0,0.0,0.0,0.0")
    val eqCustomPresets = StringPref(prefs, "eq_custom_presets", "{}")

    /** "sliders", "graph" or "hybrid". */
    val eqViewMode = StringPref(prefs, "eq_view_mode", "hybrid")
    val hapticFeedback = BoolPref(prefs, "haptic_feedback", true)

    /** Streaming quality per connection: "low", "medium" or "lossless" (see stream.AudioQuality). */
    val qualityWifi = StringPref(prefs, "audio_quality_wifi", "lossless")
    val qualityCellular = StringPref(prefs, "audio_quality_cellular", "medium")

    /** The chip with sample rate, bitrate and codec under the seek bar. */
    val showFileInfo = BoolPref(prefs, "show_file_info", true)

    val dynamicColor = BoolPref(prefs, "dynamic_color", true)
    val albumTheme = BoolPref(prefs, "album_theme", true)
    /** The whole app takes its colors from the cover of the current song, not only the player. */
    val albumThemeApp = BoolPref(prefs, "album_theme_app", false)
    /** ARGB seed of the app theme when wallpaper colors are off. */
    val themeColor = IntPref(prefs, "theme_color", DefaultThemeColor)
    /** Palette style of the app theme, a PaletteStyle name. */
    val themeStyle = StringPref(prefs, "theme_style", "TonalSpot")
    /** What shows beside the current cover in the player: "none", "one" (only the next cover) or "both". Starts from the old on/off switch. */
    val carouselStyle = StringPref(prefs, "carousel_style", if (prefs.getBoolean("cover_carousel", true)) "both" else "none")

    /** Folders whose songs (subfolders included) are left out of the library. */
    val excludedFolders = StringListPref(prefs, "excluded_folders", emptyList())

    /** Songs shorter than this many seconds are hidden from the library (notification sounds, voice notes); 0 shows everything. */
    val minSongSeconds = IntPref(prefs, "min_song_seconds", 15)

    /** Albums with fewer songs than this are left out of the album lists; 1 shows every album. */
    val minTracksPerAlbum = IntPref(prefs, "min_tracks_per_album", 1)

    /** Lists a song under its album artist too, and shows the album artist on albums, so collaboration albums sit under the main artist. */
    val groupByAlbumArtist = BoolPref(prefs, "group_by_album_artist", false)

    /** Disk space for cached covers in MB; the least recently used are deleted past it. 0 means no limit. */
    val artCacheLimitMb = IntPref(prefs, "art_cache_limit_mb", 200)

    /** Smaller caches and lighter effects; starts on by itself on low-RAM phones. */
    val lowRamMode = BoolPref(prefs, "low_ram_mode", LowRam.detected)

    /** Pixel size of the cover in the player: 256, 512, 800 or 1600 (original, capped to keep memory safe). Lists always use small covers. */
    val artQuality = IntPref(prefs, "art_quality", 800)

    /** Palette style of the cover colors: tonal_spot, vibrant, expressive or fruit_salad. */
    val albumPalette = StringPref(prefs, "album_palette", "tonal_spot")

    /** 0 to 10: how closely the player colors follow the cover; 0 picks the most vivid color. */
    val colorAccuracy = IntPref(prefs, "color_accuracy", 0)

    /** List order per library tab, as "key:asc" / "key:desc" (see Sorts). */
    val songSort = StringPref(prefs, "sort_songs", "title:asc")
    val albumSort = StringPref(prefs, "sort_albums", "name:asc")
    val artistSort = StringPref(prefs, "sort_artists", "name:asc")
    val playlistSort = StringPref(prefs, "sort_playlists", "created:asc")

    val fetchOnline = BoolPref(prefs, "fetch_online", true)
    val preferTtml = BoolPref(prefs, "prefer_ttml", true)
    val avoidCensored = BoolPref(prefs, "avoid_censored", false)

    /** Imports the .lrc/.ttml files found next to the songs as saved lyrics whenever the library loads. */
    val autoScanLrc = BoolPref(prefs, "auto_scan_lrc", false)

    /**
     * Try-order of lyrics sources, first match wins; ids match
     * `com.dre698.yuki.player.lyrics.LyricsSourceCatalog` ("saved", "local", "apple", "better_lyrics",
     * "binimum", "lyricsplus", "lrcmux", "lrclib"). Unknown or missing ids are normalized against that
     * catalog before use, so this default only needs to match it loosely.
     */
    val lyricsSourceOrder = StringListPref(
        prefs, "lyrics_source_order",
        listOf("saved", "local", "apple", "better_lyrics", "binimum", "lyricsplus", "lrcmux", "lrclib"),
    )
    val showTranslation = BoolPref(prefs, "show_translation", true)
    val showRomanization = BoolPref(prefs, "show_romanization", true)
    val onlineRomanization = BoolPref(prefs, "online_romanization", true)
    val blurLyrics = BoolPref(prefs, "blur_lyrics", true)
    /** Blur of inactive lyrics in percent of the default. */
    val blurStrength = IntPref(prefs, "blur_strength", 100)
    /** Global lyrics lead in ms, added to every song on top of the per-song offset. Off by default: the timing error differs per lyrics file. */
    val lyricsSyncMs = IntPref(prefs, "lyrics_sync_ms", 0)
    /** "start", "center" or "end". */
    val lyricsAlign = StringPref(prefs, "lyrics_align", "start")

    /** "rounded", "sans", "serif", "mono", or an imported file. */
    val lyricsFont = StringPref(prefs, "lyrics_font", "rounded")
    /** File name of the imported lyrics font, shown in settings. */
    val lyricsFontName = StringPref(prefs, "lyrics_font_name", "")

    /** Lyrics text size in percent of the default. */
    val lyricsSize = IntPref(prefs, "lyrics_size", 100)

    /** How many lines a shared lyric card can hold. */
    val lyricCardLines = IntPref(prefs, "lyric_card_lines", 6)

    val immersiveLyrics = BoolPref(prefs, "immersive_lyrics", true)
    val autoUpdateCheck = BoolPref(prefs, "auto_update_check", true)
    val immersiveTimeout = IntPref(prefs, "immersive_timeout", 5)
    val keepScreenOnLyrics = BoolPref(prefs, "keep_screen_on_lyrics", false)
    /** One-line lyrics preview above the seek bar on the player page. */
    val lyricsPreview = BoolPref(prefs, "lyrics_preview", true)

    val artistPhotos = BoolPref(prefs, "artist_photos", true)
    val artistDelimiters = StringListPref(prefs, "artist_delimiters", ArtistSplit.DEFAULT_DELIMITERS)
    val artistWordDelimiters = StringListPref(prefs, "artist_word_delimiters", ArtistSplit.DEFAULT_WORDS)
    val artistFromTitle = BoolPref(prefs, "artist_from_title", true)

    /** Every setting as JSON for a backup file. The AI API key is left out on purpose. */
    fun exportJson(): String {
        val o = JSONObject()
        for ((k, v) in prefs.all) {
            if (k == SECRET_KEY) continue
            if (v is Boolean || v is Int || v is Long || v is String) o.put(k, v)
        }
        return o.toString(2)
    }

    /** Writes the settings of a backup file. The app has to restart afterwards to read them. */
    fun importJson(text: String): Boolean = runCatching {
        val o = JSONObject(text)
        val e = prefs.edit()
        o.keys().forEach { k ->
            if (k == SECRET_KEY) return@forEach
            when (val v = o.get(k)) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is String -> e.putString(k, v)
                else -> {}
            }
        }
        e.commit()
    }.getOrDefault(false)

    /** Clears every setting, the AI key included. The app has to restart afterwards. */
    fun reset(): Boolean = secrets.edit().clear().commit() && prefs.edit().clear().commit()

    private companion object {
        const val SECRET_KEY = "ai_api_key"
    }
}
