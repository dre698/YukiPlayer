package com.dre698.yuki.player.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.dre698.yuki.player.MainActivity
import com.dre698.yuki.player.i18n.tr
import com.dre698.yuki.player.yuki
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Foreground service that only exists to keep downloads running (and visible) while the queue has songs. */
class DownloadService : Service() {
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Downloads"), NotificationManager.IMPORTANCE_LOW))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) applicationContext.yuki.downloads.cancelWaiting()
        val first = build(emptyList())
        // Refused once the daily limit is used up.
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(ID, first)
        }.isSuccess
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (job == null) {
            val app = applicationContext.yuki
            job = app.scope.launch {
                app.downloads.items.collect { list ->
                    if (list.isEmpty()) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        getSystemService(NotificationManager::class.java).notify(ID, build(list))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15 limits dataSync services to 6 hours a day; not stopping here crashes the app. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        job?.cancel()
        job = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        job?.cancel()
        job = null
        super.onDestroy()
    }

    private fun build(list: List<Downloads.Item>): Notification {
        val current = list.firstOrNull { it.percent >= 0 } ?: list.firstOrNull()
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (list.size > 1) "${tr("Downloading")} (${list.size})" else tr("Downloading")
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (list.size > 1) {
            val cancel = PendingIntent.getService(
                this, 1,
                Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, tr("Cancel queued"), cancel)
        }
        if (current != null) {
            builder.setContentText(current.song.title)
            builder.setProgress(100, current.percent.coerceAtLeast(0), current.percent < 0)
        }
        return builder.build()
    }

    private companion object {
        const val CHANNEL = "downloads"
        const val ID = 42
        const val ACTION_CANCEL = "com.dre698.yuki.player.CANCEL_DOWNLOADS"
    }
}
