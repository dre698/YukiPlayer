@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import com.dre698.yuki.player.ui.theme.GoogleSansRounded
import com.dre698.yuki.player.ui.theme.roundedTypography
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.PlaylistStore
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.data.TagEditor
import com.dre698.yuki.player.data.formatTime
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.ui.screens.SongArt
import com.dre698.yuki.player.ui.screens.VideoRequest
import com.dre698.yuki.player.ui.screens.groupShape
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** What the audio file itself says about its stream. */
private data class FileInfo(val codec: String?, val sampleRate: Int?, val kbps: Int?, val channels: Int?, val sizeBytes: Long)

private suspend fun loadFileInfo(context: Context, song: Song): FileInfo? = withContext(Dispatchers.IO) {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(context, song.uri, null)
        val format = (0 until extractor.trackCount)
            .map(extractor::getTrackFormat)
            .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            ?: return@withContext null
        val size = runCatching {
            context.contentResolver.openFileDescriptor(song.uri, "r")?.use { it.statSize }
        }.getOrNull()?.coerceAtLeast(0L) ?: 0L
        val bps = when {
            format.containsKey(MediaFormat.KEY_BIT_RATE) -> format.getInteger(MediaFormat.KEY_BIT_RATE).toLong()
            song.durationMs > 0 && size > 0 -> size * 8000 / song.durationMs
            else -> 0L
        }
        val codec = when (val mime = format.getString(MediaFormat.KEY_MIME).orEmpty().removePrefix("audio/")) {
            "mpeg" -> "MP3"
            "mp4a-latm" -> "AAC"
            "raw" -> song.path?.substringAfterLast('.', "")?.uppercase(Locale.ROOT)?.ifEmpty { null } ?: "PCM"
            "" -> null
            else -> mime.uppercase(Locale.ROOT)
        }
        FileInfo(
            codec = codec,
            sampleRate = format.takeIf { it.containsKey(MediaFormat.KEY_SAMPLE_RATE) }?.getInteger(MediaFormat.KEY_SAMPLE_RATE),
            kbps = (bps / 1000).toInt().takeIf { it > 0 },
            channels = format.takeIf { it.containsKey(MediaFormat.KEY_CHANNEL_COUNT) }?.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
            sizeBytes = size,
        )
    } catch (e: Exception) {
        null
    } finally {
        extractor.release()
    }
}

private class InfoLine(val icon: ImageVector, val label: String, val value: String, val copy: Boolean = false)

private enum class ToneTarget(val label: String, val type: Int, val column: String, val icon: ImageVector) {
    Ringtone("Ringtone", RingtoneManager.TYPE_RINGTONE, MediaStore.Audio.Media.IS_RINGTONE, Icons.Rounded.MusicNote),
    Notification("Notification sound", RingtoneManager.TYPE_NOTIFICATION, MediaStore.Audio.Media.IS_NOTIFICATION, Icons.Rounded.NotificationsActive),
    Alarm("Alarm sound", RingtoneManager.TYPE_ALARM, MediaStore.Audio.Media.IS_ALARM, Icons.Rounded.Alarm),
}

/** Makes [song] the default ringtone, notification or alarm sound. Returns an error message, or null on success. */
private fun applyTone(context: Context, song: Song, target: ToneTarget): String? = try {
    // Flag the file as a tone first; some phones only list flagged files. Not fatal when it is refused.
    runCatching {
        context.contentResolver.update(song.uri, ContentValues().apply { put(target.column, 1) }, null, null)
    }
    RingtoneManager.setActualDefaultRingtoneUri(context, target.type, song.uri)
    null
} catch (e: Exception) {
    e.localizedMessage ?: e.javaClass.simpleName
}

/** Grows a little while pressed and returns 0..1, held for a moment after release so a tap is visible. */
@Composable
internal fun rememberPress(source: MutableInteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (pressed) held = true else {
            kotlinx.coroutines.delay(180)
            held = false
        }
    }
    val fraction by animateFloatAsState(if (held) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 300f), label = "press")
    return fraction
}

/**
 * Everything about one song, after PixelPlayer's sheet: an Options tab with the actions and an Info tab with the
 * tags, the audio stream and where the file is. Tapping the path copies it.
 */
