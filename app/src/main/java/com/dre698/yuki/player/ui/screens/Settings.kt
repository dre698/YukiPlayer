@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.screens

import com.dre698.yuki.player.playback.StreamServer
import com.dre698.yuki.player.YukiApp
import com.dre698.yuki.player.playback.StreamCache
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.dre698.yuki.player.ui.theme.themeStyleOf
import com.dre698.yuki.player.ui.theme.appDarkTheme
import com.dre698.yuki.player.data.DefaultThemeColor
import com.dre698.yuki.player.data.AppSettings
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamicColorScheme
import com.materialkolor.PaletteStyle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.horizontalScroll
import com.dre698.yuki.player.lyrics.AiTranslator
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.net.Uri
import android.os.Looper
import android.os.PowerManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.BuildConfig
import com.dre698.yuki.player.R
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Description
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.dre698.yuki.player.data.CrashLog
import com.dre698.yuki.player.data.AiUsage
import com.dre698.yuki.player.data.ArtCache
import com.dre698.yuki.player.data.ArtistImages
import com.dre698.yuki.player.data.ArtistSplit
import com.dre698.yuki.player.data.BackupInfo
import com.dre698.yuki.player.data.BackupManager
import com.dre698.yuki.player.data.BackupModule
import com.dre698.yuki.player.data.BackupSection
import com.dre698.yuki.player.data.BoolPref
import com.dre698.yuki.player.data.DailyMix
import com.dre698.yuki.player.data.IntPref
import com.dre698.yuki.player.data.LowRam
import com.dre698.yuki.player.ui.components.MaxNavBarCorner
import com.dre698.yuki.player.ui.components.navBarCornerOf
import com.dre698.yuki.player.ui.theme.AlbumSeeds
import com.dre698.yuki.player.ui.theme.MaxColorAccuracy
import com.dre698.yuki.player.data.RescanPhase
import com.dre698.yuki.player.data.RescanProgress
import com.dre698.yuki.player.data.StringPref
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.stream.AudioQuality
import com.dre698.yuki.player.ui.components.ChoiceGroup
import com.dre698.yuki.player.ui.components.CollapsingPage
import com.dre698.yuki.player.ui.components.ExpressiveSearchField
import com.dre698.yuki.player.ui.components.ExpressiveSwitch
import com.dre698.yuki.player.ui.components.ExpressiveTextField
import com.dre698.yuki.player.ui.components.PredictiveAlertDialog
import com.dre698.yuki.player.ui.components.RemovableChip
import com.dre698.yuki.player.ui.components.segment
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The pages of settings. The main page only lists these; each one is a page of its own, so a long
 * list of switches never scrolls past a screen or two. Texts are English and run through [tr] when drawn.
 */
enum class SettingsCategory(val id: String, val title: String, val subtitle: String, val icon: ImageVector) {
    GENERAL("general", "General", "Language and feedback", Icons.Rounded.Tune),
    APPEARANCE("appearance", "Appearance", "Theme, colors and layout", Icons.Rounded.Palette),
    LIBRARY("library", "Library", "Folders and artists", Icons.Rounded.LibraryMusic),
    PLAYER("player", "Player", "Cover, lyrics view and seek bar", Icons.Rounded.Album),
    PLAYBACK("playback", "Playback", "Output, silence and equalizer", Icons.Rounded.PlayCircle),
    STREAMING("streaming", "Streaming", "Audio quality and lossless sources", Icons.Rounded.Cloud),
    LYRICS("lyrics", "Lyrics", "Sources, translation and display", Icons.Rounded.Subtitles),
    AI("ai", "AI translation", "Translate lyrics with your own key", Icons.Rounded.AutoAwesome),
    BACKUP("backup", "Backup and reset", "Back up stats, lyrics, YouTube and more", Icons.Rounded.Backup),
    DEVELOPER("developer", "Developer", "Diagnostics and maintenance", Icons.Rounded.DeveloperMode),
    ABOUT("about", "About", "Version and updates", Icons.Rounded.Info),
}

/** One setting, for the search on the main page. Tapping a hit opens its [category]. */
private class Hit(val category: SettingsCategory, val icon: ImageVector, val title: String, val subtitle: String)

private val searchIndex = listOf(
    Hit(SettingsCategory.GENERAL, Icons.Rounded.Translate, "Language", "App language and lyrics translation"),
    Hit(SettingsCategory.GENERAL, Icons.Rounded.Vibration, "Haptic feedback", "Vibrate lightly when switching tabs"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.DarkMode, "App theme", "Follow the system or force light or dark"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.Contrast, "Pure black", "Use black backgrounds in the dark theme"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.ViewAgenda, "Compact bars", "A smaller navigation bar and mini player"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.Home, "Start tab", "The tab the app opens on"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.TouchApp, "Tap background to close player", "Tapping an empty spot of the full player closes it"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.Fullscreen, "Bar style", "A floating capsule or a bar across the whole screen width"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.RoundedCorner, "Bar corner radius", "Match the nav bar and mini player to your screen corners"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.RoundedCorner, "Smooth corners", "Squircle corners on the nav bar and the player"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.Speed, "Animation speed", "How fast animations run across the app"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.UnfoldMore, "Show scrollbar", "The draggable scroll handle on long lists"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.SwapHoriz, "Scrolling title", "Long titles scroll instead of being cut off"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.Wallpaper, "Wallpaper colors", "Take the accent color from your wallpaper"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.ColorLens, "Album colors in player", "Tint the player with colors from the cover"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.Brush, "Color style", "How strongly the cover colors show"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.ColorLens, "Theme color", "Pick the accent color of the app"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.Brush, "Theme style", "How the theme color is turned into a palette"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.Album, "Album colors in app", "Theme the whole app with colors from the cover"),
    Hit(SettingsCategory.APPEARANCE, Icons.Rounded.Tune, "Color accuracy", "How closely the player colors follow the cover"),
    Hit(SettingsCategory.LIBRARY, Icons.Rounded.FolderOff, "Excluded folders", "Hide songs from chosen folders"),
    Hit(SettingsCategory.LIBRARY, Icons.Rounded.Face, "Artist photos", "Download photos from Deezer"),
    Hit(SettingsCategory.LIBRARY, Icons.Rounded.AccountCircle, "Group by album artist", "List collaboration albums under the album artist (Android 11 and up)"),
    Hit(SettingsCategory.LIBRARY, Icons.Rounded.Album, "Minimum songs per album", "Hide albums with fewer songs than this from the album lists. The songs stay in your library"),
    Hit(SettingsCategory.LIBRARY, Icons.Rounded.Timer, "Minimum song length", "Hide songs shorter than this, like notification sounds and voice notes"),
    Hit(SettingsCategory.LIBRARY, Icons.AutoMirrored.Rounded.CallSplit, "Artist separators", "How tags with several artists are split"),
    Hit(SettingsCategory.LIBRARY, Icons.Rounded.DeleteSweep, "Clear artist photos", "Removes downloaded photos"),
    Hit(SettingsCategory.LIBRARY, Icons.Rounded.Sync, "Full rescan", "Ask Android to scan storage for audio files again"),
    Hit(SettingsCategory.LIBRARY, Icons.Rounded.RestartAlt, "Rebuild library", "Full rescan and forget every cached cover"),
    Hit(SettingsCategory.LIBRARY, Icons.Rounded.Album, "Cover cache limit", "The oldest covers are deleted when the cache grows past this; they load again when needed"),
    Hit(SettingsCategory.PLAYER, Icons.Rounded.ViewCarousel, "Carousel style", "Which covers show beside the current one"),
    Hit(SettingsCategory.PLAYER, Icons.Rounded.HighQuality, "Cover resolution", "How sharp the cover is in the player"),
    Hit(SettingsCategory.PLAYER, Icons.Rounded.Info, "File info", "Show sample rate, bitrate and codec under the seek bar"),
    Hit(SettingsCategory.PLAYER, Icons.Rounded.Fullscreen, "Immersive lyrics", "Hide the controls while lyrics are open and idle"),
    Hit(SettingsCategory.PLAYER, Icons.Rounded.Subtitles, "Lyrics preview", "Show the current line above the seek bar"),
    Hit(SettingsCategory.PLAYER, Icons.Rounded.Visibility, "Keep screen on", "While lyrics are open"),
    Hit(SettingsCategory.PLAYBACK, Icons.Rounded.Headphones, "Pause on unplug", "Pause when headphones are unplugged or Bluetooth disconnects"),
    Hit(SettingsCategory.PLAYBACK, Icons.Rounded.Shuffle, "Remember shuffle", "Keep shuffle and its order after the app is closed"),
    Hit(SettingsCategory.PLAYBACK, Icons.Rounded.History, "Show queue history", "Show the songs already played above the current one in the queue"),
    Hit(SettingsCategory.PLAYBACK, Icons.Rounded.BatteryFull, "Battery optimization", "Stop Android from limiting playback in the background"),
    Hit(SettingsCategory.PLAYBACK, Icons.Rounded.PlayCircle, "Resume on reconnect", "Play again when headphones or Bluetooth reconnect after pausing on unplug"),
    Hit(SettingsCategory.PLAYBACK, Icons.Rounded.Radio, "Autoplay similar songs", "Add similar songs from YouTube Music when the queue is about to end"),
    Hit(SettingsCategory.PLAYBACK, Icons.Rounded.FastForward, "Skip silence", "Skip quiet parts at the start, middle and end of songs"),
    Hit(SettingsCategory.PLAYBACK, Icons.Rounded.ContentCut, "Skip non-music parts", "Skip intros and talk in streamed videos, using SponsorBlock"),
    Hit(SettingsCategory.PLAYBACK, Icons.Rounded.History, "Send listening history", "Add the songs you play to your YouTube Music history. Needs sign-in"),
    Hit(SettingsCategory.PLAYBACK, Icons.Rounded.SwapHoriz, "Fade between songs", "Fade out the end of a song and fade in the next"),
    Hit(SettingsCategory.PLAYBACK, Icons.Rounded.GraphicEq, "Equalizer", "Shape the sound with a seven-band equalizer"),
    Hit(SettingsCategory.STREAMING, Icons.Rounded.Wifi, "Wi-Fi quality", "Streaming quality on Wi-Fi"),
    Hit(SettingsCategory.STREAMING, Icons.Rounded.SignalCellularAlt, "Mobile data quality", "Streaming quality on mobile data"),
    Hit(SettingsCategory.STREAMING, Icons.Rounded.Storage, "Streaming cache", "Replayed songs are not downloaded again"),
    Hit(SettingsCategory.STREAMING, Icons.Rounded.FastForward, "Buffer the whole song", "Instant seeking, uses more data. Applies after the app restarts"),
    Hit(SettingsCategory.STREAMING, Icons.Rounded.Dns, "Lossless sources", "Add an addon server to stream lossless"),
    Hit(SettingsCategory.LYRICS, Icons.Rounded.CloudDownload, "Fetch lyrics online", "Look up lyrics automatically when none are saved"),
    Hit(SettingsCategory.LYRICS, Icons.Rounded.FormatListNumbered, "Lyrics source priority", "Choose which lyrics source is tried first"),
    Hit(SettingsCategory.LYRICS, Icons.Rounded.Sync, "Prefer word-synced lyrics", "Try TTML sources first for per-word timing"),
    Hit(SettingsCategory.LYRICS, Icons.Rounded.VisibilityOff, "Avoid censored lyrics", "Prefer sources without masked words"),
    Hit(SettingsCategory.LYRICS, Icons.Rounded.Subtitles, "Auto-scan lyrics files", "Import .lrc and .ttml files next to your songs when the library loads"),
    Hit(SettingsCategory.LYRICS, Icons.Rounded.Translate, "Show translation", "Translated to the app language automatically"),
    Hit(SettingsCategory.LYRICS, Icons.Rounded.SortByAlpha, "Show romanization", "Written in Latin letters for CJK, Cyrillic, Hangul and more"),
    Hit(SettingsCategory.LYRICS, Icons.Rounded.Translate, "Online romanization", "Readings for Japanese kanji"),
    Hit(SettingsCategory.LYRICS, Icons.Rounded.BlurOn, "Blur inactive lines", "Android 12 and newer"),
    Hit(SettingsCategory.LYRICS, Icons.Rounded.DeleteSweep, "Clear lyrics cache", "Removes fetched lyrics. Files you chose are kept."),
    Hit(SettingsCategory.LYRICS, Icons.Rounded.DeleteForever, "Reset imported lyrics", "Removes every lyric you imported, kept or auto-scanned"),
    Hit(SettingsCategory.AI, Icons.Rounded.AutoAwesome, "Translate with AI", "Off: lyrics are translated with Google Translate"),
    Hit(SettingsCategory.AI, Icons.Rounded.Insights, "AI usage report", "Tokens spent and the latest AI requests"),
    Hit(SettingsCategory.AI, Icons.Rounded.Brush, "Translation style", "Natural, literal, poetic, casual or your own instruction"),
    Hit(SettingsCategory.AI, Icons.Rounded.Tune, "Safe token mode", "Shorter instructions and at most 200 lines per song"),
    Hit(SettingsCategory.BACKUP, Icons.Rounded.FileUpload, "Create backup", "Choose what to save and where"),
    Hit(SettingsCategory.BACKUP, Icons.Rounded.FileDownload, "Restore backup", "Bring back data from a backup file"),
    Hit(SettingsCategory.BACKUP, Icons.Rounded.History, "Recent backups", "Restore from a backup you made earlier"),
    Hit(SettingsCategory.DEVELOPER, Icons.Rounded.Shuffle, "Regenerate daily mix", "Throw away today's mix and build a new one"),
    Hit(SettingsCategory.DEVELOPER, Icons.Rounded.Brush, "Regenerate album colors", "Forget the picked cover colors so they are computed again"),
    Hit(SettingsCategory.DEVELOPER, Icons.Rounded.Insights, "Recalculate stats", "Rebuild the day counts and streak from your listening history"),
    Hit(SettingsCategory.BACKUP, Icons.Rounded.RestartAlt, "Reset settings", "Back to the defaults. The app restarts."),
    Hit(SettingsCategory.ABOUT, Icons.Rounded.SystemUpdate, "Check for updates", "Looks for a new version when the app opens"),
    Hit(SettingsCategory.ABOUT, Icons.Rounded.Update, "Check for updates now", "Shows what changed since your version"),
    Hit(SettingsCategory.DEVELOPER, Icons.Rounded.Memory, "Device capabilities", "Audio output, decoders and memory of this phone"),
    Hit(SettingsCategory.DEVELOPER, Icons.Rounded.BugReport, "Last crash log", "The error from the last time the app crashed"),
    Hit(SettingsCategory.DEVELOPER, Icons.Rounded.Description, "Share app log", "Send this app's recent log as a text file"),
    Hit(SettingsCategory.DEVELOPER, Icons.Rounded.BugReport, "Trigger test crash", "Closes the app on purpose to check the crash log"),
)

