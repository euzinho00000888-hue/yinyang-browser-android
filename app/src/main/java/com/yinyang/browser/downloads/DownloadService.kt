package com.yinyang.browser.downloads

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yinyang.browser.R
import com.yinyang.browser.ui.DownloadsActivity

/** Mantém os downloads vivos em segundo plano e mostra o progresso numa notificação. */
class DownloadService : Service() {
    private val listener: () -> Unit = { refresh() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        Downloader.listeners.add(listener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, build(), type)
        if (Downloader.activeCount() == 0) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        Downloader.listeners.remove(listener)
        super.onDestroy()
    }

    private fun refresh() {
        if (Downloader.activeCount() == 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build())
    }

    private fun build(): Notification {
        val active = Downloader.all().filter { it.active }
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, DownloadsActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val first = active.firstOrNull()
        val title = if (active.size > 1) "Baixando ${active.size} arquivos" else first?.fileName ?: "Downloads"
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentIntent(pi)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        val pct = if (active.size == 1) first!!.percent else -1
        if (pct >= 0) b.setProgress(100, pct, false).setContentText("$pct%")
        else b.setProgress(0, 0, true)
        return b.build()
    }

    companion object {
        private const val CHANNEL = "yy_downloads"
        private const val NOTIFICATION_ID = 4201

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                val ch = NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
            }
        }

        /** Liga o serviço quando há download ativo (a partir da tela em primeiro plano). */
        fun sync(context: Context) {
            if (Downloader.activeCount() > 0) {
                try {
                    ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
                } catch (_: Exception) { /* app em segundo plano: o download continua enquanto o processo viver */ }
            }
        }
    }
}
