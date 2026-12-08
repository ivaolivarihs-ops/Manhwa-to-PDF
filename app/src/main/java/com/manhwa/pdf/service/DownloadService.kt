package com.manhwa.pdf.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.manhwa.pdf.MainActivity
import com.manhwa.pdf.data.JobController
import com.manhwa.pdf.data.JobRequest
import com.manhwa.pdf.data.MangaJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Foreground service so long downloads keep running with the screen off. */
class DownloadService : Service() {

    companion object {
        const val ACTION_START = "com.manhwa.pdf.START"
        const val ACTION_CANCEL = "com.manhwa.pdf.CANCEL"
        private const val EXTRA_URL = "url"
        private const val EXTRA_START = "start"
        private const val EXTRA_END = "end"
        private const val EXTRA_WIDTH = "width"
        private const val CHANNEL_ID = "manhwa_download"
        private const val NOTIF_PROGRESS = 1
        private const val NOTIF_DONE = 2

        fun startIntent(ctx: Context, req: JobRequest): Intent {
            val i = Intent(ctx, DownloadService::class.java)
            i.action = ACTION_START
            i.putExtra(EXTRA_URL, req.url)
            i.putExtra(EXTRA_WIDTH, req.width)
            val s = req.startCh
            if (s != null) i.putExtra(EXTRA_START, s)
            val e = req.endCh
            if (e != null) i.putExtra(EXTRA_END, e)
            return i
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> job?.cancel()
            ACTION_START -> if (intent != null) startJob(intent)
        }
        return START_NOT_STICKY
    }

    private fun startJob(intent: Intent) {
        createChannel()
        startForeground(
            NOTIF_PROGRESS,
            progressNotification(0, "Starting..."),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        if (job?.isActive == true) return

        val req = JobRequest(
            url = intent.getStringExtra(EXTRA_URL).orEmpty(),
            startCh = if (intent.hasExtra(EXTRA_START)) intent.getDoubleExtra(EXTRA_START, 0.0) else null,
            endCh = if (intent.hasExtra(EXTRA_END)) intent.getDoubleExtra(EXTRA_END, 0.0) else null,
            width = intent.getIntExtra(EXTRA_WIDTH, 800),
        )

        JobController.begin()

        val watcher = scope.launch {
            JobController.state
                .map { Pair(it.progress, it.status) }
                .distinctUntilChanged()
                .collect { p -> notifyProgress(p.first, p.second) }
        }

        job = scope.launch {
            try {
                MangaJob(applicationContext).run(req)
            } catch (e: CancellationException) {
                // already reported by MangaJob
            } catch (e: Throwable) {
                JobController.fail(e.message ?: e.toString())
            } finally {
                watcher.cancel()
                val st = JobController.state.value
                if (st.pdfUri != null && st.error == null) notifyDone(st.pdfName ?: "PDF")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannel(ch)
    }

    private fun openAppIntent(): PendingIntent {
        val i = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun progressNotification(pct: Int, text: String): Notification {
        val cancelIntent = Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL)
        val cancelPi = PendingIntent.getService(
            this, 1, cancelIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Manhwa to PDF")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, pct, false)
            .setContentIntent(openAppIntent())
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPi)
            .build()
    }

    private fun notifyProgress(pct: Int, text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_PROGRESS, progressNotification(pct, text))
    }

    private fun notifyDone(name: String) {
        val nm = getSystemService(NotificationManager::class.java)
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("PDF ready")
            .setContentText(name)
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_DONE, n)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