private fun Hit.matches(q: String): Boolean =
    title.contains(q, true) || tr(title).contains(q, true) || subtitle.contains(q, true) || tr(subtitle).contains(q, true)

/** The main page: a search field over a list of categories, each a coloured glyph, a name and a line about it. */
@Composable
fun SettingsScreen(
    bottomPadding: Dp,
    onOpenCategory: (SettingsCategory) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    val q = query.trim()

    CollapsingPage(tr("Settings"), onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ExpressiveSearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = tr("Search settings"),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (q.isEmpty()) {
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(24.dp)),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val scheme = MaterialTheme.colorScheme
                    // Three container colours in turn, so the glyphs follow the wallpaper or album colours.
                    val tints = listOf(
                        scheme.primaryContainer to scheme.onPrimaryContainer,
                        scheme.secondaryContainer to scheme.onSecondaryContainer,
                        scheme.tertiaryContainer to scheme.onTertiaryContainer,
                    )
                    SettingsCategory.entries.forEachIndexed { i, c ->
                        val (bg, fg) = tints[i % tints.size]
                        CategoryRow(c, bg, fg) { onOpenCategory(c) }
                    }
                }
                Text(
                    "Yuki Player ${BuildConfig.VERSION_NAME}",
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            } else {
                val hits = searchIndex.filter { it.matches(q) }
                if (hits.isEmpty()) {
                    Text(
                        tr("No settings found"),
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                } else {
                    Column(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(24.dp)),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        hits.forEach { h ->
                            RowFrame(
                                icon = h.icon,
                                title = tr(h.title),
                                subtitle = "${tr(h.category.title)} · ${tr(h.subtitle)}",
                                onClick = { onOpenCategory(h.category) },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.padding(bottom = bottomPadding))
        }
    }
}

@Composable
private fun CategoryRow(category: SettingsCategory, container: Color, onContainer: Color, onClick: () -> Unit) {
    Row(
        Modifier.segment().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
            Icon(category.icon, null, Modifier.size(24.dp), tint = onContainer)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(tr(category.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                tr(category.subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One category as a page. The sub pages (separators, folders, lyrics order, equalizer, sources) open from here. */
@Composable
fun SettingsCategoryScreen(
    category: SettingsCategory,
    bottomPadding: Dp,
    onOpenArtistSeparators: () -> Unit,
    onOpenExcludedFolders: () -> Unit,
    onOpenLyricsSourceOrder: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenStreamingSources: () -> Unit,
    onOpenDeviceCapabilities: () -> Unit,
    onBack: () -> Unit,
) {
    CollapsingPage(tr(category.title), onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            when (category) {
                SettingsCategory.GENERAL -> GeneralPage()
                SettingsCategory.APPEARANCE -> AppearancePage()
                SettingsCategory.LIBRARY -> LibraryPage(onOpenExcludedFolders, onOpenArtistSeparators)
                SettingsCategory.PLAYER -> PlayerPage()
                SettingsCategory.PLAYBACK -> PlaybackPage(onOpenEqualizer)
                SettingsCategory.STREAMING -> StreamingPage(onOpenStreamingSources)
                SettingsCategory.LYRICS -> LyricsPage(onOpenLyricsSourceOrder)
                SettingsCategory.AI -> AiPage()
                SettingsCategory.BACKUP -> BackupPage()
                SettingsCategory.DEVELOPER -> DeveloperPage(onOpenDeviceCapabilities)
                SettingsCategory.ABOUT -> AboutPage()
            }
            Spacer(Modifier.padding(bottom = bottomPadding))
        }
    }
}

@Composable
private fun GeneralPage() {
    val settings = LocalContext.current.yuki.settings
    Section(tr("Language")) {
        val language by settings.language.flow.collectAsStateWithLifecycle()
        Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(
                tr("App language and lyrics translation"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.padding(top = 8.dp))
            ChoiceGroup(listOf("en" to "English", "id" to "Bahasa Indonesia"), language) { settings.language.set(it) }
        }
    }
    Section(tr("Feedback")) {
        SwitchRow(tr("Haptic feedback"), tr("Vibrate lightly when switching tabs"), settings.hapticFeedback, Icons.Rounded.Vibration)
    }
    Section(tr("Performance")) {
        SwitchRow(tr("Low RAM mode"), tr("Uses less memory; on by itself on phones with 2 GB of RAM or less"), settings.lowRamMode, Icons.Rounded.Memory)
    }
}

private val ThemeColorOptions: List<Int> = listOf(DefaultThemeColor) + listOf(
    0xFFF44336, 0xFFE91E63, 0xFF9C27B0, 0xFF673AB7, 0xFF3F51B5, 0xFF2196F3, 0xFF00BCD4,
    0xFF009688, 0xFF4CAF50, 0xFFFFEB3B, 0xFFFF9800, 0xFF795548, 0xFF607D8B,
).map { it.toInt() }

/** Preset swatches and a custom color. Picking one turns the wallpaper colors off. */
@Composable
private fun ThemeColorPicker(settings: AppSettings) {
    val selected by settings.themeColor.flow.collectAsStateWithLifecycle()
    val styleName by settings.themeStyle.flow.collectAsStateWithLifecycle()
    val wallpaper by settings.dynamicColor.flow.collectAsStateWithLifecycle()
    val usesWallpaper = wallpaper && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val dark = appDarkTheme()
    var picking by remember { mutableStateOf(false) }
    fun pick(color: Int) {
        settings.themeColor.set(color)
        settings.dynamicColor.set(false)
    }
    Column(Modifier.segment().padding(vertical = 12.dp)) {
        Box(Modifier.padding(horizontal = 20.dp)) {
            RowHeader(Icons.Rounded.ColorLens, tr("Theme color"), tr("Pick the accent color of the app"))
        }
        Row(
            Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ThemeColorOptions.forEach { color ->
                ColorTile(color, !usesWallpaper && selected == color, themeStyleOf(styleName), dark) { pick(color) }
            }
        }
        TextButton(
            shapes = ButtonDefaults.shapes(),
            onClick = { picking = true },
            modifier = Modifier.padding(start = 12.dp, top = 4.dp),
        ) { Text(tr("Custom color")) }
    }
    if (picking) {
        CustomColorDialog(selected, onDismiss = { picking = false }) {
            pick(it)
            picking = false
        }
    }
}

/** A swatch of the scheme a seed gives: primary container on top, tertiary container below. */
@Composable
private fun ColorTile(color: Int, selected: Boolean, style: PaletteStyle, dark: Boolean, onClick: () -> Unit) {
    val scheme = remember(color, style, dark) {
        dynamicColorScheme(seedColor = Color(color), isDark = dark, style = style, specVersion = ColorSpec.SpecVersion.SPEC_2025)
    }
    Box(
        Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(scheme.surfaceContainerHighest).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.size(44.dp).clip(CircleShape)) {
            Box(Modifier.fillMaxWidth().weight(1f).background(scheme.primaryContainer))
            Box(Modifier.fillMaxWidth().weight(1f).background(scheme.tertiaryContainer))
        }
        Box(
            Modifier.size(if (selected) 26.dp else 18.dp).clip(CircleShape).background(scheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = scheme.onPrimary)
        }
    }
}

@Composable
private fun CustomColorDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val start = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) } }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var saturation by remember { mutableFloatStateOf(start[1]) }
    var value by remember { mutableFloatStateOf(start[2]) }
    val color = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value))
    PredictiveAlertDialog(
        onDismiss = onDismiss,
        title = tr("Custom color"),
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { onPick(color) }) { Text(tr("Save")) } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(tr("Cancel")) } },
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(20.dp)).background(Color(color)))
            Text("H", Modifier.padding(top = 12.dp))
            Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)
            Text("S")
            Slider(value = saturation, onValueChange = { saturation = it })
            Text("V")
            Slider(value = value, onValueChange = { value = it })
        }
    }
}