@Composable
fun SongInfoSheet(
    song: Song,
    onDismiss: () -> Unit,
    onEditTags: ((Song) -> Unit)? = null,
    onPlay: (Song) -> Unit = {},
    onPlayNext: (Song) -> Unit = {},
    onEnqueue: (Song) -> Unit = {},
    onAddToPlaylist: (Song) -> Unit = {},
    /** Called after the file was deleted from the device. */
    onDeleted: (Song) -> Unit = {},
    /** YouTube Music songs only. */
    onGoToArtist: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    /** Set when the sheet was opened from a playlist. */
    onRemoveFromPlaylist: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val app = context.yuki
    val scope = rememberCoroutineScope()
    val local = song.videoId == null
    val file by produceState<FileInfo?>(null, song.id) { if (local) value = loadFileInfo(context, song) }
    val tags by produceState<TagEditor.Tags?>(null, song.id) { if (local) value = TagEditor(context.applicationContext).read(song) }
    val scheme = MaterialTheme.colorScheme

    val lines = remember(song, file, tags) {
        val t = tags
        val f = file
        buildList {
            add(InfoLine(Icons.Rounded.Album, tr("Album"), song.album))
            t?.albumArtist?.takeIf { it.isNotBlank() }?.let { add(InfoLine(Icons.Rounded.Person, tr("Album artist"), it)) }
            val genre = t?.genre?.takeIf { it.isNotBlank() } ?: song.genre
            if (genre.isNotBlank()) add(InfoLine(Icons.Rounded.Category, tr("Genre"), genre))
            val year = t?.year?.takeIf { it.isNotBlank() } ?: song.year.takeIf { it > 0 }?.toString()
            if (year != null) add(InfoLine(Icons.Rounded.CalendarMonth, tr("Year"), year))
            val trackNo = t?.track?.takeIf { it.isNotBlank() } ?: song.trackNo.takeIf { it > 0 }?.toString()
            val disc = t?.disc?.takeIf { it.isNotBlank() }
            if (trackNo != null || disc != null) {
                add(InfoLine(Icons.Rounded.MusicNote, tr("Track"), listOfNotNull(trackNo, disc?.let { "${tr("Disc")} $it" }).joinToString(" · ")))
            }
            if (song.durationMs > 0) add(InfoLine(Icons.Rounded.Schedule, tr("Duration"), formatTime(song.durationMs)))
            if (!local) add(InfoLine(Icons.Rounded.Info, tr("Source"), "YouTube Music"))
            f?.codec?.let { add(InfoLine(Icons.Rounded.GraphicEq, tr("Format"), it)) }
            f?.sampleRate?.let {
                val channels = f.channels?.let { c -> if (c == 1) tr("Mono") else if (c == 2) tr("Stereo") else "$c ch" }
                add(InfoLine(Icons.Rounded.GraphicEq, tr("Sample rate"), listOfNotNull("%.1f kHz".format(Locale.ROOT, it / 1000f), channels).joinToString(" · ")))
            }
            f?.kbps?.let { add(InfoLine(Icons.Rounded.Speed, tr("Bitrate"), "$it kbps")) }
            f?.sizeBytes?.takeIf { it > 0 }?.let { add(InfoLine(Icons.Rounded.Storage, tr("File size"), Formatter.formatFileSize(context, it))) }
            if (song.addedAt > 0) {
                add(InfoLine(Icons.Rounded.CalendarMonth, tr("Added"), DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(song.addedAt * 1000))))
            }
            song.path?.let { add(InfoLine(Icons.Rounded.Folder, tr("Location"), it, copy = true)) }
        }
    }

    // Favorite: the local list, or the like on the account for a YouTube Music song while signed in.
    val playlists by app.playlists.playlists.collectAsStateWithLifecycle()
    val localFav = playlists.any { it.id == PlaylistStore.FAVORITES_ID && song.id in it.songIds }
    val vid = song.videoId
    val loggedIn by app.yt.auth.loggedIn.collectAsStateWithLifecycle()
    val liked by app.yt.liked.collectAsStateWithLifecycle()
    val synced = vid != null && loggedIn
    LaunchedEffect(synced) { if (synced) runCatching { app.yt.ensureLiked() } }
    val favorite = if (vid != null && synced) vid in liked else localFav
    fun toggleFavorite() {
        val target = !favorite
        val flipLocal = localFav != target
        if (flipLocal) app.playlists.toggleFavorite(song.id, tr("Favorites"))
        if (vid != null && synced) scope.launch {
            runCatching { app.yt.setLiked(vid, target) }.onFailure {
                if (flipLocal) app.playlists.toggleFavorite(song.id, tr("Favorites"))
                Toast.makeText(context, tr("Couldn't update the like on YouTube Music"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Delete from the device. Android 11+ asks for the confirmation itself.
    var confirmDelete by remember { mutableStateOf(false) }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onDeleted(song)
    }
    fun deleteSong() {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val request = MediaStore.createDeleteRequest(context.contentResolver, listOf(song.uri))
                deleteLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            } else {
                val done = context.contentResolver.delete(song.uri, null, null) > 0 || song.path?.let { File(it).delete() } == true
                if (done) onDeleted(song) else Toast.makeText(context, tr("Couldn't delete this song"), Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(context, tr("Couldn't delete this song"), Toast.LENGTH_SHORT).show()
        }
    }

    // Set as ringtone / notification / alarm. Needs the "modify system settings" access once.
    var showTonePicker by remember { mutableStateOf(false) }
    var pendingTone by remember { mutableStateOf<ToneTarget?>(null) }
    fun setTone(target: ToneTarget) {
        scope.launch {
            val error = withContext(Dispatchers.IO) { applyTone(context, song, target) }
            val message = if (error == null) "${song.title}: ${tr(target.label)}" else "${tr("Couldn't set the sound")}: $error"
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    val writeSettingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val target = pendingTone
        pendingTone = null
        if (target != null) {
            if (Settings.System.canWrite(context)) setTone(target)
            else Toast.makeText(context, tr("Allow changing system settings to set a sound"), Toast.LENGTH_LONG).show()
        }
    }
    fun chooseTone(target: ToneTarget) {
        if (Settings.System.canWrite(context)) {
            setTone(target)
        } else {
            pendingTone = target
            Toast.makeText(context, tr("Allow changing system settings to set a sound"), Toast.LENGTH_LONG).show()
            runCatching {
                writeSettingsLauncher.launch(
                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")),
                )
            }.onFailure { pendingTone = null }
        }
    }

    val pager = rememberPagerState(pageCount = { 2 })
    val screenHeight = LocalConfiguration.current.screenHeightDp
    val maxPagerHeight = (screenHeight * 0.85f - 200f).coerceAtLeast(280f).dp
    // The tab bar floats over the bottom of the page. Its measured height has 8dp of padding above the pill and the page
    // already puts 10dp between its last button and this spacer, so 2dp less than the height leaves a 16dp gap.
    val density = LocalDensity.current
    var tabBarHeightPx by remember { mutableIntStateOf(0) }
    val tabBarSpace = if (tabBarHeightPx == 0) 96.dp else with(density) { tabBarHeightPx.toDp() } - 2.dp

    // A window of its own, like the other overlays, so it never depends on where it is called from.
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // The platform dim of a dialog window jumps to dark at once; the sheet draws its own fading scrim.
        val dialogView = LocalView.current
        SideEffect {
            (dialogView.parent as? DialogWindowProvider)?.window?.apply {
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setDimAmount(0f)
            }
        }
        MaterialExpressiveTheme(
            colorScheme = MaterialTheme.colorScheme,
            motionScheme = MaterialTheme.motionScheme,
            shapes = MaterialTheme.shapes,
            typography = roundedTypography(MaterialTheme.typography),
        ) {
        PredictiveBottomSheet(onDismiss = onDismiss, scrimAlpha = 0.75f) {
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(80.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SongArt(song, Modifier.size(80.dp), RoundedCornerShape(26.dp), px = 256)
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            FitText(
                                song.title,
                                modifier = Modifier.fillMaxSize().padding(end = 4.dp),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansRounded, fontWeight = FontWeight.Light),
                            )
                        }
                        if (onEditTags != null && local && song.path != null) {
                            FilledTonalIconButton(
                                shapes = IconButtonDefaults.shapes(),
                                onClick = { onEditTags(song) },
                                modifier = Modifier.fillMaxHeight().padding(vertical = 6.dp),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = scheme.surfaceBright,
                                    contentColor = scheme.onSurface,
                                ),
                            ) {
                                Icon(Icons.Rounded.Edit, tr("Edit tags"), Modifier.padding(horizontal = 8.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))

                    var transitioning by remember { mutableStateOf(false) }
                    LaunchedEffect(pager.currentPage, pager.isScrollInProgress) {
                        if (pager.isScrollInProgress) transitioning = true else {
                            kotlinx.coroutines.delay(300)
                            transitioning = false
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxPagerHeight)
                            .animateContentSize(
                                animationSpec = if (transitioning) tween(280, easing = FastOutSlowInEasing) else snap(),
                                alignment = Alignment.TopCenter,
                            ),
                    ) {
                        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        val offset = page - (pager.currentPage + pager.currentPageOffsetFraction)
                                        val progress = kotlin.math.abs(offset).coerceIn(0f, 1f)
                                        scaleX = 1f + 0.15f * progress * (1f - progress)
                                        translationX = offset * size.width * 0.15f
                                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                                    }
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(if (page == 0) 10.dp else 6.dp),
                            ) {
                                if (page == 0) {
                                    TopActions(
                                        favorite = favorite,
                                        onPlay = { onDismiss(); onPlay(song) },
                                        onFavorite = ::toggleFavorite,
                                        onShare = { shareSong(context, song) },
                                    )
                                    QueueActions(
                                        onQueue = { onDismiss(); onEnqueue(song) },
                                        onNext = { onDismiss(); onPlayNext(song) },
                                    )
                                    LibraryActionsRow(
                                        showDelete = local,
                                        onPlaylist = { onDismiss(); onAddToPlaylist(song) },
                                        onDelete = { if (Build.VERSION.SDK_INT >= 30) deleteSong() else confirmDelete = true },
                                    )
                                    if (onGoToArtist != null || onDownload != null) {
                                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            if (onGoToArtist != null) PillButton(
                                                Modifier.weight(1f), scheme.secondaryContainer, scheme.onSecondaryContainer,
                                                Icons.Rounded.Person, tr("Go to artist"), remember { MutableInteractionSource() }, onGoToArtist,
                                            )
                                            if (onDownload != null) PillButton(
                                                Modifier.weight(1f), scheme.secondaryContainer, scheme.onSecondaryContainer,
                                                Icons.Rounded.Download, tr("Download"), remember { MutableInteractionSource() }, onDownload,
                                            )
                                        }
                                    }
                                    if (song.videoId != null) {
                                        PillButton(
                                            Modifier.fillMaxWidth(), scheme.secondaryContainer, scheme.onSecondaryContainer,
                                            Icons.Rounded.Movie, tr("Watch video"), remember { MutableInteractionSource() },
                                            { onDismiss(); VideoRequest.song = song },
                                        )
                                    }
                                    if (onRemoveFromPlaylist != null) {
                                        PillButton(
                                            Modifier.fillMaxWidth(), scheme.errorContainer, scheme.onErrorContainer,
                                            Icons.Rounded.RemoveCircleOutline, tr("Remove from playlist"), remember { MutableInteractionSource() }, onRemoveFromPlaylist,
                                        )
                                    }
                                    if (local) {
                                        FilledTonalButton(
                                            onClick = { showTonePicker = true },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 66.dp),
                                            shapes = ButtonDefaults.shapes(shape = CircleShape, pressedShape = RoundedCornerShape(18.dp)),
                                            colors = ButtonDefaults.filledTonalButtonColors(
                                                containerColor = scheme.secondaryContainer,
                                                contentColor = scheme.onSecondaryContainer,
                                            ),
                                        ) {
                                            Icon(Icons.Rounded.NotificationsActive, null, Modifier.size(24.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(tr("Set as sound"), fontFamily = GoogleSansRounded, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    Spacer(Modifier.height(tabBarSpace))
                                } else {
                                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        lines.forEach { line ->
                                            InfoItem(line, RoundedCornerShape(8.dp)) {
                                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                                clipboard.setPrimaryClip(ClipData.newPlainText("path", line.value))
                                                Toast.makeText(context, tr("Copied"), Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(tabBarSpace))
                                }
                            }
                        }
                    }
                }

                // Bottom tab bar
                PrimaryTabRow(
                    selectedTabIndex = pager.currentPage,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .onSizeChanged { tabBarHeightPx = it.height }
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(CircleShape)
                        .background(scheme.surfaceContainerHighest)
                        .padding(5.dp),
                    containerColor = Color.Transparent,
                    divider = {},
                    indicator = {},
                ) {
                    TabAnimation(
                        index = 0,
                        title = tr("Options"),
                        selectedIndex = pager.currentPage,
                        onClick = { scope.launch { pager.animateScrollToPage(0) } },
                        transformOrigin = TransformOrigin(0f, 0.5f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Menu, tr("Options"), Modifier.padding(horizontal = 4.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("OPTIONS"), fontFamily = GoogleSansRounded, fontWeight = FontWeight.Bold)
                        }
                    }
                    TabAnimation(
                        index = 1,
                        title = tr("Info"),
                        selectedIndex = pager.currentPage,
                        onClick = { scope.launch { pager.animateScrollToPage(1) } },
                        transformOrigin = TransformOrigin(1f, 0.5f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Info, tr("Info"), Modifier.padding(horizontal = 4.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("INFO"), fontFamily = GoogleSansRounded, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        }
    }

    if (showTonePicker) {
        PredictiveAlertDialog(
            onDismiss = { showTonePicker = false },
            title = tr("Set as sound"),
            confirmButton = {},
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { showTonePicker = false }) { Text(tr("Cancel")) } },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ToneTarget.entries.forEachIndexed { i, target ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(groupShape(i, ToneTarget.entries.size))
                            .background(scheme.surfaceContainerHigh)
                            .clickable { showTonePicker = false; chooseTone(target) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(target.icon, null, tint = scheme.primary)
                        Spacer(Modifier.width(16.dp))
                        Text(tr(target.label), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        PredictiveAlertDialog(
            onDismiss = { confirmDelete = false },
            title = tr("Delete song?"),
            confirmButton = {
                Button(shapes = ButtonDefaults.shapes(), onClick = { confirmDelete = false; deleteSong() }) { Text(tr("Delete")) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmDelete = false }) { Text(tr("Cancel")) } },
        ) {
            Text(tr("This removes the file from your device."))
        }
    }
}

@Composable
private fun InfoItem(line: InfoLine, shape: Shape, onCopy: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clip(shape).then(if (line.copy) Modifier.clickable(onClick = onCopy) else Modifier),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            headlineContent = { Text(line.label) },
            supportingContent = { Text(line.value) },
            leadingContent = { Icon(line.icon, line.label) },
        )
    }
}

/** Play (wide), favorite and share; the one being pressed grows at the expense of the others. */
@Composable
internal fun TopActions(
    favorite: Boolean,
    onPlay: () -> Unit,
    onFavorite: () -> Unit,
    onShare: () -> Unit,
    playLabel: String = tr("Play"),
) {
    val scheme = MaterialTheme.colorScheme
    val playSource = remember { MutableInteractionSource() }
    val favSource = remember { MutableInteractionSource() }
    val shareSource = remember { MutableInteractionSource() }
    val play = rememberPress(playSource)
    val fav = rememberPress(favSource)
    val share = rememberPress(shareSource)
    val playWeight = (0.5f + 0.08f * play - 0.05f * fav - 0.05f * share).coerceAtLeast(0.1f)
    val favWeight = (0.25f + 0.08f * fav - 0.04f * play - 0.03f * share).coerceAtLeast(0.05f)
    val shareWeight = (0.25f + 0.08f * share - 0.04f * play - 0.03f * fav).coerceAtLeast(0.05f)

    val favRadius by animateDpAsState(if (favorite) 26.dp else 60.dp, tween(300), label = "favorite corner")
    val favContainer by animateColorAsState(if (favorite) scheme.primary else scheme.surfaceVariant, tween(300), label = "favorite container")
    val favContent by animateColorAsState(if (favorite) scheme.onPrimary else scheme.onSurfaceVariant, tween(300), label = "favorite content")

    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FilledTonalButton(
            onClick = onPlay,
            modifier = Modifier.weight(playWeight).heightIn(min = 80.dp),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer),
            contentPadding = PaddingValues(horizontal = 10.dp),
            shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(26.dp), pressedShape = RoundedCornerShape(14.dp)),
            interactionSource = playSource,
        ) {
            Icon(Icons.Rounded.PlayArrow, playLabel)
            Spacer(Modifier.width(6.dp))
            Text(
                playLabel,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansRounded),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FilledIconButton(
            onClick = onFavorite,
            modifier = Modifier.weight(favWeight).fillMaxHeight(),
            shapes = IconButtonDefaults.shapes(shape = RoundedCornerShape(favRadius), pressedShape = RoundedCornerShape(16.dp)),
            interactionSource = favSource,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = favContainer, contentColor = favContent),
        ) {
            Icon(
                if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                tr("Favorite"),
                Modifier.size(32.dp),
            )
        }
        FilledTonalIconButton(
            onClick = onShare,
            modifier = Modifier.weight(shareWeight).fillMaxHeight(),
            shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = RoundedCornerShape(18.dp)),
            interactionSource = shareSource,
        ) {
            Icon(Icons.Rounded.Share, tr("Share"), Modifier.size(32.dp))
        }
    }
}

/** A pill button that takes part in a row where the pressed one grows. */
@Composable
internal fun PillButton(
    modifier: Modifier,
    container: Color,
    content: Color,
    icon: ImageVector,
    label: String,
    source: MutableInteractionSource,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 66.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = container, contentColor = content),
        contentPadding = PaddingValues(horizontal = 10.dp),
        shapes = ButtonDefaults.shapes(shape = CircleShape, pressedShape = RoundedCornerShape(18.dp)),
        interactionSource = source,
    ) {
        Icon(icon, label)
        Spacer(Modifier.width(6.dp))
        Text(label, fontFamily = GoogleSansRounded, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun QueueActions(onQueue: () -> Unit, onNext: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val queueSource = remember { MutableInteractionSource() }
    val nextSource = remember { MutableInteractionSource() }
    val queue = rememberPress(queueSource)
    val next = rememberPress(nextSource)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton(
            Modifier.weight((0.6f + 0.08f * queue - 0.08f * next).coerceAtLeast(0.1f)),
            scheme.tertiaryContainer, scheme.onTertiaryContainer,
            Icons.AutoMirrored.Rounded.QueueMusic, tr("Add to queue"), queueSource, onQueue,
        )
        PillButton(
            Modifier.weight((0.4f + 0.08f * next - 0.08f * queue).coerceAtLeast(0.1f)),
            scheme.tertiary, scheme.onTertiary,
            Icons.AutoMirrored.Rounded.QueueMusic, tr("Next"), nextSource, onNext,
        )
    }
}

@Composable
internal fun LibraryActionsRow(
    showDelete: Boolean,
    onPlaylist: () -> Unit,
    onDelete: () -> Unit,
    deleteLabel: String = tr("Delete"),
) {
    val scheme = MaterialTheme.colorScheme
    val playlistSource = remember { MutableInteractionSource() }
    val deleteSource = remember { MutableInteractionSource() }
    val playlist = rememberPress(playlistSource)
    val delete = rememberPress(deleteSource)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton(
            Modifier.weight((0.5f + 0.08f * playlist - 0.08f * delete).coerceAtLeast(0.1f)),
            scheme.secondaryContainer, scheme.onSecondaryContainer,
            Icons.AutoMirrored.Rounded.PlaylistAdd, tr("Playlist"), playlistSource, onPlaylist,
        )
        if (showDelete) {
            PillButton(
                Modifier.weight((0.5f + 0.08f * delete - 0.08f * playlist).coerceAtLeast(0.1f)),
                scheme.errorContainer, scheme.onErrorContainer,
                Icons.Rounded.DeleteForever, deleteLabel, deleteSource, onDelete,
            )
        }
    }
}

/** Text at the largest size that still fits the box, up to three lines. */
@Composable
private fun FitText(text: String, modifier: Modifier, style: TextStyle) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        val size = remember(text, style, maxW, maxH) {
            var lo = 14f
            var hi = 64f
            repeat(12) {
                val mid = (lo + hi) / 2f
                val layout = measurer.measure(
                    text = text,
                    style = style.copy(fontSize = mid.sp, lineHeight = (mid * 1.1f).sp),
                    overflow = TextOverflow.Clip,
                    maxLines = 3,
                    constraints = Constraints(maxWidth = maxW, maxHeight = maxH),
                )
                if (layout.hasVisualOverflow || layout.size.height > maxH) hi = mid else lo = mid
            }
            lo
        }
        Text(
            text,
            style = style.copy(fontSize = size.sp, lineHeight = (size * 1.1f).sp),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
