package com.dre698.yuki.player.data

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import com.dre698.yuki.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the error of the last crash in a file, so it can be read, copied or shared after the app is opened
 * again. Only the latest crash is kept. Also dumps this app's recent log for sharing.
 */
object CrashLog {
    private const val FILE = "crash_log.txt"

    /** Records uncaught errors, then lets the previous handler end the process as usual. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun write(app: Context, thread: Thread, error: Throwable) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }
        val text = buildString {
            appendLine("Yuki Player ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(trace)
        }
        // Written straight away: the process is about to die.
        file(app).writeText(text)
    }

    private fun file(context: Context) = File(context.filesDir, FILE)

    /** The log of the last crash, or null if there is none. */
    fun read(context: Context): String? = file(context).takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() }

    fun clear(context: Context) {
        file(context).delete()
    }

    /** The most recent lines this app logged. Android only lets an app read its own log. */
    suspend fun appLog(): String = withContext(Dispatchers.IO) {
        runCatching {
            val process = ProcessBuilder("logcat", "-d", "-t", "2000", "-v", "threadtime").redirectErrorStream(true).start()
            val out = process.inputStream.bufferedReader().readText()
            process.waitFor()
            out
        }.getOrDefault("")
    }

    /** Opens the share sheet with [text] as a text file named [name]. */
    fun share(context: Context, text: String, name: String) {
        val dir = File(context.cacheDir, "logs").apply { mkdirs() }
        val target = File(dir, name).also { it.writeText(text) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updatefiles", target)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