@Composable
private fun ThemeStylePicker(pref: StringPref) {
    val style by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RowHeader(Icons.Rounded.Brush, tr("Theme style"), tr("How the theme color is turned into a palette"))
        Spacer(Modifier.padding(top = 8.dp))
        ChoiceGroup(
            PaletteStyle.entries.map { it.name to it.name.replace(Regex("(?<=[a-z])(?=[A-Z])"), " ") },
            style,
            perRow = 2,
        ) { pref.set(it) }
    }
}

@Composable
private fun AppearancePage() {
    val settings = LocalContext.current.yuki.settings
    ThemePreview()
    Section(tr("Theme")) {
        val themeMode by settings.themeMode.flow.collectAsStateWithLifecycle()
        Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
            RowHeader(Icons.Rounded.DarkMode, tr("App theme"), tr("Follow the system or force light or dark"))
            Spacer(Modifier.padding(top = 8.dp))
            ChoiceGroup(
                listOf("system" to tr("System"), "light" to tr("Light"), "dark" to tr("Dark")),
                themeMode,
            ) { settings.themeMode.set(it) }
        }
        SwitchRow(tr("Pure black"), tr("Use black backgrounds in the dark theme"), settings.amoledBlack, Icons.Rounded.Contrast)
    }
    Section(tr("Colors")) {
        val albumInApp by settings.albumThemeApp.flow.collectAsStateWithLifecycle()
        val wallpaper by settings.dynamicColor.flow.collectAsStateWithLifecycle()
        // Below Android 12 there are no wallpaper colors, whatever the saved switch says.
        val wallpaperOn = wallpaper && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        // One color source at a time: the others hide while wallpaper or album colors are on.
        // If both were saved as on, the album colors win, as they do in the theme.
        AnimatedVisibility(!albumInApp) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SwitchRow(tr("Wallpaper colors"), tr("Take the accent color from your wallpaper"), settings.dynamicColor, Icons.Rounded.Wallpaper)
                }
                AnimatedVisibility(!wallpaperOn) {
                    ThemeColorPicker(settings)
                }
                // Theme style also shapes the wallpaper colors, so it stays with them.
                ThemeStylePicker(settings.themeStyle)
            }
        }
        AnimatedVisibility(albumInApp || !wallpaperOn) {
            SwitchRow(tr("Album colors in app"), tr("Theme the whole app with colors from the cover"), settings.albumThemeApp, Icons.Rounded.Album)
        }
        SwitchRow(tr("Album colors in player"), tr("Tint the player with colors from the cover"), settings.albumTheme, Icons.Rounded.ColorLens)
        val albumInPlayer by settings.albumTheme.flow.collectAsStateWithLifecycle()
        // These only change the cover colors, so they need one of the two album switches.
        AnimatedVisibility(albumInApp || albumInPlayer) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val paletteKey by settings.albumPalette.flow.collectAsStateWithLifecycle()
                Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    RowHeader(Icons.Rounded.Brush, tr("Color style"), tr("How strongly the cover colors show"))
                    Spacer(Modifier.padding(top = 8.dp))
                    ChoiceGroup(
                        listOf("tonal_spot" to "Tonal Spot", "vibrant" to "Vibrant", "expressive" to "Expressive", "fruit_salad" to "Fruit Salad"),
                        paletteKey,
                        perRow = 2,
                    ) { settings.albumPalette.set(it) }
                }
                ColorAccuracyPicker(settings.colorAccuracy)
            }
        }
    }
    Section(tr("Layout")) {
        SwitchRow(tr("Compact bars"), tr("A smaller navigation bar and mini player"), settings.compactBars, Icons.Rounded.ViewAgenda)
        SwitchRow(tr("Scrolling title"), tr("Long titles scroll instead of being cut off"), settings.marqueeText, Icons.Rounded.SwapHoriz)
        SwitchRow(tr("Tap background to close player"), tr("Tapping an empty spot of the full player closes it"), settings.tapBackgroundCloses, Icons.Rounded.TouchApp)
        NavBarStylePicker(settings.navFullWidth)
        NavBarCornerPicker(settings.navBarCorner, settings.compactBars)
        SwitchRow(tr("Smooth corners"), tr("Squircle corners on the nav bar and the player"), settings.smoothCorners, Icons.Rounded.RoundedCorner)
        AnimationSpeedPicker(settings.animationSpeed)
        SwitchRow(tr("Show scrollbar"), tr("The draggable scroll handle on long lists"), settings.showScrollbar, Icons.Rounded.UnfoldMore)
    }
    Section(tr("Startup")) {
        StartTabPicker(settings.startTab)
    }
}

/** A small mock of the mini player in the colours the app has right now, so a change shows before leaving the page. */
@Composable
private fun ThemePreview() {
    val s = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
            .clip(RoundedCornerShape(28.dp)).background(s.surfaceContainerHigh).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(s.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, Modifier.size(32.dp), tint = s.onPrimaryContainer)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("Yuki Player", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = s.onSurface)
            Text(tr("Preview"), style = MaterialTheme.typography.bodySmall, color = s.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(s.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(0.6f).fillMaxHeight().background(s.primary))
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(48.dp).clip(CircleShape).background(s.primary), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, null, tint = s.onPrimary)
        }
    }
}

