package com.dre698.yuki.player.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.dre698.yuki.player.data.M3u
import com.dre698.yuki.player.data.Playlist
import com.dre698.yuki.player.data.Song
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaylistFiles(val import: () -> Unit, val export: (Playlist) -> Unit)

/** System file pickers for reading and writing M3U playlists. */
@Composable
fun rememberPlaylistFiles(): PlaylistFiles {
    val context = LocalContext.current
    val app = context.yuki
    val scope = rememberCoroutineScope()
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }

    fun library(): List<Song> = app.repo.songs.value + app.yt.remote.all()
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val read = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                    displayName(context, uri).substringBeforeLast('.') to M3u.read(text, library())
                }.getOrNull()
            }
            if (read == null) return@launch toast(tr("Couldn't read playlist"))
            val (name, result) = read
            if (result.songIds.isEmpty()) return@launch toast(tr("No songs found in this file"))
            app.yt.remote.add(result.remote)
            app.playlists.create(name, result.songIds)
            val lost = if (result.missing > 0) ", ${result.missing} ${tr("not found")}" else ""
            toast("${result.songIds.size} ${tr("songs imported")}$lost")
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        val playlist = app.playlists.playlists.value.firstOrNull { it.id == exportId }
        if (uri == null || playlist == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val byId = library().associateBy { it.id }
                    val text = M3u.write(playlist.songIds.mapNotNull { byId[it] })
                    context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(text) }
                }.isSuccess
            }
            toast(tr(if (ok) "Playlist exported" else "Couldn't export playlist"))
        }
    }
    return PlaylistFiles(
        import = { importer.launch(arrayOf("*/*")) },
        export = {
            exportId = it.id
            exporter.launch(it.name.replace('/', '_') + ".m3u")
        },
    )
}

private fun displayName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "Playlist"
