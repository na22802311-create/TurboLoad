package com.turboload.manager.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.turboload.manager.R
import com.turboload.manager.TurboLoadApp
import com.turboload.manager.domain.formatSpeed
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collector: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = (application as TurboLoadApp).container.manager
        if (intent?.action == ACTION_PAUSE_ALL) manager.pauseAll()
        ServiceCompat.startForeground(this, 1, build(0, 0, 0L), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (collector == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "turboload:download")
                .apply { acquire(6 * 60 * 60 * 1000L) }
            collector = scope.launch {
                combine(manager.live, manager.activeCount) { live, n -> live to n }.collect { (live, n) ->
                    if (n == 0) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@collect
                    }
                    val done = live.values.sumOf { it.downloaded }
                    val total = live.values.filter { it.total > 0 }.sumOf { it.total }
                    val pct = if (total > 0) (done * 100 / total).toInt() else -1
                    val speed = live.values.sumOf { it.speed }
                    getSystemService(android.app.NotificationManager::class.java).notify(1, build(n, pct, speed))
                }
            }
        }
        return START_STICKY
    }

    private fun build(count: Int, pct: Int, speed: Long): Notification {
        val pause = PendingIntent.getService(
            this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_PAUSE_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, Notifications.CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("TurboLoad")
            .setContentText(if (count == 0) "Menyiapkan unduhan…" else "$count unduhan • ${formatSpeed(speed)}")
            .setProgress(100, pct.coerceAtLeast(0), pct < 0)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(Notifications.openApp(this))
            .addAction(0, "Jeda semua", pause).build()
    }

    // Android 15 membatasi layanan dataSync (~6 jam); hentikan dengan rapi saat batas tercapai.
    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object { const val ACTION_PAUSE_ALL = "com.turboload.manager.PAUSE_ALL" }
}