@Composable
private fun LibraryPage(onOpenExcludedFolders: () -> Unit, onOpenArtistSeparators: () -> Unit) {
    val context = LocalContext.current
    val app = context.yuki
    val settings = app.settings
    val scope = rememberCoroutineScope()
    // false: full rescan, true: rebuild; null: no dialog.
    var confirmRescan by remember { mutableStateOf<Boolean?>(null) }
    var rescanBusy by remember { mutableStateOf<String?>(null) }
    var rescanProgress by remember { mutableStateOf(RescanProgress(RescanPhase.FINDING)) }
    confirmRescan?.let { rebuild ->
        PredictiveAlertDialog(
            onDismiss = { confirmRescan = null },
            title = if (rebuild) tr("Rebuild library?") else tr("Rescan storage?"),
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    confirmRescan = null
                    rescanProgress = RescanProgress(if (rebuild) RescanPhase.CLEARING else RescanPhase.FINDING)
                    rescanBusy = if (rebuild) tr("Rebuilding library") else tr("Rescanning storage")
                    scope.launch {
                        val n = runCatching { app.rescanLibrary(rebuild) { rescanProgress = it } }.getOrNull()
                        rescanBusy = null
                        if (n != null) Toast.makeText(context, tr("Songs found") + ": $n", Toast.LENGTH_SHORT).show()
                    }
                }) { Text(if (rebuild) tr("Rebuild") else tr("Rescan")) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmRescan = null }) { Text(tr("Cancel")) } },
        ) {
            Text(
                if (rebuild) tr("Android scans storage again, every cached cover is deleted and the library reloads. Covers load again from your files. Playlists, stats and lyrics are kept.")
                else tr("Android scans storage again and the library reloads. This can take a minute. Playlists, stats and lyrics are kept.")
            )
        }
    }
    rescanBusy?.let { title ->
        PredictiveAlertDialog(onDismiss = {}, title = title, confirmButton = {}, dismissButton = {}) {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(rescanProgress.label(), style = MaterialTheme.typography.bodyMedium)
                    Text("${(rescanProgress.overall * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(12.dp))
                LinearWavyProgressIndicator(progress = { rescanProgress.overall }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    Section(tr("Folders")) {
        ActionRow(tr("Excluded folders"), tr("Hide songs from chosen folders"), Icons.Rounded.FolderOff, onClick = onOpenExcludedFolders)
    }
    Section(tr("Filtering")) {
        MinDurationPicker(settings.minSongSeconds)
        MinTracksPicker(settings.minTracksPerAlbum)
    }
    Section(tr("Artists")) {
        SwitchRow(tr("Artist photos"), tr("Download photos from Deezer"), settings.artistPhotos, Icons.Rounded.Face)
        SwitchRow(tr("Group by album artist"), tr("List collaboration albums under the album artist (Android 11 and up)"), settings.groupByAlbumArtist, Icons.Rounded.AccountCircle)
        ActionRow(tr("Artist separators"), tr("How tags with several artists are split"), Icons.AutoMirrored.Rounded.CallSplit, onClick = onOpenArtistSeparators)
        ActionRow(tr("Clear artist photos"), tr("Removes downloaded photos"), icon = Icons.Rounded.DeleteSweep) {
            ArtistImages.clear(context)
            Toast.makeText(context, tr("Artist photos cleared"), Toast.LENGTH_SHORT).show()
        }
    }
    Section(tr("Cache")) {
        ArtCacheLimitPicker(settings.artCacheLimitMb)
    }
    Section(tr("Maintenance")) {
        ActionRow(tr("Full rescan"), tr("Ask Android to scan storage for audio files again"), icon = Icons.Rounded.Sync) { confirmRescan = false }
        ActionRow(tr("Rebuild library"), tr("Full rescan and forget every cached cover"), icon = Icons.Rounded.RestartAlt, destructive = true) { confirmRescan = true }
    }
}

@Composable
private fun PlayerPage() {
    val settings = LocalContext.current.yuki.settings
    Section(tr("Cover")) {
        CarouselStylePicker(settings.carouselStyle)
        ArtQualityPicker(settings.artQuality)
        SwitchRow(tr("File info"), tr("Show sample rate, bitrate and codec under the seek bar"), settings.showFileInfo, Icons.Rounded.Info)
    }
    Section(tr("Lyrics view")) {
        SwitchRow(tr("Immersive lyrics"), tr("Hide the controls while lyrics are open and idle"), settings.immersiveLyrics, Icons.Rounded.Fullscreen)
        val immersive by settings.immersiveLyrics.flow.collectAsStateWithLifecycle()
        AnimatedVisibility(immersive) {
            val timeout by settings.immersiveTimeout.flow.collectAsStateWithLifecycle()
            Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
                RowHeader(Icons.Rounded.Timer, tr("Immersive delay"), null)
                Spacer(Modifier.padding(top = 8.dp))
                ChoiceGroup(listOf(3, 5, 8, 12).map { it to "${it}s" }, timeout) { settings.immersiveTimeout.set(it) }
            }
        }
        SwitchRow(tr("Lyrics preview"), tr("Show the current line above the seek bar"), settings.lyricsPreview, Icons.Rounded.Subtitles)
        SwitchRow(tr("Keep screen on"), tr("While lyrics are open"), settings.keepScreenOnLyrics, Icons.Rounded.Visibility)
        LyricCardLinesPicker(settings.lyricCardLines)
    }
}

@Composable
private fun PlaybackPage(onOpenEqualizer: () -> Unit) {
    val context = LocalContext.current
    val settings = context.yuki.settings
    var unrestricted by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    val batteryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        unrestricted = isIgnoringBatteryOptimizations(context)
        if (unrestricted) Toast.makeText(context, tr("Battery optimization disabled"), Toast.LENGTH_SHORT).show()
    }
    Section(tr("Casting")) {
        CastRow()
    }
    Section(tr("Output")) {
        SwitchRow(tr("Pause on unplug"), tr("Pause when headphones are unplugged or Bluetooth disconnects"), settings.pauseOnUnplug, Icons.Rounded.Headphones)
        SwitchRow(tr("Resume on reconnect"), tr("Play again when headphones or Bluetooth reconnect after pausing on unplug"), settings.resumeOnReconnect, Icons.Rounded.PlayCircle)
        SwitchRow(tr("Skip silence"), tr("Skip quiet parts at the start, middle and end of songs"), settings.skipSilence, Icons.Rounded.FastForward)
        SwitchRow(tr("Skip non-music parts"), tr("Skip intros and talk in streamed videos, using SponsorBlock"), settings.skipNonMusic, Icons.Rounded.ContentCut)
        SwitchRow(tr("Send listening history"), tr("Add the songs you play to your YouTube Music history. Needs sign-in"), settings.sendHistory, Icons.Rounded.History)
        SwitchRow(tr("Keep playing after close"), tr("Keep music playing when the app is swiped away from recents"), settings.keepPlayingOnClose, Icons.Rounded.PlayCircle)
        ActionRow(
            tr("Battery optimization"),
            tr(if (unrestricted) "Already disabled, playback is not limited in the background" else "Stop Android from limiting playback in the background"),
            Icons.Rounded.BatteryFull,
        ) {
            if (unrestricted) {
                Toast.makeText(context, tr("Battery optimization is already disabled"), Toast.LENGTH_SHORT).show()
            } else {
                val request = Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:${context.packageName}"))
                runCatching { batteryLauncher.launch(request) }.onFailure {
                    runCatching { batteryLauncher.launch(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
            }
        }
    }
    Section(tr("Queue")) {
        SwitchRow(tr("Remember shuffle"), tr("Keep shuffle and its order after the app is closed"), settings.rememberShuffle, Icons.Rounded.Shuffle)
        SwitchRow(tr("Show queue history"), tr("Show the songs already played above the current one in the queue"), settings.showQueueHistory, Icons.Rounded.History)
        SwitchRow(tr("Autoplay similar songs"), tr("Add similar songs from YouTube Music when the queue is about to end"), settings.autoplayRadio, Icons.Rounded.Radio)
    }
    Section(tr("Volume")) {
        SwitchRow(tr("ReplayGain"), tr("Even out the volume of songs with the ReplayGain tags in the files"), settings.replayGain, Icons.AutoMirrored.Rounded.VolumeUp)
        val replayGain by settings.replayGain.flow.collectAsStateWithLifecycle()
        AnimatedVisibility(replayGain) {
            val mode by settings.replayGainMode.flow.collectAsStateWithLifecycle()
            Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
                RowHeader(Icons.Rounded.Album, tr("ReplayGain mode"), null)
                Spacer(Modifier.padding(top = 8.dp))
                ChoiceGroup(listOf("track" to tr("Track"), "album" to tr("Album")), mode) { settings.replayGainMode.set(it) }
                Text(
                    tr("Album mode keeps the loudness differences between the songs of an album"),
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Section(tr("Transition")) {
        FadePicker(settings.crossfadeSec)
    }
    Section(tr("Sound")) {
        ActionRow(tr("Equalizer"), tr("Shape the sound with a seven-band equalizer"), Icons.Rounded.GraphicEq, onClick = onOpenEqualizer)
    }
}

@Composable
private fun StreamingPage(onOpenStreamingSources: () -> Unit) {
    val app = LocalContext.current.yuki
    val settings = app.settings
    Section(tr("Quality")) {
        QualityPicker(tr("Wi-Fi quality"), settings.qualityWifi, AudioQuality.LOSSLESS, Icons.Rounded.Wifi)
        QualityPicker(tr("Mobile data quality"), settings.qualityCellular, AudioQuality.MEDIUM, Icons.Rounded.SignalCellularAlt)
    }
    Section(tr("Sources")) {
        val addons by app.addons.flow.collectAsStateWithLifecycle()
        ActionRow(
            tr("Lossless sources"),
            if (addons.isEmpty()) tr("Add an addon server to stream lossless") else "${addons.count { it.enabled }}/${addons.size} ${tr("active")}",
            Icons.Rounded.Dns,
            onClick = onOpenStreamingSources,
        )
    }
    Section(tr("Cache")) {
        SwitchRow(tr("Buffer the whole song"), tr("Instant seeking, uses more data. Applies after the app restarts"), settings.bufferFullSong, Icons.Rounded.FastForward)
        StreamCacheSetting(app)
    }
}

@Composable
private fun StreamCacheSetting(app: YukiApp) {
    val limit by app.settings.streamCacheMb.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    val used by produceState(0L, version) { value = withContext(Dispatchers.IO) { StreamCache.size(app) } }
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RowHeader(Icons.Rounded.Storage, tr("Streaming cache"), tr("Replayed songs are not downloaded again"))
        Spacer(Modifier.padding(top = 8.dp))
        ChoiceGroup(listOf(0 to tr("Off"), 256 to "256M", 512 to "512M", 1024 to "1G", 2048 to "2G"), limit) {
            app.settings.streamCacheMb.set(it)
            scope.launch {
                withContext(Dispatchers.IO) { StreamCache.trim(app) }
                version++
            }
        }
    }
    ActionRow(
        tr("Clear streaming cache"),
        android.text.format.Formatter.formatShortFileSize(app, used),
        Icons.Rounded.DeleteSweep,
    ) {
        scope.launch {
            withContext(Dispatchers.IO) { StreamCache.clear(app) }
            version++
        }
    }
}

@Composable
private fun LyricsPage(onOpenLyricsSourceOrder: () -> Unit) {
    val context = LocalContext.current
    val app = context.yuki
    val settings = app.settings
    Section(tr("Fetching")) {
        SwitchRow(tr("Fetch lyrics online"), tr("Look up lyrics automatically when none are saved"), settings.fetchOnline, Icons.Rounded.CloudDownload)
        ActionRow(tr("Lyrics source priority"), tr("Choose which lyrics source is tried first"), Icons.Rounded.FormatListNumbered, onClick = onOpenLyricsSourceOrder)
        SwitchRow(tr("Prefer word-synced lyrics"), tr("Try TTML sources first for per-word timing"), settings.preferTtml, Icons.Rounded.Sync)
        SwitchRow(tr("Auto-scan lyrics files"), tr("Import .lrc and .ttml files next to your songs when the library loads"), settings.autoScanLrc, Icons.Rounded.Subtitles)
        SwitchRow(
            tr("Avoid censored lyrics"),
            tr("Prefer sources without masked words like ****. Clear the lyrics cache to refetch."),
            settings.avoidCensored,
            Icons.Rounded.VisibilityOff,
        )
    }
    Section(tr("Display")) {
        SwitchRow(tr("Show translation"), tr("Translated to the app language automatically"), settings.showTranslation, Icons.Rounded.Translate)
        SwitchRow(tr("Show romanization"), tr("Written in Latin letters for CJK, Cyrillic, Hangul and more"), settings.showRomanization, Icons.Rounded.SortByAlpha)
        SwitchRow(tr("Online romanization"), tr("Readings for Japanese kanji (uses Google Translate)"), settings.onlineRomanization, Icons.Rounded.Language)
        SwitchRow(tr("Blur inactive lines"), tr("Android 12 and newer"), settings.blurLyrics, Icons.Rounded.BlurOn)
    }
    var confirmResetSaved by remember { mutableStateOf(false) }
    if (confirmResetSaved) {
        PredictiveAlertDialog(
            onDismiss = { confirmResetSaved = false },
            title = tr("Reset imported lyrics?"),
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    confirmResetSaved = false
                    app.lyrics.clearAllSaved { n ->
                        Toast.makeText(context, tr("Imported lyrics removed") + ": $n", Toast.LENGTH_SHORT).show()
                    }
                }) { Text(tr("Reset")) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmResetSaved = false }) { Text(tr("Cancel")) } },
        ) {
            Text(tr("Lyrics you imported, kept or auto-scanned are removed. Fetched lyrics and the files themselves stay."))
        }
    }
    Section(tr("Storage")) {
        ActionRow(tr("Clear lyrics cache"), tr("Removes fetched lyrics. Files you chose are kept."), icon = Icons.Rounded.DeleteSweep) {
            app.lyrics.clearAllCache {
                Toast.makeText(context, tr("Lyrics cache cleared"), Toast.LENGTH_SHORT).show()
            }
        }
        ActionRow(tr("Reset imported lyrics"), tr("Removes every lyric you imported, kept or auto-scanned"), icon = Icons.Rounded.DeleteForever, destructive = true) {
            confirmResetSaved = true
        }
    }
}

@Composable
private fun AiPage() {
    val context = LocalContext.current
    val settings = context.yuki.settings
    val target by settings.translationLang.flow.collectAsStateWithLifecycle()
    val from by settings.translateFrom.flow.collectAsStateWithLifecycle()
    Section(tr("Translation language"), footer = tr("Auto-translate only runs for the chosen source. The translate button always works.")) {
        Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(tr("Translate to"), fontWeight = FontWeight.SemiBold)
            ChoiceGroup(
                listOf("" to tr("App language"), "id" to "Indonesia", "en" to "English", "ja" to "日本語", "ko" to "한국어", "zh-CN" to "中文"),
                target,
                perRow = 2,
            ) { settings.translationLang.set(it) }
            Spacer(Modifier.padding(top = 8.dp))
            Text(tr("Auto-translate from"), fontWeight = FontWeight.SemiBold)
            ChoiceGroup(
                listOf("all" to tr("All"), "ja" to tr("Japanese"), "ko" to tr("Korean"), "zh" to tr("Chinese"), "latin" to tr("Latin script")),
                from,
                perRow = 3,
            ) { settings.translateFrom.set(it) }
        }
    }
    Section(tr("AI translation")) {
        val useAi by settings.useAiTranslation.flow.collectAsStateWithLifecycle()
        SwitchRow(tr("Translate with AI"), tr("Off: lyrics are translated with Google Translate"), settings.useAiTranslation, Icons.Rounded.AutoAwesome)
        if (useAi) {
            val provider by settings.aiProvider.flow.collectAsStateWithLifecycle()
            val model by settings.aiModel.flow.collectAsStateWithLifecycle()
            val key by settings.aiApiKey.flow.collectAsStateWithLifecycle()
            Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
                ChoiceGroup(listOf("gemini" to "Gemini", "openai" to "OpenAI-compatible"), if (provider == "openai") "openai" else "gemini") { code ->
                    // A model name of one provider means nothing to the other.
                    if (provider != code) settings.aiModel.set("")
                    settings.aiProvider.set(code)
                }
                Spacer(Modifier.padding(top = 8.dp))
                PrefTextField(tr("API key"), settings.aiApiKey, secret = true)
                if (key.isBlank()) {
                    Text(
                        tr("Without an API key Google Translate is still used."),
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (provider != "openai") {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        },
                    ) { Text(tr("Get a free Gemini API key")) }
                    Spacer(Modifier.padding(top = 8.dp))
                    Text(tr("Gemini model"), fontWeight = FontWeight.SemiBold)
                    ChoiceGroup(
                        listOf(
                            "gemini-3.5-flash-lite" to "3.5 Flash-Lite",
                            "gemini-3.8-flash" to "3.8 Flash",
                            "gemini-4-hydrogen" to "4 Hydrogen",
                            "gemini-4-neon" to "4 Neon",
                            "gemini-4-carbon" to "4 Carbon",
                        ),
                        model.ifBlank { "gemini-3.5-flash-lite" },
                        perRow = 2,
                    ) { settings.aiModel.set(it) }
                }
                Spacer(Modifier.padding(top = 8.dp))
                PrefTextField(tr("Model (optional)"), settings.aiModel)
                if (provider == "openai") {
                    Spacer(Modifier.padding(top = 8.dp))
                    PrefTextField("Base URL", settings.aiBaseUrl)
                }
            }
        }
    }
    AiStyleSection()
    AiUsageSection()
}

