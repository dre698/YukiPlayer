package com.dre698.yuki.player.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.data.ArtCache
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.lyrics.Lyrics
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val WIDTH = 1080
private const val PAD = 80
private const val COVER = 176

/** Picks a few lyric lines and shares them as a picture with the cover, in the album's colors. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricCardSheet(song: Song, lyrics: Lyrics, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = context.yuki
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val lines = remember(lyrics) { lyrics.lines.filter { !it.isInterlude }.map { it.text } }
    // Starts on the line being sung.
    val current = remember(lyrics) {
        val position = app.controller.livePosition() + app.lyrics.offsetMs.value + app.settings.lyricsSyncMs.flow.value
        val index = lyrics.indexAt(position)
        if (index < 0) 0 else (lyrics.lines.take(index + 1).count { !it.isInterlude } - 1).coerceAtLeast(0)
    }
    var picked by remember(lyrics) { mutableStateOf(setOf(current)) }
    var busy by remember { mutableStateOf(false) }
    val maxLines by app.settings.lyricCardLines.flow.collectAsStateWithLifecycle()

    PredictiveBottomSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Text(tr("Lyric card"), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "${tr("Lines picked")} · ${picked.size}/$maxLines",
                Modifier.padding(horizontal = 8.dp).padding(bottom = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 420.dp),
                state = rememberLazyListState((current - 2).coerceAtLeast(0)),
            ) {
                itemsIndexed(lines) { i, text ->
                    if (text.isBlank()) return@itemsIndexed
                    val on = i in picked
                    Surface(
                        onClick = { picked = if (on) picked - i else if (picked.size < maxLines) picked + i else picked },
                        shape = RoundedCornerShape(if (on) 24.dp else 12.dp),
                        color = if (on) scheme.primary else scheme.surfaceContainerHigh,
                        contentColor = if (on) scheme.onPrimary else scheme.onSurface,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    ) {
                        Text(text, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Button(
                shapes = ButtonDefaults.shapes(),
                enabled = !busy && picked.any { lines.getOrNull(it)?.isNotBlank() == true },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 56.dp),
                onClick = {
                    busy = true
                    val chosen = picked.sorted().mapNotNull { lines.getOrNull(it)?.takeIf { text -> text.isNotBlank() } }
                    val background = scheme.primaryContainer.toArgb()
                    val foreground = scheme.onPrimaryContainer.toArgb()
                    scope.launch {
                        runCatching {
                            val cover = ArtCache.load(context, song, 512)
                            val file = withContext(Dispatchers.IO) { save(context, render(song, chosen, cover, background, foreground)) }
                            share(context, file)
                        }.onFailure { Toast.makeText(context, tr("Couldn't make the card"), Toast.LENGTH_SHORT).show() }
                        busy = false
                    }
                },
            ) { Text(tr("Share"), fontWeight = FontWeight.Bold) }
        }
    }
}

private fun textLayout(text: CharSequence, width: Int, size: Float, color: Int, bold: Boolean, maxLines: Int = Int.MAX_VALUE): StaticLayout {
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
    return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setMaxLines(maxLines)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()
}

private fun Canvas.draw(layout: StaticLayout, x: Int, y: Int) {
    save()
    translate(x.toFloat(), y.toFloat())
    layout.draw(this)
    restore()
}

private fun render(song: Song, lines: List<String>, cover: Bitmap?, background: Int, foreground: Int): Bitmap {
    val body = lines.map { textLayout(it, WIDTH - PAD * 2, 60f, foreground, bold = true) }
    val textX = if (cover != null) PAD + COVER + 40 else PAD
    val title = textLayout(song.title, WIDTH - PAD - textX, 48f, foreground, bold = true, maxLines = 1)
    val artist = textLayout(song.artists.joinToString(", "), WIDTH - PAD - textX, 38f, foreground, bold = false, maxLines = 1)
    val footer = textLayout("Yuki Player", WIDTH - PAD * 2, 32f, foreground, bold = true)
    val height = PAD + COVER + 72 + body.sumOf { it.height + 28 } + 44 + footer.height + PAD

    val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(background)
    if (cover != null) {
        // Center-cropped into a rounded square.
        val scale = COVER.toFloat() / minOf(cover.width, cover.height)
        val shader = BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(scale, scale)
                postTranslate(PAD - (cover.width * scale - COVER) / 2f, PAD - (cover.height * scale - COVER) / 2f)
            })
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
        canvas.drawRoundRect(RectF(PAD.toFloat(), PAD.toFloat(), (PAD + COVER).toFloat(), (PAD + COVER).toFloat()), 40f, 40f, paint)
    }
    val head = PAD + (COVER - title.height - artist.height) / 2
    canvas.draw(title, textX, head)
    canvas.draw(artist, textX, head + title.height)
    var y = PAD + COVER + 72
    body.forEach {
        canvas.draw(it, PAD, y)
        y += it.height + 28
    }
    canvas.draw(footer, PAD, y + 44)
    return bitmap
}

private fun save(context: Context, bitmap: Bitmap): File {
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    // A new name each time: share sheets cache the preview by address and would show the last card.
    dir.listFiles()?.forEach { it.delete() }
    return File(dir, "yuki-lyrics-${System.currentTimeMillis()}.png").also { file ->
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}

private fun share(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updatefiles", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        // The chooser needs the clip to get read access for its preview.
        clipData = android.content.ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
