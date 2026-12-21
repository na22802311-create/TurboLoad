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
import com.turboload.manager.data.DownloadEntity
import com.turboload.manager.data.Live
import com.turboload.manager.data.Status
import com.turboload.manager.domain.formatEta
import com.turboload.manager.domain.formatSpeed
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collector: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val shown = mutableSetOf<Long>() // unduhan yang punya notifikasi sendiri

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = (application as TurboLoadApp).container.manager
        val id = intent?.getLongExtra(EXTRA_ID, -1L) ?: -1L
        when (intent?.action) {
            ACTION_PAUSE_ALL -> manager.pauseAll()
            ACTION_PAUSE -> manager.pause(id)
            ACTION_RESUME -> manager.resume(id)
            ACTION_CANCEL -> { manager.cancel(id); shown -= id; getSystemService(android.app.NotificationManager::class.java).cancel(NID + id.toInt()) }
        }
        ServiceCompat.startForeground(this, 1, build(0, 0, 0L), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (collector == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "turboload:download")
                .apply { acquire(6 * 60 * 60 * 1000L) }
            collector = scope.launch {
                val dao = (application as TurboLoadApp).container.dao
                combine(manager.live, manager.activeCount, dao.observeAll()) { live, n, all -> Triple(live, n, all) }
                    .conflate().collect { (live, n, all) ->
                    perDownload(live, all)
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
                    delay(1000) // batasi pembaruan notifikasi ~1x/detik
                }
            }
        }
        return START_STICKY
    }

    /** Satu notifikasi per unduhan: nama, persen, kecepatan, ETA, dan Pause/Resume + Cancel. */
    private fun perDownload(live: Map<Long, Live>, all: List<DownloadEntity>) {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        all.forEach { d ->
            val active = d.status == Status.DOWNLOADING || d.status == Status.QUEUED || d.status == Status.WAITING_NETWORK
            when {
                active -> { shown += d.id; nm.notify(NID + d.id.toInt(), item(d, live[d.id], false)) }
                d.status == Status.PAUSED && d.id in shown -> nm.notify(NID + d.id.toInt(), item(d, null, true))
                d.id in shown -> { shown -= d.id; nm.cancel(NID + d.id.toInt()) }
            }
        }
    }

    private fun item(d: DownloadEntity, l: Live?, paused: Boolean): Notification {
        val done = l?.downloaded ?: d.downloadedBytes
        val total = l?.total?.takeIf { it > 0 } ?: d.totalBytes
        val pct = if (total > 0) (done * 100 / total).toInt() else -1
        val speed = l?.speed ?: 0L
        val eta = if (speed > 0 && total > 0) (total - done) / speed else -1L
        val c = com.turboload.manager.i18n.Lang.ctx(this)
        val text = when {
            paused -> c.getString(R.string.svc_paused_pct, pct.coerceAtLeast(0))
            d.status != Status.DOWNLOADING -> c.getString(R.string.svc_waiting)
            else -> listOfNotNull(if (pct >= 0) "$pct%" else null, formatSpeed(speed), if (eta >= 0) c.getString(R.string.svc_eta, formatEta(c, eta)) else null).joinToString(" • ")
        }
        return NotificationCompat.Builder(this, Notifications.CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setSubText(c.getString(if (paused) R.string.svc_sub_paused else R.string.svc_sub_started))
            .setContentTitle(d.fileName).setContentText(text)
            .setProgress(100, pct.coerceAtLeast(0), pct < 0 && !paused)
            .setOngoing(!paused).setOnlyAlertOnce(true).setContentIntent(Notifications.openApp(this))
            .addAction(0, c.getString(if (paused) R.string.svc_resume else R.string.svc_pause), act(if (paused) ACTION_RESUME else ACTION_PAUSE, d.id))
            .addAction(0, c.getString(R.string.svc_cancel), act(ACTION_CANCEL, d.id)).build()
    }

    private fun act(action: String, id: Long) = PendingIntent.getService(
        this, id.toInt() * 4 + (if (action == ACTION_CANCEL) 1 else if (action == ACTION_RESUME) 2 else 3),
        Intent(this, DownloadService::class.java).setAction(action).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun build(count: Int, pct: Int, speed: Long): Notification {
        val pause = PendingIntent.getService(
            this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_PAUSE_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val c = com.turboload.manager.i18n.Lang.ctx(this)
        return NotificationCompat.Builder(this, Notifications.CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("TurboLoad")
            .setContentText(if (count == 0) c.getString(R.string.svc_preparing) else c.getString(R.string.svc_count_speed, count, formatSpeed(speed)))
            .setProgress(100, pct.coerceAtLeast(0), pct < 0)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(Notifications.openApp(this))
            .addAction(0, c.getString(R.string.svc_pause_all), pause).build()
    }

    // Android 15 membatasi layanan dataSync (~6 jam); hentikan dengan rapi saat batas tercapai.
    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object {
        const val ACTION_PAUSE_ALL = "com.turboload.manager.PAUSE_ALL"
        const val ACTION_PAUSE = "com.turboload.manager.PAUSE"
        const val ACTION_RESUME = "com.turboload.manager.RESUME"
        const val ACTION_CANCEL = "com.turboload.manager.CANCEL"
        const val EXTRA_ID = "id"
        private const val NID = 1_000_000
    }
}