/** How the AI words its translation, and a mode that spends fewer tokens. Only shown while AI translation is on. */
@Composable
private fun AiStyleSection() {
    val settings = LocalContext.current.yuki.settings
    val useAi by settings.useAiTranslation.flow.collectAsStateWithLifecycle()
    if (!useAi) return
    val style by settings.aiPromptStyle.flow.collectAsStateWithLifecycle()
    val safe by settings.aiSafeTokens.flow.collectAsStateWithLifecycle()
    val saved by settings.aiCustomPrompt.flow.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf<String?>(null) }
    draft?.let { text ->
        PredictiveAlertDialog(
            onDismiss = { draft = null },
            title = tr("AI prompt"),
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    val value = text.trim()
                    settings.aiCustomPrompt.set(if (value == AiTranslator.defaultPrompt(safe).trim()) "" else value)
                    draft = null
                }) { Text(tr("Save")) }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { draft = AiTranslator.defaultPrompt(safe) }) { Text(tr("Reset")) }
            },
        ) {
            Column {
                Text(tr("Keep {target}, {style}, {lines} and the JSON array rule."), style = MaterialTheme.typography.bodySmall)
                ExpressiveTextField(value = text, onValueChange = { draft = it }, singleLine = false, minLines = 6, maxLines = 12)
            }
        }
    }
    Section(
        tr("Translation style"),
        footer = tr("Only the wording changes. The rules that keep every translation matched to its line always stay."),
    ) {
        Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
            ChoiceGroup(
                listOf("natural" to tr("Natural"), "literal" to tr("Literal"), "poetic" to tr("Poetic"), "casual" to tr("Casual"), "custom" to tr("Custom")),
                style,
                perRow = 3,
            ) { settings.aiPromptStyle.set(it) }
            Text(
                tr(
                    when (style) {
                        "literal" -> "Stays close to the wording of each line, even if it sounds less natural."
                        "poetic" -> "Keeps imagery, rhythm and emotion over word-for-word accuracy."
                        "casual" -> "Everyday spoken language, the way a native speaker would say it."
                        "custom" -> "Your own instruction, for example: keep honorifics and translate names."
                        else -> "Translates the meaning naturally and keeps the tone of the song."
                    },
                ),
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (style == "custom") {
                Spacer(Modifier.padding(top = 8.dp))
                PrefTextField(tr("Your instruction"), settings.aiCustomStyle)
            }
        }
        TextButton(shapes = ButtonDefaults.shapes(), onClick = { draft = saved.ifBlank { AiTranslator.defaultPrompt(safe) } }) {
            Text(tr("View or edit AI prompt"))
        }
        SwitchRow(
            tr("Safe token mode"),
            if (safe) tr("On: shorter instructions and at most 200 lines per song") else tr("Off: full instructions and every line"),
            settings.aiSafeTokens,
            Icons.Rounded.Tune,
        )
    }
}

private fun aiKindLabel(kind: String) = when (kind) {
    "playlist" -> "AI playlist"
    "daily_mix" -> "Daily mix refine"
    else -> "Lyrics translation"
}

/** Tokens the AI has spent and its latest requests, as the provider reported them. */
@Composable
private fun AiUsageSection() {
    val totals by AiUsage.totals.collectAsStateWithLifecycle()
    val calls by AiUsage.calls.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    val numbers = remember { NumberFormat.getIntegerInstance() }
    if (confirmClear) {
        PredictiveAlertDialog(
            onDismiss = { confirmClear = false },
            title = tr("Clear usage report?"),
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    AiUsage.clear()
                    confirmClear = false
                }) { Text(tr("Clear")) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmClear = false }) { Text(tr("Cancel")) } },
        ) {
            Text(tr("The totals and the list of requests are removed. This does not change anything at your AI provider."))
        }
    }
    Section(tr("AI usage"), footer = tr("Counts come from the replies of the AI provider and are kept on this phone only.")) {
        if (totals.calls == 0) {
            RowFrame(Icons.Rounded.Insights, tr("No AI requests yet"), tr("They show up here after lyrics are translated with AI"))
        } else {
            RowFrame(
                Icons.Rounded.Insights,
                "${numbers.format(totals.tokens)} ${tr("tokens")}",
                "${tr("In")} ${numbers.format(totals.prompt)} · ${tr("Out")} ${numbers.format(totals.output)} · ${tr("Thinking")} ${numbers.format(totals.thought)}",
            )
            RowFrame(
                Icons.Rounded.AutoAwesome,
                "${numbers.format(totals.calls)} ${tr("requests")}",
                if (totals.failed > 0) "${numbers.format(totals.failed)} ${tr("failed")}" else tr("None failed"),
            )
        }
    }
    if (calls.isNotEmpty()) {
        Section(tr("Recent requests")) {
            val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
            calls.take(30).forEach { c ->
                val name = (if (c.provider == "openai") "OpenAI" else "Gemini") + " · " + c.model
                val whenMade = format.format(Date(c.at))
                RowFrame(
                    if (c.ok) Icons.Rounded.AutoAwesome else Icons.Rounded.BugReport,
                    name,
                    if (c.ok) {
                        buildString {
                            append(whenMade).append(" · ").append(tr(aiKindLabel(c.kind)))
                            append(" · ").append(tr("In")).append(' ').append(numbers.format(c.promptTokens))
                            append(" · ").append(tr("Out")).append(' ').append(numbers.format(c.outputTokens))
                            if (c.thoughtTokens > 0) append(" · ").append(tr("Thinking")).append(' ').append(numbers.format(c.thoughtTokens))
                        }
                    } else {
                        "$whenMade · ${tr("Failed")}" + if (c.error.isNotBlank()) " · ${c.error}" else ""
                    },
                    destructive = !c.ok,
                )
            }
        }
        Section(tr("Reset")) {
            ActionRow(tr("Clear usage report"), tr("Removes the totals and the list of requests"), Icons.Rounded.DeleteSweep, destructive = true) { confirmClear = true }
        }
    }
}

