package com.dre698.yuki.player.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.dre698.yuki.player.BuildConfig
import com.dre698.yuki.player.YukiApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CommitItem(val sha: String, val message: String)

data class UpdateInfo(
    val tag: String,
    val versionCode: Int,
    val fileName: String,
    val url: String,
    val size: Long,
    /** Newest first, merge commits left out. */
    val commits: List<CommitItem>,
    val totalCommits: Int,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class Ready(val info: UpdateInfo, val file: File, val needsPermission: Boolean = false) : UpdateState
    data class Failed(val info: UpdateInfo? = null) : UpdateState
}

/**
 * Looks for a newer GitHub release, lists the commits made since the installed build, downloads the
 * APK and hands it to the system installer.
 *
 * Tags get pushed again for the same version, so "newer" is decided by the version code (commit
 * count) in the APK name, never by the tag name. The commit list compares the commit the installed
 * build was made from (BuildConfig.GIT_SHA) with the commit the latest release was built from.
 */
class Updater(private val app: YukiApp) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    private val _dialogOpen = MutableStateFlow(false)
    val dialogOpen: StateFlow<Boolean> = _dialogOpen

    private var job: Job? = null
    private var autoChecked = false

    private val dir get() = File(app.cacheDir, "updates")

    fun autoCheck() {
        if (autoChecked || !app.settings.autoUpdateCheck.flow.value) return
        autoChecked = true
        check(manual = false)
    }

    /** A manual check opens the dialog whatever the result; an automatic one only when there is an update. */
    fun check(manual: Boolean) {
        val s = _state.value
        if (s is UpdateState.Checking || s is UpdateState.Downloading) {
            if (manual) _dialogOpen.value = true
            return
        }
        if (s is UpdateState.Available || s is UpdateState.Ready) {
            if (manual) _dialogOpen.value = true
            return
        }
        if (manual) _dialogOpen.value = true
        _state.value = UpdateState.Checking
        job = app.scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { fetchLatest() } }
            result.onSuccess { info ->
                if (info == null) {
                    dir.deleteRecursively()
                    _state.value = UpdateState.UpToDate
                } else {
                    _state.value = UpdateState.Available(info)
                    _dialogOpen.value = true
                }
            }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                _state.value = UpdateState.Failed()
            }
        }
    }

    fun download() {
        val info = when (val s = _state.value) {
            is UpdateState.Available -> s.info
            is UpdateState.Failed -> s.info ?: return
            else -> return
        }
        val target = File(dir, info.fileName)
        if (target.exists() && (info.size <= 0 || target.length() == info.size)) {
            _state.value = UpdateState.Ready(info, target)
            return
        }
        _state.value = UpdateState.Downloading(info, 0f)
        job = app.scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    dir.mkdirs()
                    dir.listFiles()?.forEach { it.delete() }
                    downloadTo(info, target) { p -> _state.value = UpdateState.Downloading(info, p) }
                }
            }
            result.onSuccess { _state.value = UpdateState.Ready(info, target) }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    File(dir, info.fileName + ".part").delete()
                    _state.value = UpdateState.Failed(info)
                }
        }
    }

    fun cancel() {
        val s = _state.value as? UpdateState.Downloading ?: return
        job?.cancel()
        File(dir, s.info.fileName + ".part").delete()
        _state.value = UpdateState.Available(s.info)
    }

    fun install(context: Context) {
        val s = _state.value as? UpdateState.Ready ?: return
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            _state.value = s.copy(needsPermission = true)
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updatefiles", s.file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    fun dismiss() {
        _dialogOpen.value = false
    }

    // ---- GitHub ----

    private fun fetchLatest(): UpdateInfo? {
        val release = JSONObject(httpGet("$API/releases/latest"))
        val tag = release.getString("tag_name")
        val assets = release.optJSONArray("assets") ?: return null
        var best: UpdateInfo? = null
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name")
            val code = APK_NAME.matchEntire(name)?.groupValues?.get(2)?.toIntOrNull() ?: continue
            if (best == null || code > best.versionCode) {
                best = UpdateInfo(
                    tag = tag,
                    versionCode = code,
                    fileName = name,
                    url = a.optString("browser_download_url"),
                    size = a.optLong("size"),
                    commits = emptyList(),
                    totalCommits = 0,
                )
            }
        }
        val found = best ?: return null
        if (found.versionCode <= BuildConfig.VERSION_CODE || found.url.isBlank()) return null
        // The tag moves as soon as it is pushed again, while the release keeps the old APK until the new
        // build is done; the release's target is the commit that APK was built from.
        val head = release.optString("target_commitish").takeIf { COMMIT_SHA.matches(it) } ?: tag
        val (commits, total) = runCatching { fetchCommits(head) }.getOrDefault(emptyList<CommitItem>() to 0)
        return found.copy(commits = commits, totalCommits = total)
    }

    private fun fetchCommits(head: String): Pair<List<CommitItem>, Int> {
        val base = BuildConfig.GIT_SHA.ifEmpty { BuildConfig.VERSION_NAME }
        val json = JSONObject(httpGet("$API/compare/${enc(base)}...${enc(head)}"))
        val arr = json.optJSONArray("commits") ?: return emptyList<CommitItem>() to 0
        val list = ArrayList<CommitItem>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            if ((c.optJSONArray("parents")?.length() ?: 0) > 1) continue
            val message = c.optJSONObject("commit")?.optString("message").orEmpty().lineSequence().firstOrNull().orEmpty().trim()
            if (message.isEmpty()) continue
            list += CommitItem(c.optString("sha").take(7), message)
        }
        return list.reversed() to json.optInt("total_commits", list.size)
    }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 12000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "YukiPlayer/${BuildConfig.VERSION_NAME}")
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
        } finally {
            c.disconnect()
        }
    }

    private suspend fun downloadTo(info: UpdateInfo, target: File, onProgress: (Float) -> Unit) {
        val c = URL(info.url).openConnection() as HttpURLConnection
        val part = File(target.parentFile, target.name + ".part")
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "YukiPlayer/${BuildConfig.VERSION_NAME}")
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: info.size
            c.inputStream.use { input ->
                FileOutputStream(part).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var read = 0L
                    var last = -1
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (total > 0) {
                            val percent = (read * 100 / total).toInt()
                            if (percent != last) {
                                last = percent
                                onProgress(percent / 100f)
                            }
                        }
                    }
                }
            }
            if (info.size > 0 && part.length() != info.size) throw IOException("Incomplete download")
            if (!part.renameTo(target)) throw IOException("Could not save the update")
        } finally {
            c.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private companion object {
        const val API = "https://api.github.com/repos/dre698/YukiPlayer"
        val COMMIT_SHA = Regex("[0-9a-f]{40}")
        val APK_NAME = Regex("""^YukiPlayer-(.+)-(\d+)\.apk$""")
    }
}
