package com.dre698.yuki.player.ui.components

import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Edit
import com.dre698.yuki.player.ui.theme.removeLyricsFont
import androidx.compose.material.icons.rounded.FontDownload
import com.dre698.yuki.player.ui.theme.CUSTOM_FONT
import com.dre698.yuki.player.ui.theme.importLyricsFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.SliderDefaults
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.BoolPref
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.lyrics.Lyrics
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.dre698.yuki.player.i18n.tr

/** Lyrics menu: timing, display options, and saving/exporting the lyrics, grouped into connected cards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsOptionsSheet(
    song: Song,
    lyrics: Lyrics?,
    immersiveTempDisabled: Boolean,
    onImmersiveTempDisabled: (Boolean) -> Unit,
    onChooseFile: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.yuki
    val settings = app.settings
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val offset by app.lyrics.offsetMs.collectAsStateWithLifecycle()
    val align by settings.lyricsAlign.flow.collectAsStateWithLifecycle()
    val immersiveEnabled by settings.immersiveLyrics.flow.collectAsStateWithLifecycle()
    val size by settings.lyricsSize.flow.collectAsStateWithLifecycle()
    val blurOn by settings.blurLyrics.flow.collectAsStateWithLifecycle()
    val blurStrength by settings.blurStrength.flow.collectAsStateWithLifecycle()
    val syncMs by settings.lyricsSyncMs.flow.collectAsStateWithLifecycle()

    fun exportNow() {
        app.lyrics.exportAuto(song) { path ->
            Toast.makeText(context, if (path != null) "${tr("Lyrics exported")}: $path" else tr("Export failed"), Toast.LENGTH_LONG).show()
        }
    }
    val legacyWritePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) exportNow() else Toast.makeText(context, tr("Allow storage access to export lyrics"), Toast.LENGTH_LONG).show()
    }

    val font by settings.lyricsFont.flow.collectAsStateWithLifecycle()
    val fontName by settings.lyricsFontName.flow.collectAsStateWithLifecycle()
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val imported = withContext(Dispatchers.IO) { importLyricsFont(context.applicationContext, uri) }
            if (imported == null) {
                Toast.makeText(context, tr("Not a valid font file"), Toast.LENGTH_SHORT).show()
            } else {
                settings.lyricsFontName.set(imported.second)
                settings.lyricsFont.set(imported.first)
            }
        }
    }

    var editing by remember { mutableStateOf<Pair<Song, Lyrics>?>(null) }
    editing?.let { (target, original) ->
        LyricsEditor(target, original, onDismiss)
        return
    }

    var syncing by remember { mutableStateOf<Pair<Song, Lyrics>?>(null) }
    syncing?.let { (target, original) ->
        LyricsWordSync(target, original, onDismiss)
        return
    }

    var makingCard by remember { mutableStateOf(false) }
    if (makingCard && lyrics != null) {
        LyricCardSheet(song, lyrics, onDismiss)
        return
    }

    PredictiveBottomSheet(onDismiss = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
        ) {
            Column(Modifier.padding(horizontal = 8.dp)) {
                Text(tr("Lyrics"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    lyrics?.provider?.takeIf { it.isNotEmpty() } ?: tr("No lyrics loaded"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }

            if (lyrics?.synced == true) {
                SectionLabel(tr("Timing"))
                Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth().height(52.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(-500 to "−0.5", -100 to "−0.1").forEach { (d, label) ->
                                NudgeButton(label, Modifier.weight(1f)) { app.lyrics.setOffset(song, offset + d) }
                            }
                            NudgeButton(
                                if (offset == 0) "0s" else "%+.1fs".format(java.util.Locale.ROOT, offset / 1000f),
                                Modifier.weight(1.3f),
                                highlighted = offset != 0,
                            ) { app.lyrics.setOffset(song, 0) }
                            listOf(100 to "+0.1", 500 to "+0.5").forEach { (d, label) ->
                                NudgeButton(label, Modifier.weight(1f)) { app.lyrics.setOffset(song, offset + d) }
                            }
                        }
                        Text(
                            tr("Positive shows lines earlier, negative later. Saved per song."),
                            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 2.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SectionLabel(tr("Display"))
            AnimatedGroup(
                buildList<Pair<Boolean, @Composable (Shape) -> Unit>> {
                    if (lyrics?.hasTranslation == true) add(entry { shape ->
                        val translator by app.lyrics.translator.collectAsStateWithLifecycle()
                        ToggleRow(shape, Icons.Rounded.Translate, tr("Translation"), translator ?: tr("From the lyrics source"), settings.showTranslation)
                    })
                    if (lyrics?.hasRomanization == true) add(entry { shape ->
                        ToggleRow(shape, Icons.Rounded.SortByAlpha, tr("Romanization"), null, settings.showRomanization)
                    })
                    add(entry { shape -> ToggleRow(shape, Icons.Rounded.BlurOn, tr("Blur inactive lines"), null, settings.blurLyrics) })
                    // Always in the list so it can slide in and out like the immersive delay setting.
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) add(entry(blurOn) { shape ->
                        SliderRow(shape, tr("Blur strength"), "$blurStrength%", blurStrength.toFloat(), 25f..200f, 6) {
                            settings.blurStrength.set((it / 25f).roundToInt() * 25)
                        }
                    })
                    if (lyrics?.synced == true) add(entry { shape ->
                        SliderRow(shape, tr("Lyrics timing"), "%+.2fs".format(java.util.Locale.ROOT, syncMs / 1000f), syncMs.toFloat(), 0f..800f, 15) {
                            settings.lyricsSyncMs.set((it / 50f).roundToInt() * 50)
                        }
                    })
                    add(entry { shape -> ToggleRow(shape, Icons.Rounded.Visibility, tr("Keep screen on"), tr("While lyrics are open"), settings.keepScreenOnLyrics) })
                    if (immersiveEnabled && lyrics?.synced == true) add(entry { shape ->
                        GroupRow(shape, { onImmersiveTempDisabled(!immersiveTempDisabled) }) {
                            IconBadge(Icons.Rounded.Fullscreen)
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(tr("Immersive mode"), fontWeight = FontWeight.SemiBold)
                                Text(
                                    tr("Hide the controls after a while. Off for this session only."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            ExpressiveSwitch(!immersiveTempDisabled) { onImmersiveTempDisabled(!it) }
                        }
                    })
                },
            )

            SectionLabel(tr("Text"))
            AnimatedGroup(
                listOf(
                    entry { shape ->
                        GroupRow(shape, null) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(tr("Alignment"), fontWeight = FontWeight.SemiBold)
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    val options = listOf(
                                        Triple("start", Icons.AutoMirrored.Rounded.FormatAlignLeft, tr("Left")),
                                        Triple("center", Icons.Rounded.FormatAlignCenter, tr("Center")),
                                        Triple("end", Icons.AutoMirrored.Rounded.FormatAlignRight, tr("Right")),
                                    )
                                    options.forEachIndexed { i, (key, icon, label) ->
                                        val on = align == key
                                        MorphIconButton(
                                            onClick = { settings.lyricsAlign.set(key) },
                                            container = if (on) scheme.primary else scheme.surfaceContainerHighest,
                                            content = if (on) scheme.onPrimary else scheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f),
                                            height = 48.dp,
                                            restCorner = if (on) 24.dp else 12.dp,
                                            // The outer ends of the group stay fully round.
                                            restCornerStart = if (on || i == 0) 24.dp else 12.dp,
                                            restCornerEnd = if (on || i == options.lastIndex) 24.dp else 12.dp,
                                        ) { Icon(icon, label) }
                                    }
                                }
                            }
                        }
                    },
                    entry { shape ->
                        // 70% to 150% in steps of 10.
                        SliderRow(shape, tr("Lyrics size"), "$size%", size.toFloat(), 70f..150f, 7) {
                            settings.lyricsSize.set((it / 10f).roundToInt() * 10)
                        }
                    },
                    entry { shape ->
                        GroupRow(shape, null) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(tr("Font"), fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(10.dp))
                                ChoiceGroup(
                                    listOf("rounded" to tr("Rounded"), "sans" to "Sans", "serif" to "Serif", "mono" to "Mono"),
                                    font,
                                    perRow = 2,
                                ) { settings.lyricsFont.set(it) }
                            }
                        }
                    },
                    entry { shape ->
                        ActionItem(
                            shape,
                            Icons.Rounded.FontDownload,
                            tr("Import font"),
                            if (font.startsWith(CUSTOM_FONT)) "${tr("In use")}: $fontName" else tr("Use a .ttf or .otf file"),
                        ) { fontPicker.launch(arrayOf("*/*")) }
                    },
                    entry(fontName.isNotEmpty()) { shape ->
                        // Keeps the name while the row animates out.
                        val shownName = remember { arrayOf("") }
                        if (fontName.isNotEmpty()) shownName[0] = fontName
                        ActionItem(shape, Icons.Rounded.Delete, tr("Remove imported font"), shownName[0], danger = true) {
                            if (font.startsWith(CUSTOM_FONT)) settings.lyricsFont.set("rounded")
                            settings.lyricsFontName.set("")
                            removeLyricsFont(context)
                        }
                    },
                ),
            )

            Spacer(Modifier.height(12.dp))
            Group(
                listOf<@Composable (Shape) -> Unit>(
                    { shape ->
                        ActionItem(shape, Icons.Rounded.Translate, tr("Translate lyrics"), tr("Translate to the app language")) {
                            onDismiss()
                            app.lyrics.translate(song) { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                        }
                    },
                ),
            )

            if (lyrics != null && !lyrics.instrumental) {
                Spacer(Modifier.height(12.dp))
                Group(
                    listOf<@Composable (Shape) -> Unit>(
                        { shape -> ActionItem(shape, Icons.Rounded.Image, tr("Share lyric card"), tr("Turn a few lines into a picture")) { makingCard = true } },
                    ),
                )
            }

            SectionLabel(tr("Lyrics file"))
            Group(
                listOf<@Composable (Shape) -> Unit>(
                    { shape ->
                        ActionItem(shape, Icons.Rounded.Save, tr("Save lyrics"), tr("Keep them for good; clearing the cache won't remove them")) {
                            app.lyrics.keep(song) { ok ->
                                Toast.makeText(context, if (ok) tr("Lyrics saved") else tr("Nothing to save"), Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    { shape ->
                        ActionItem(shape, Icons.Rounded.IosShare, tr("Export as file"), tr("Next to the song, or in Music/Yuki Player/Saved Lyrics for streams")) {
                            scope.launch {
                                val ext = app.lyrics.rawExtension(song)
                                if (ext == null) {
                                    Toast.makeText(context, tr("Nothing to export"), Toast.LENGTH_SHORT).show()
                                } else {
                                    when {
                                        Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager() -> {
                                            Toast.makeText(context, tr("Allow all files access to export lyrics"), Toast.LENGTH_LONG).show()
                                            context.startActivity(
                                                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                        }
                                        Build.VERSION.SDK_INT <= 29 &&
                                            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ->
                                            legacyWritePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                        else -> exportNow()
                                    }
                                }
                            }
                        }
                    },
                    { shape ->
                        ActionItem(shape, Icons.Rounded.Edit, tr("Edit lyrics"), tr("Fix the text or the line timing")) {
                            if (lyrics != null && !lyrics.instrumental) editing = song to lyrics
                            else Toast.makeText(context, tr("No lyrics loaded"), Toast.LENGTH_SHORT).show()
                        }
                    },
                    { shape ->
                        ActionItem(shape, Icons.Rounded.TouchApp, tr("Sync per word"), tr("Tap along to time each word")) {
                            if (lyrics != null && lyrics.synced) syncing = song to lyrics
                            else Toast.makeText(context, tr("Needs synced lyrics"), Toast.LENGTH_SHORT).show()
                        }
                    },
                    { shape -> ActionItem(shape, Icons.Rounded.FileOpen, tr("Choose file"), tr(".ttml, .lrc or .txt")) { onDismiss(); onChooseFile() } },
                    { shape -> ActionItem(shape, Icons.Rounded.Refresh, tr("Search again"), tr("Look the lyrics up online once more")) { onDismiss(); app.lyrics.refetch(song) } },
                    { shape -> ActionItem(shape, Icons.Rounded.Delete, tr("Remove saved lyrics"), null, danger = true) { onDismiss(); app.lyrics.clear(song) } },
                ),
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
    )
}

/** Connected card group: big outer corners, small corners between neighbours, thin gaps. */
@Composable
private fun Group(items: List<@Composable (Shape) -> Unit>) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        items.forEachIndexed { i, item ->
            val big = 24.dp
            val small = 6.dp
            val top = if (i == 0) big else small
            val bottom = if (i == items.lastIndex) big else small
            item(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
        }
    }
}

private fun entry(visible: Boolean = true, content: @Composable (Shape) -> Unit): Pair<Boolean, @Composable (Shape) -> Unit> = visible to content

/** Like [Group], but each entry can be hidden with an expand/fade animation. */
@Composable
private fun AnimatedGroup(entries: List<Pair<Boolean, @Composable (Shape) -> Unit>>) {
    Column {
        entries.forEachIndexed { i, (visible, item) ->
            val big = 24.dp
            val small = 6.dp
            val top = if (i == 0) big else small
            val bottom = if (i >= entries.indexOfLast { it.first }) big else small
            AnimatedVisibility(visible) {
                // The gap lives inside the entry so a hidden one leaves no extra space.
                Box(Modifier.padding(top = if (i == 0) 0.dp else 3.dp)) {
                    item(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                }
            }
        }
    }
}

@Composable
private fun GroupRow(shape: Shape, onClick: (() -> Unit)?, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val inner: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
    if (onClick != null) {
        Surface(onClick = onClick, shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) { inner() }
    } else {
        Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) { inner() }
    }
}

@Composable
private fun IconBadge(icon: ImageVector, danger: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (danger) scheme.errorContainer else scheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (danger) scheme.onErrorContainer else scheme.onSecondaryContainer)
    }
}

/** A titled row with a value badge and an expressive slider. */
@Composable
private fun SliderRow(
    shape: Shape,
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    GroupRow(shape, null) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Surface(shape = CircleShape, color = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer) {
                    Text(
                        valueLabel,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            val source = remember { MutableInteractionSource() }
            Slider(
                value = value,
                onValueChange = onChange,
                valueRange = range,
                steps = steps,
                interactionSource = source,
                thumb = { SliderDefaults.Thumb(interactionSource = source, thumbSize = DpSize(4.dp, 44.dp)) },
            )
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NudgeButton(text: String, modifier: Modifier, highlighted: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        shapes = ButtonDefaults.shapes(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (highlighted) scheme.primary else scheme.secondaryContainer,
            contentColor = if (highlighted) scheme.onPrimary else scheme.onSecondaryContainer,
        ),
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
private fun ToggleRow(shape: Shape, icon: ImageVector, title: String, subtitle: String?, pref: BoolPref) {
    val checked by pref.flow.collectAsStateWithLifecycle()
    GroupRow(shape, { pref.set(!checked) }) {
        IconBadge(icon)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        ExpressiveSwitch(checked) { pref.set(it) }
    }
}

@Composable
private fun ActionItem(shape: Shape, icon: ImageVector, title: String, subtitle: String?, danger: Boolean = false, onClick: () -> Unit) {
    GroupRow(shape, onClick) {
        IconBadge(icon, danger)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