@Composable
private fun BackupPage() {
    val context = LocalContext.current
    val app = context.yuki
    val settings = app.settings
    val scope = rememberCoroutineScope()
    val manager = remember { BackupManager(app) }

    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var history by remember { mutableStateOf(manager.history()) }

    // Create
    var showCreate by remember { mutableStateOf(false) }
    var createSections by remember { mutableStateOf(BackupSection.entries.filterNot { it.secret }.toSet()) }
    var createPassword by remember { mutableStateOf("") }
    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            busy = tr("Creating backup…")
            progress = 0f
            val result = runCatching { manager.export(uri, createSections, createPassword.ifEmpty { null }) { progress = it } }
            busy = null
            createPassword = ""
            history = manager.history()
            Toast.makeText(
                context,
                result.exceptionOrNull()?.let { tr(it.message ?: "Backup failed") } ?: tr("Backup saved"),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    // Restore
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    var restoreInfo by remember { mutableStateOf<BackupInfo?>(null) }
    var restoreSections by remember { mutableStateOf(emptySet<BackupSection>()) }
    var restorePassword by remember { mutableStateOf("") }
    // Opens the restore dialog for a file; one from the recent list is dropped from it when it can't be read any more.
    fun openRestore(uri: Uri, fromHistory: Boolean) {
        scope.launch {
            runCatching { manager.inspect(uri) }
                .onSuccess { info ->
                    restoreUri = uri
                    restoreInfo = info
                    restoreSections = if (info.legacy) setOf(BackupSection.SETTINGS) else info.modules.map { it.section }.toSet()
                    restorePassword = ""
                }
                .onFailure {
                    if (fromHistory) {
                        manager.forget(uri.toString())
                        history = manager.history()
                        Toast.makeText(context, tr("That backup file is no longer available"), Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(context, tr(it.message ?: "Import failed"), Toast.LENGTH_LONG).show()
                    }
                }
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openRestore(uri, fromHistory = false)
    }

    var confirmReset by remember { mutableStateOf(false) }
    if (confirmReset) {
        PredictiveAlertDialog(
            onDismiss = { confirmReset = false },
            title = tr("Reset all settings?"),
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    confirmReset = false
                    if (settings.reset()) restartApp(context)
                }) { Text(tr("Reset")) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmReset = false }) { Text(tr("Cancel")) } },
        ) {
            Text(tr("Every setting goes back to its default, including the AI key. Your library and history are kept."))
        }
    }

    if (showCreate) {
        val needsPassword = createSections.any { it.secret }
        val ready = createSections.isNotEmpty() && (!needsPassword || createPassword.length >= 4)
        PredictiveAlertDialog(
            onDismiss = { showCreate = false },
            title = tr("Create backup"),
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), enabled = ready, onClick = {
                    showCreate = false
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                    createLauncher.launch("yuki_backup_$stamp.zip")
                }) { Text(tr("Create")) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { showCreate = false }) { Text(tr("Cancel")) } },
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BackupSection.entries.forEach { s ->
                    BackupCheckRow(s, null, s in createSections) { on ->
                        createSections = if (on) createSections + s else createSections - s
                    }
                }
                AnimatedVisibility(needsPassword) {
                    Column(Modifier.padding(top = 12.dp)) {
                        Text(
                            tr("Keys and accounts are encrypted with this password. You need it to restore them; it is not stored anywhere."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        ExpressiveTextField(
                            value = createPassword,
                            onValueChange = { createPassword = it },
                            label = { Text(tr("Password (at least 4 characters)")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            visualTransformation = PasswordVisualTransformation(),
                        )
                    }
                }
            }
        }
    }

    val info = restoreInfo
    val uri = restoreUri
    if (info != null && uri != null) {
        val needsPassword = info.modules.any { it.section in restoreSections && it.encrypted }
        val close = { restoreInfo = null; restoreUri = null }
        PredictiveAlertDialog(
            onDismiss = { close() },
            title = tr("Restore backup"),
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), enabled = restoreSections.isNotEmpty(), onClick = {
                    val sections = restoreSections
                    val password = restorePassword.ifEmpty { null }
                    close()
                    scope.launch {
                        busy = tr("Restoring…")
                        progress = 0f
                        val result = runCatching { manager.restore(uri, sections, password) { progress = it } }
                        busy = null
                        val failure = result.exceptionOrNull()
                        if (failure != null) {
                            Toast.makeText(context, tr(failure.message ?: "Restore failed"), Toast.LENGTH_LONG).show()
                        } else if (result.getOrDefault(false)) {
                            Toast.makeText(context, tr("Backup restored. Restarting…"), Toast.LENGTH_SHORT).show()
                            restartApp(context)
                        } else {
                            Toast.makeText(context, tr("Backup restored"), Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text(tr("Restore")) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { close() }) { Text(tr("Cancel")) } },
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (info.legacy) {
                    Text(tr("A settings file from an older version. Your settings will be replaced."))
                } else {
                    val whenMade = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(info.createdAt))
                    Text(
                        listOf(whenMade, info.device, info.appVersion.takeIf { it.isNotEmpty() }?.let { "v$it" })
                            .filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${tr("Backup format")} ${info.schema} · " +
                            android.text.format.Formatter.formatShortFileSize(context, info.modules.sumOf { it.sizeBytes }),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    info.modules.forEach { m ->
                        BackupCheckRow(m.section, m, m.section in restoreSections) { on ->
                            restoreSections = if (on) restoreSections + m.section else restoreSections - m.section
                        }
                    }
                    Text(
                        tr("What you select replaces what is on this phone. If something fails, it is put back as it was."),
                        modifier = Modifier.padding(top = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AnimatedVisibility(needsPassword) {
                        ExpressiveTextField(
                            value = restorePassword,
                            onValueChange = { restorePassword = it },
                            label = { Text(tr("Backup password")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            visualTransformation = PasswordVisualTransformation(),
                        )
                    }
                }
            }
        }
    }

    busy?.let { title ->
        PredictiveAlertDialog(
            onDismiss = {},
            title = title,
            confirmButton = {},
            dismissButton = {},
        ) {
            LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
    }

    Section(tr("Backup"), footer = tr("A backup is one file. Choose what goes in it: stats, lyrics, playlists, YouTube and more.")) {
        ActionRow(tr("Create backup"), tr("Choose what to save and where"), icon = Icons.Rounded.FileUpload) { showCreate = true }
        ActionRow(tr("Restore backup"), tr("Bring back data from a backup file"), icon = Icons.Rounded.FileDownload) {
            restoreLauncher.launch(arrayOf("application/zip", "application/json", "application/octet-stream", "*/*"))
        }
    }
    if (history.isNotEmpty()) {
        Section(tr("Recent backups"), footer = tr("Tap one to restore from it. Clearing the list does not delete the files.")) {
            history.forEach { r ->
                val whenMade = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.createdAt))
                val size = if (r.sizeBytes > 0) android.text.format.Formatter.formatShortFileSize(context, r.sizeBytes) else null
                ActionRow(
                    r.name,
                    listOfNotNull(whenMade, size, "${r.sections.size} ${tr("sections")}").joinToString(" · "),
                    Icons.Rounded.History,
                ) { openRestore(Uri.parse(r.uri), fromHistory = true) }
            }
            ActionRow(tr("Clear recent backups"), tr("Removes the list only, not the files"), icon = Icons.Rounded.DeleteSweep) {
                manager.clearHistory()
                history = manager.history()
            }
        }
    }
    Section(tr("Reset")) {
        ActionRow(tr("Reset settings"), tr("Back to the defaults. The app restarts."), icon = Icons.Rounded.RestartAlt, destructive = true) {
            confirmReset = true
        }
    }
}

/** One-tap repairs for data that Yuki derives and keeps for a while. None of them deletes what you listened to. */
private enum class MaintenanceAction(
    val title: String,
    val subtitle: String,
    val dialogTitle: String,
    val body: String,
    val confirmLabel: String,
    val icon: ImageVector,
) {
    DAILY_MIX(
        "Regenerate daily mix", "Throw away today's mix and build a new one",
        "Regenerate daily mix?", "Today's daily mix is replaced with a new pick of songs. It is kept for the rest of the day again.",
        "Regenerate", Icons.Rounded.Shuffle,
    ),
    COLORS(
        "Regenerate album colors", "Forget the picked cover colors so they are computed again",
        "Regenerate album colors?", "The colors picked from covers are forgotten and computed again the next time a song plays. Your color settings stay.",
        "Regenerate", Icons.Rounded.Brush,
    ),
    STATS(
        "Recalculate stats", "Rebuild the day counts and streak from your listening history",
        "Recalculate stats?", "Active days and the streak are rebuilt from the saved listening history and broken counters are repaired. Nothing you listened to is deleted.",
        "Recalculate", Icons.Rounded.Insights,
    ),
}

private fun BackupSection.icon(): ImageVector = when (this) {
    BackupSection.SETTINGS -> Icons.Rounded.Tune
    BackupSection.PLAYLISTS -> Icons.AutoMirrored.Rounded.QueueMusic
    BackupSection.STATS -> Icons.Rounded.Insights
    BackupSection.LYRICS -> Icons.Rounded.Subtitles
    BackupSection.YT_LIBRARY -> Icons.Rounded.PlayCircle
    BackupSection.KEYS -> Icons.Rounded.Key
    BackupSection.YT_ACCOUNT -> Icons.Rounded.AccountCircle
}

/** A section with a checkbox. In a restore, [module] says how much of it the file holds. */
@Composable
private fun BackupCheckRow(section: BackupSection, module: BackupModule?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        RowIcon(section.icon(), destructive = false)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tr(section.label), fontWeight = FontWeight.SemiBold)
            Text(
                tr(section.description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val extra = buildList {
                if (module != null && module.count > 0) add("${module.count} ${tr("items")}")
                if (module != null && module.sizeBytes > 0) add(android.text.format.Formatter.formatShortFileSize(context, module.sizeBytes))
                if (section.secret) add(tr("Needs a password"))
            }
            if (extra.isNotEmpty()) {
                Text(
                    extra.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (section.secret) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** Tools to check and repair the app. */
@Composable
private fun DeveloperPage(onOpenDeviceCapabilities: () -> Unit) {
    val context = LocalContext.current
    val app = context.yuki
    val scope = rememberCoroutineScope()
    var crash by remember { mutableStateOf(CrashLog.read(context)) }
    var showCrash by remember { mutableStateOf(false) }
    var confirmTestCrash by remember { mutableStateOf(false) }
    Section(tr("Diagnostics")) {
        ActionRow(tr("Device capabilities"), tr("Audio output, decoders and memory of this phone"), Icons.Rounded.Memory, onClick = onOpenDeviceCapabilities)
        if (crash != null) {
            ActionRow(tr("Last crash log"), tr("The error from the last time the app crashed"), Icons.Rounded.BugReport) { showCrash = true }
        }
        ActionRow(tr("Share app log"), tr("Send this app's recent log as a text file"), Icons.Rounded.Description) {
            scope.launch {
                val text = CrashLog.appLog()
                if (text.isBlank()) Toast.makeText(context, tr("No log available"), Toast.LENGTH_SHORT).show()
                else runCatching { CrashLog.share(context, text, "yuki-log.txt") }
            }
        }
        ActionRow(tr("Trigger test crash"), tr("Closes the app on purpose to check the crash log"), Icons.Rounded.BugReport, destructive = true) {
            confirmTestCrash = true
        }
    }
    if (showCrash) crash?.let { text ->
        PredictiveAlertDialog(
            onDismiss = { showCrash = false },
            title = tr("Last crash log"),
            confirmButton = {
                Row {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Yuki crash log", text))
                        Toast.makeText(context, tr("Copied"), Toast.LENGTH_SHORT).show()
                    }) { Text(tr("Copy")) }
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                        runCatching { CrashLog.share(context, text, "yuki-crash.txt") }
                    }) { Text(tr("Share")) }
                }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    CrashLog.clear(context)
                    crash = null
                    showCrash = false
                }) { Text(tr("Delete")) }
            },
        ) {
            Text(
                text,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
            )
        }
    }
    if (confirmTestCrash) {
        PredictiveAlertDialog(
            onDismiss = { confirmTestCrash = false },
            title = tr("Trigger test crash?"),
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    confirmTestCrash = false
                    Handler(Looper.getMainLooper()).post { throw RuntimeException("Test crash triggered from settings") }
                }) { Text(tr("Crash")) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmTestCrash = false }) { Text(tr("Cancel")) } },
        ) {
            Text(tr("The app closes right away. Open it again and the error shows up under Last crash log."))
        }
    }
    var confirmMaintenance by remember { mutableStateOf<MaintenanceAction?>(null) }
    confirmMaintenance?.let { action ->
        PredictiveAlertDialog(
            onDismiss = { confirmMaintenance = null },
            title = tr(action.dialogTitle),
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    confirmMaintenance = null
                    val message = when (action) {
                        MaintenanceAction.DAILY_MIX -> {
                            DailyMix.regenerate(context)
                            "Daily mix regenerated"
                        }
                        MaintenanceAction.COLORS -> {
                            AlbumSeeds.clear()
                            "Album colors regenerated"
                        }
                        MaintenanceAction.STATS ->
                            if (app.history.recalculate()) "Stats recalculated and repaired" else "Stats recalculated, nothing needed repair"
                    }
                    Toast.makeText(context, tr(message), Toast.LENGTH_SHORT).show()
                }) { Text(tr(action.confirmLabel)) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmMaintenance = null }) { Text(tr("Cancel")) } },
        ) {
            Text(tr(action.body))
        }
    }
    Section(tr("Maintenance")) {
        MaintenanceAction.entries.forEach { action ->
            ActionRow(tr(action.title), tr(action.subtitle), icon = action.icon) { confirmMaintenance = action }
        }
    }
}

