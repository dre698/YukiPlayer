package com.dre698.yuki.player.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dre698.yuki.player.yuki
import java.io.File

/** Prefix of the `lyrics_font` value for an imported file; the rest is its name in [fontDir]. */
const val CUSTOM_FONT = "custom:"

private fun fontDir(context: Context) = File(context.filesDir, "lyric_fonts")

private fun lyricsFamily(context: Context, key: String): FontFamily = when {
    key == "sans" -> FontFamily.SansSerif
    key == "serif" -> FontFamily.Serif
    key == "mono" -> FontFamily.Monospace
    key.startsWith(CUSTOM_FONT) -> File(fontDir(context), key.removePrefix(CUSTOM_FONT))
        // A restored backup has the setting but not the file.
        .takeIf { it.isFile }?.let { FontFamily(Font(it)) } ?: GoogleSansRounded
    else -> GoogleSansRounded
}

/** Sets the chosen lyrics font on every text inside [content]. */
@Composable
fun LyricsFontStyle(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val key by context.yuki.settings.lyricsFont.flow.collectAsStateWithLifecycle()
    val family = remember(key) { lyricsFamily(context, key) }
    ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = family), content)
}

/** Copies a picked font into app storage, replacing the previous one. Returns the setting value and its display name, or null if it is not a font. */
fun importLyricsFont(context: Context, uri: Uri): Pair<String, String>? = runCatching {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "font"
    val dir = fontDir(context).apply { mkdirs() }
    // A new file name each time, so the screens notice the change.
    val file = File(dir, "font_${System.currentTimeMillis()}")
    context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
    if (Typeface.Builder(file).build() == null) {
        file.delete()
        return@runCatching null
    }
    dir.listFiles()?.filter { it != file }?.forEach { it.delete() }
    CUSTOM_FONT + file.name to name.substringBeforeLast('.')
}.getOrNull()

/** Deletes the imported font file. */
fun removeLyricsFont(context: Context) {
    fontDir(context).deleteRecursively()
}
