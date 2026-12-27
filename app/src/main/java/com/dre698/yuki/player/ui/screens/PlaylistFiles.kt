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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dre698.yuki.player.data.SpotifyCsv
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class PlaylistFiles(val import: () -> Unit, val export: (Playlist) -> Unit)

private class ImportReport(val imported: Int, val missing: List<String>)

/** System file pickers for reading M3U and Spotify CSV playlists and writing M3U ones. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberPlaylistFiles(): PlaylistFiles {
    val context = LocalContext.current
    val app = context.yuki
    val scope = rememberCoroutineScope()
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    // Songs looked up and songs in total while a Spotify import runs.
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var report by remember { mutableStateOf<ImportReport?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun library(): List<Song> = app.repo.songs.value + app.yt.remote.all()
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    suspend fun importSpotify(name: String, tracks: List<SpotifyCsv.Track>) {
        var done = 0
        var failed = 0
        progress = 0 to tracks.size
        try {
            app.ensureLibrary()
            val byTitle = library().groupBy { SpotifyCsv.titleKey(it.title) }
            val found = arrayOfNulls<Song>(tracks.size)
            val gate = Semaphore(4)
            coroutineScope {
                tracks.forEachIndexed { i, track ->
                    launch {
                        found[i] = SpotifyCsv.exact(track, byTitle[SpotifyCsv.titleKey(track.title)].orEmpty())
                            ?: gate.withPermit {
                                try {
                                    val results = app.yt.findTracks(track.query)
                                    SpotifyCsv.exact(track, results) ?: SpotifyCsv.close(track, results)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    failed++
                                    null
                                }
                            }
                        done++
                        progress = done to tracks.size
                    }
                }
            }
            val songs = found.filterNotNull()
            if (songs.isEmpty()) {
                toast(tr(if (failed > 0) "Couldn't reach YouTube Music" else "No songs found in this file"))
                return
            }
            app.yt.adopt(songs.filter { it.videoId != null })
            val ids = songs.map { it.id }.distinct()
            app.playlists.create(name, ids)
            report = ImportReport(ids.size, tracks.filterIndexed { i, _ -> found[i] == null }.map { it.label })
        } finally {
            progress = null
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        job = scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                    displayName(context, uri).substringBeforeLast('.') to text
                }.getOrNull()
            } ?: return@launch toast(tr("Couldn't read playlist"))
            val tracks = withContext(Dispatchers.Default) { SpotifyCsv.parse(file.second) }
            if (tracks != null) return@launch importSpotify(file.first.replace('_', ' '), tracks)
            val read = withContext(Dispatchers.IO) {
                runCatching { file.first to M3u.read(file.second, library()) }.getOrNull()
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
    progress?.let { (done, total) ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(tr("Importing from Spotify")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearWavyProgressIndicator(progress = { if (total == 0) 0f else done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                    Text("$done/$total")
                }
            },
            confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { job?.cancel() }) { Text(tr("Cancel")) } },
        )
    }
    report?.let { r ->
        AlertDialog(
            onDismissRequest = { report = null },
            title = { Text("${r.imported} ${tr("songs imported")}") },
            text = if (r.missing.isEmpty()) null else {
                {
                    Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        Text("${r.missing.size} ${tr("not found")}", fontWeight = FontWeight.Bold)
                        r.missing.forEach { Text(it, Modifier.padding(top = 8.dp)) }
                    }
                }
            },
            confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { report = null }) { Text("OK") } },
        )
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