@Composable
private fun AboutPage() {
    val context = LocalContext.current
    val app = context.yuki
    val s = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
            .clip(RoundedCornerShape(28.dp)).background(s.surfaceContainerHigh).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The launcher icon's two layers, drawn at 108/72 of the box so only the visible 72dp part of the adaptive icon shows.
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
            Image(painterResource(R.mipmap.ic_launcher_background), null, Modifier.requiredSize(96.dp))
            Image(painterResource(R.mipmap.ic_launcher_foreground), null, Modifier.requiredSize(96.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text("Yuki Player", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "${tr("Version")} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodyMedium,
                color = s.onSurfaceVariant,
            )
        }
    }
    Section(tr("Updates")) {
        SwitchRow(tr("Check for updates"), tr("Looks for a new version when the app opens"), app.settings.autoUpdateCheck, Icons.Rounded.SystemUpdate)
        ActionRow(tr("Check for updates now"), tr("Shows what changed since your version"), icon = Icons.Rounded.Update) { app.updater.check(manual = true) }
    }
}

/** Starts the launcher activity again and ends this process, so every setting is read afresh. */
private fun restartApp(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK) }
    if (intent != null) context.startActivity(intent)
    Handler(Looper.getMainLooper()).postDelayed({ Runtime.getRuntime().exit(0) }, 300)
}

