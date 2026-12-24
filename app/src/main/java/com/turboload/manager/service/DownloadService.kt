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
import com.turboload.manager.domain.formatBytes
import com.turboload.manager.domain.formatEta
import com.turboload.manager.domain.formatSpeed
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collector: Job? = null
    private var currentId = -1L
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = (application as TurboLoadApp).container.manager
        val id = intent?.getLongExtra(EXTRA_ID, -1L) ?: -1L
        when (intent?.action) {
            ACTION_PAUSE_ALL -> manager.pauseAll()
            ACTION_PAUSE -> manager.pause(id)
            ACTION_RESUME -> manager.resume(id)
            ACTION_CANCEL -> manager.cancel(id)
        }
        ServiceCompat.startForeground(this, 1, build(null, null), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (collector == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "turboload:download")
                .apply { acquire(6 * 60 * 60 * 1000L) }
            collector = scope.launch {
                val dao = (application as TurboLoadApp).container.dao
                combine(manager.live, manager.activeCount, dao.observeAll()) { live, n, all -> Triple(live, n, all) }
                    .conflate().collect { (live, n, all) ->
                    if (n == 0) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@collect
                    }
                    // Satu notifikasi (id 1) untuk satu unduhan yang benar-benar berjalan; antrean tidak pernah ditampilkan.
                    // Tetap pada unduhan yang sama selama masih berjalan agar tidak berkedip; ganti bila selesai/jeda/batal.
                    val running = all.filter { it.status == Status.DOWNLOADING }
                    val cur = running.firstOrNull { it.id == currentId } ?: running.minByOrNull { it.id }
                    currentId = cur?.id ?: -1L
                    getSystemService(android.app.NotificationManager::class.java).notify(1, build(cur, cur?.let { live[it.id] }))
                    delay(1000) // batasi pembaruan notifikasi ~1x/detik
                }
            }
        }
        return START_STICKY
    }

    private fun act(action: String, id: Long) = PendingIntent.getService(
        this, id.toInt() * 4 + (if (action == ACTION_CANCEL) 1 else if (action == ACTION_RESUME) 2 else 3),
        Intent(this, DownloadService::class.java).setAction(action).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun build(one: DownloadEntity?, l: Live?): Notification {
        val c = com.turboload.manager.i18n.Lang.ctx(this)
        val b = NotificationCompat.Builder(this, Notifications.CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(Notifications.openApp(this))
        if (one == null) { // belum ada unduhan yang benar-benar berjalan (hanya antre/menunggu): tanpa nama file
            val pause = PendingIntent.getService(
                this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_PAUSE_ALL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return b.setContentTitle("TurboLoad").setContentText(c.getString(R.string.svc_preparing))
                .setProgress(100, 0, true).addAction(0, c.getString(R.string.svc_pause_all), pause).build()
        }
        val done = l?.downloaded ?: one.downloadedBytes
        val total = l?.total?.takeIf { it > 0 } ?: one.totalBytes
        val p = if (total > 0) (done * 100 / total).toInt() else -1
        val sp = l?.speed ?: 0L
        val eta = if (sp > 0 && total > 0) (total - done) / sp else -1L
        val size = if (total > 0) "${formatBytes(done)} / ${formatBytes(total)}" else formatBytes(done)
        val line1 = listOfNotNull(c.getString(R.string.status_downloading), size, if (p >= 0) "$p%" else null).joinToString(" • ")
        val line2 = listOfNotNull(formatSpeed(sp), if (eta >= 0) c.getString(R.string.svc_eta, formatEta(c, eta)) else null).joinToString(" • ")
        return b.setContentTitle(one.fileName).setContentText(line1)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$line1\n$line2"))
            .setSubText(line2)
            .setProgress(100, p.coerceAtLeast(0), p < 0)
            .addAction(0, c.getString(R.string.svc_pause), act(ACTION_PAUSE, one.id))
            .addAction(0, c.getString(R.string.svc_cancel), act(ACTION_CANCEL, one.id)).build()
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
    }
}