@Composable
private fun Section(title: String, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title,
        modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
    )
    Column(
        Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(24.dp)),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
    if (footer != null) {
        Text(
            footer,
            modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The round glyph at the start of a row. */
@Composable
private fun RowIcon(icon: ImageVector, destructive: Boolean = false) {
    val s = MaterialTheme.colorScheme
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(if (destructive) s.errorContainer else s.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (destructive) s.onErrorContainer else s.onSecondaryContainer)
    }
}

/** Glyph, title and a line of text, for a row that carries a control of its own underneath. */
@Composable
private fun RowHeader(icon: ImageVector, title: String, subtitle: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RowIcon(icon)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A tappable row: glyph, title, subtitle, and an optional [trailing] control. */
@Composable
private fun RowFrame(
    icon: ImageVector?,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    destructive: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.segment()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            RowIcon(icon, destructive)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontWeight = FontWeight.SemiBold,
                color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, pref: BoolPref, icon: ImageVector? = null) {
    val checked by pref.flow.collectAsStateWithLifecycle()
    RowFrame(icon, title, subtitle, onClick = { pref.set(!checked) }) {
        ExpressiveSwitch(checked) { pref.set(it) }
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean =
    (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)

@Composable
private fun CastRow() {
    val context = LocalContext.current
    val info by StreamServer.info.collectAsStateWithLifecycle()
    val toggle: () -> Unit = {
        if (info != null) StreamServer.stop()
        else if (!StreamServer.start()) Toast.makeText(context, tr("Connect to Wi-Fi first"), Toast.LENGTH_SHORT).show()
    }
    val subtitle = info?.let { "${it.url}\nPIN ${it.pin}" } ?: tr("Play on any browser on the same Wi-Fi")
    RowFrame(Icons.Rounded.Cast, tr("Cast"), subtitle, onClick = toggle) {
        ExpressiveSwitch(info != null) { toggle() }
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, icon: ImageVector? = null, destructive: Boolean = false, onClick: () -> Unit) {
    RowFrame(icon, title, subtitle, onClick = onClick, destructive = destructive)
}

/** Which tab the app opens on. */
@Composable
private fun StartTabPicker(pref: IntPref) {
    val tab by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RowHeader(Icons.Rounded.Home, tr("Start tab"), null)
        Spacer(Modifier.padding(top = 8.dp))
        ChoiceGroup(listOf(0 to tr("Home"), 1 to tr("Stream"), 2 to tr("Library")), tab) { pref.set(it) }
        Text(
            tr("The tab the app opens on"),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The line above the bar while a rescan runs. */
private fun RescanProgress.label(): String = when (phase) {
    RescanPhase.CLEARING -> tr("Clearing covers")
    RescanPhase.FINDING -> tr("Looking for audio files")
    RescanPhase.SCANNING -> tr("Scanning files") + if (total > 0) " · $done / $total" else ""
    RescanPhase.LOADING -> tr("Loading library")
}

/** How much disk the cached album covers may use. */
@Composable
private fun ArtCacheLimitPicker(pref: IntPref) {
    val mb by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RowHeader(Icons.Rounded.Album, tr("Cover cache limit"), null)
        Spacer(Modifier.padding(top = 8.dp))
        ChoiceGroup(
            listOf(100, 200, 500, 1000, 0).map { it to if (it == 0) tr("No limit") else if (it >= 1000) "${it / 1000} GB" else "$it MB" },
            mb,
        ) { pref.set(it) }
        Text(
            tr("The oldest covers are deleted when the cache grows past this; they load again when needed"),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Which covers show beside the current one in the player. */
@Composable
private fun CarouselStylePicker(pref: StringPref) {
    val style by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RowHeader(Icons.Rounded.ViewCarousel, tr("Carousel style"), tr("Which covers show beside the current one"))
        Spacer(Modifier.padding(top = 8.dp))
        ChoiceGroup(
            listOf("none" to tr("No peek"), "one" to tr("One peek"), "both" to tr("Both sides")),
            style,
        ) { pref.set(it) }
    }
}

/** How sharp the cover is in the player; lists always use small covers. */
@Composable
private fun ArtQualityPicker(pref: IntPref) {
    val px by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RowHeader(Icons.Rounded.HighQuality, tr("Cover resolution"), tr("How sharp the cover is in the player"))
        Spacer(Modifier.padding(top = 8.dp))
        ChoiceGroup(
            listOf(256 to tr("Low"), 512 to tr("Medium"), 800 to tr("High"), ArtCache.ORIGINAL_PX to tr("Original")),
            px,
        ) { pref.set(it) }
        Text(
            when (px) {
                256 -> tr("256 px: lightest on memory and battery")
                512 -> tr("512 px: balanced")
                800 -> tr("800 px: sharp on most screens")
                else -> tr("Up to 1600 px: sharpest, uses the most memory")
            },
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Hides songs shorter than the chosen length, such as notification sounds and voice notes. */
@Composable
private fun MinDurationPicker(pref: IntPref) {
    val seconds by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RowHeader(Icons.Rounded.Timer, tr("Minimum song length"), null)
        Spacer(Modifier.padding(top = 8.dp))
        ChoiceGroup(listOf(0, 10, 15, 30, 60, 120).map { it to if (it == 0) tr("Off") else "${it}s" }, seconds) { pref.set(it) }
        Text(
            tr("Hide songs shorter than this, like notification sounds and voice notes"),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Hides albums with fewer songs than the chosen number, such as lone singles. */
@Composable
private fun MinTracksPicker(pref: IntPref) {
    val tracks by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RowHeader(Icons.Rounded.Album, tr("Minimum songs per album"), null)
        Spacer(Modifier.padding(top = 8.dp))
        ChoiceGroup(listOf(1, 2, 3, 4, 5).map { it to if (it == 1) tr("Off") else "$it" }, tracks) { pref.set(it) }
        Text(
            tr("Hide albums with fewer songs than this from the album lists. The songs stay in your library"),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Off or a few seconds of fade out and fade in between songs. */
@Composable
private fun FadePicker(pref: IntPref) {
    val seconds by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RowHeader(Icons.Rounded.SwapHoriz, tr("Fade between songs"), null)
        Spacer(Modifier.padding(top = 8.dp))
        ChoiceGroup(listOf(0, 3, 6, 9, 12).map { it to if (it == 0) tr("Off") else "${it}s" }, seconds) { pref.set(it) }
        Text(
            tr("Fade out the end of a song and fade in the next"),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The current value of a slider, in a small capsule beside its title so it never touches the text next to it. */
@Composable
private fun ValueChip(text: String) {
    Text(
        text,
        modifier = Modifier
            .padding(start = 12.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        maxLines = 1,
    )
}

/** 0 to 10: from the most vivid color of the cover to the one closest to how the cover really looks. */
@Composable
private fun ColorAccuracyPicker(pref: IntPref) {
    val level by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                RowHeader(Icons.Rounded.Tune, tr("Color accuracy"), tr("How closely the player colors follow the cover"))
            }
            ValueChip(if (level == 0) tr("Default") else "$level/$MaxColorAccuracy")
        }
        Slider(
            value = level.toFloat(),
            onValueChange = { v -> v.roundToInt().let { if (it != level) pref.set(it) } },
            valueRange = 0f..MaxColorAccuracy.toFloat(),
            steps = MaxColorAccuracy - 1,
        )
        Text(
            tr("Low picks the most vivid color of the cover, high stays closer to its real colors"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A slider for how many lines fit on a shared lyric card. */
@Composable
private fun LyricCardLinesPicker(pref: IntPref) {
    val value by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                RowHeader(Icons.Rounded.Subtitles, tr("Lyric card lines"), tr("Most lines you can pick for a shared card"))
            }
            ValueChip("$value")
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { v -> v.roundToInt().let { if (it != value) pref.set(it) } },
            valueRange = 1f..20f,
            steps = 18,
        )
    }
}

/** Floating capsule or a bar across the whole screen width. */
@Composable
private fun NavBarStylePicker(pref: BoolPref) {
    val fullWidth by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RowHeader(Icons.Rounded.Fullscreen, tr("Bar style"), null)
        Spacer(Modifier.padding(top = 8.dp))
        ChoiceGroup(listOf(false to tr("Default"), true to tr("Full width")), fullWidth) { pref.set(it) }
        Text(
            tr("A floating capsule or a bar across the whole screen width"),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A slider for the corner radius of the nav bar and mini player; the bar behind the page shows each change as it is made. */
@Composable
private fun NavBarCornerPicker(pref: IntPref, compactPref: BoolPref) {
    val stored by pref.flow.collectAsStateWithLifecycle()
    val compact by compactPref.flow.collectAsStateWithLifecycle()
    val value = navBarCornerOf(stored, compact).value.toInt()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                RowHeader(Icons.Rounded.RoundedCorner, tr("Bar corner radius"), tr("Match the nav bar and mini player to your screen corners"))
            }
            ValueChip("${value}dp")
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { v -> v.roundToInt().let { if (it != value) pref.set(it) } },
            valueRange = 0f..MaxNavBarCorner.toFloat(),
        )
        if (stored >= 0) {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = { pref.set(-1) }) { Text(tr("Reset")) }
        }
    }
}

/** A slider for how fast the app animates, in steps of 0.25x. */
@Composable
private fun AnimationSpeedPicker(pref: IntPref) {
    val value by pref.flow.collectAsStateWithLifecycle()
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                RowHeader(Icons.Rounded.Speed, tr("Animation speed"), if (LowRam.on) tr("Off while low RAM mode is on") else tr("How fast animations run across the app"))
            }
            ValueChip(if (value == 0 || LowRam.on) tr("Off") else "${value / 100f}x")
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { v -> (v / 25f).roundToInt().times(25).let { if (it != value) pref.set(it) } },
            valueRange = 0f..200f,
            steps = 7,
            enabled = !LowRam.on,
        )
        if (value != 100 && !LowRam.on) {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = { pref.set(100) }) { Text(tr("Reset")) }
        }
    }
}

/** Low, Medium or Lossless for one kind of connection, with what the chosen one costs in data. */
@Composable
private fun QualityPicker(title: String, pref: StringPref, default: AudioQuality, icon: ImageVector) {
    val key by pref.flow.collectAsStateWithLifecycle()
    val current = AudioQuality.fromKey(key, default)
    Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
        RowHeader(icon, title, null)
        Spacer(Modifier.padding(top = 8.dp))
        ChoiceGroup(AudioQuality.entries.map { it to tr(it.label) }, current) { pref.set(it.key) }
        Text(
            "${tr(current.detail)} · ${current.hourly}",
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArtistSeparatorsScreen(bottomPadding: Dp, onBack: () -> Unit) {
    val settings = LocalContext.current.yuki.settings
    val chars by settings.artistDelimiters.flow.collectAsStateWithLifecycle()
    val words by settings.artistWordDelimiters.flow.collectAsStateWithLifecycle()
    val fromTitle by settings.artistFromTitle.flow.collectAsStateWithLifecycle()
    var charInput by remember { mutableStateOf("") }
    var wordInput by remember { mutableStateOf("") }
    var sample by remember { mutableStateOf("Artist A feat. Artist B; Artist C") }

    CollapsingPage(tr("Artist separators"), onBack) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Section(tr("Characters")) {
            Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(tr("Split wherever one of these appears"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    chars.forEach { d ->
                        RemovableChip("\"$d\"") { settings.artistDelimiters.set(chars - d) }
                    }
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ExpressiveTextField(
                        value = charInput,
                        onValueChange = { charInput = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text(tr("e.g. / or &")) },
                    )
                    IconButton(shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            if (charInput.isNotEmpty() && charInput !in chars) settings.artistDelimiters.set(chars + charInput)
                            charInput = ""
                        },
                    ) { Icon(Icons.Rounded.Add, tr("Add")) }
                }
            }
        }

        Section(tr("Words")) {
            Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(tr("Split on these words, with spaces around them"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    words.forEach { w ->
                        RemovableChip(w) { settings.artistWordDelimiters.set(words - w) }
                    }
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ExpressiveTextField(
                        value = wordInput,
                        onValueChange = { wordInput = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text(tr("e.g. x or and")) },
                    )
                    IconButton(shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            val w = wordInput.trim()
                            if (w.isNotEmpty() && w !in words) settings.artistWordDelimiters.set(words + w)
                            wordInput = ""
                        },
                    ) { Icon(Icons.Rounded.Add, tr("Add")) }
                }
            }
        }

        Section(tr("Options")) {
            SwitchRow(tr("Featured artists in title"), tr("Also read \"(feat. X)\" from the song title"), settings.artistFromTitle)
            ActionRow(tr("Reset to defaults"), tr("Restore the default separators")) {
                settings.artistDelimiters.reset()
                settings.artistWordDelimiters.reset()
            }
        }

        Section(tr("Preview")) {
            Column(Modifier.segment().padding(horizontal = 20.dp, vertical = 12.dp)) {
                ExpressiveTextField(value = sample, onValueChange = { sample = it }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                val parts = remember(sample, chars, words, fromTitle) {
                    ArtistSplit.collect(sample, if (fromTitle) sample else "", chars, words, fromTitle)
                }
                Text(
                    parts.joinToString("  •  "),
                    modifier = Modifier.padding(top = 12.dp),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.padding(bottom = bottomPadding))
    }
    }
}

@Composable
private fun PrefTextField(label: String, pref: StringPref, secret: Boolean = false) {
    val value by pref.flow.collectAsStateWithLifecycle()
    ExpressiveTextField(
        value = value,
        onValueChange = { pref.set(it) },
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
    )
}
