package com.turboload.manager.data

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.content.ContextCompat
import com.turboload.manager.service.DownloadService
import com.turboload.manager.service.Notifications
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Antrean + batas unduhan bersamaan + kebijakan jaringan. Engine hanya mengurus satu unduhan. */
class DownloadManager(
    private val ctx: Context,
    private val dao: DownloadDao,
    private val settings: AppSettings,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val mutex = Mutex()
    private val engine = DownloadEngine(ctx, dao, settings)
    val live get() = engine.live
    val activeCount = MutableStateFlow(0)
    suspend fun peek(d: DownloadEntity) = engine.peek(d)

    init {
        scope.launch {
            val resume = settings.state.value.autoResume
            dao.pending().forEach { dao.setStatus(it.id, if (resume) Status.QUEUED else Status.PAUSED, null) }
            // Sisa berkas sementara milik unduhan yang sudah dihapus (hanya nama N.part/N.json di folder kerja TurboLoad).
            for (t in setOf("", settings.state.value.saveTreeUri)) Part.sweep(ctx, t) { dao.get(it) != null }
            pump()
        }
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = onNetworkChange()
            override fun onLost(network: Network) = onNetworkChange()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = onNetworkChange()
        })
    }

    private fun networkAllowed(): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return !settings.state.value.wifiOnly || !cm.isActiveNetworkMetered
    }

    private fun onNetworkChange() {
        scope.launch {
            if (!networkAllowed()) {
                jobs.keys.forEach { id ->
                    dao.setStatus(id, Status.WAITING_NETWORK, null) // status dulu, baru batalkan, agar tidak dijalankan ulang
                    jobs[id]?.cancel()
                }
            }
            pump()
        }
    }

    fun pump() {
        scope.launch {
            mutex.withLock {
                val p = settings.state.value
                val allowed = networkAllowed()
                val now = System.currentTimeMillis()
                var slots = p.maxSimultaneous - jobs.size
                for (d in dao.pending()) {
                    if (jobs.containsKey(d.id) || d.scheduledAt > now) continue
                    if (!allowed) {
                        if (d.status != Status.WAITING_NETWORK) dao.setStatus(d.id, Status.WAITING_NETWORK, null)
                        continue
                    }
                    if (slots <= 0) {
                        if (d.status != Status.QUEUED) dao.setStatus(d.id, Status.QUEUED, null)
                        continue
                    }
                    slots--
                    start(d.id)
                }
            }
        }
    }

    private fun start(id: Long) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                dao.setStatus(id, Status.DOWNLOADING, null)
                engine.run(id)
            } finally {
                withContext(NonCancellable) {
                    jobs.remove(id)
                    activeCount.value = jobs.size
                    dao.get(id)?.let { if (it.status == Status.COMPLETED || it.status == Status.FAILED) Notifications.result(ctx, it) }
                }
                pump()
            }
        }
        jobs[id] = job
        activeCount.value = jobs.size
        job.start()
        try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
        } catch (_: Exception) {
            // Start dari latar belakang ditolak sistem: unduhan tetap berjalan selama proses hidup.
        }
    }

    fun resume(id: Long) { scope.launch { dao.setStatus(id, Status.QUEUED, null); pump() } }

    fun pause(id: Long) { scope.launch { dao.setStatus(id, Status.PAUSED, null); jobs[id]?.cancel() } }

    fun pauseAll() {
        scope.launch {
            dao.pending().forEach { dao.setStatus(it.id, Status.PAUSED, null); jobs[it.id]?.cancel() }
        }
    }

    fun cancel(id: Long) {
        scope.launch {
            dao.setStatus(id, Status.CANCELED, null)
            jobs[id]?.cancelAndJoin()
            cleanup(id)
        }
    }

    fun restart(id: Long) {
        scope.launch {
            jobs[id]?.let { dao.setStatus(id, Status.PAUSED, null); it.cancelAndJoin() }
            cleanup(id)
            dao.get(id)?.let {
                dao.update(it.copy(downloadedBytes = 0, totalBytes = -1, probed = false, status = Status.QUEUED, error = null, filePath = null))
            }
            pump()
        }
    }

    /**
     * Mengganti URL (dan header/cookie/User-Agent sesi) unduhan lama lalu melanjutkannya. Berkas .part dan segmen
     * sengaja tidak disentuh, sehingga engine meneruskan dari byte terakhir. Pemanggil wajib sudah memverifikasi link barunya.
     */
    fun replaceLink(id: Long, url: String, headers: String, cookie: String, userAgent: String, etag: String?) {
        scope.launch {
            jobs[id]?.let { dao.setStatus(id, Status.PAUSED, null); it.cancelAndJoin() }
            dao.get(id)?.let {
                dao.update(it.copy(url = url, headers = headers, cookie = cookie, userAgent = userAgent, etag = etag ?: it.etag, error = null))
            }
            resume(id)
        }
    }

    fun delete(id: Long, deleteFile: Boolean) {
        scope.launch {
            jobs[id]?.let { dao.setStatus(id, Status.PAUSED, null); it.cancelAndJoin() }
            val d = dao.get(id)
            cleanup(id)
            if (deleteFile) d?.filePath?.let { Storage.delete(ctx, it) }
            dao.delete(id)
        }
    }

    private suspend fun cleanup(id: Long) {
        dao.get(id)?.let { Part(ctx, it.workTree, id).delete() }
        dao.deleteSegments(id)
    }
}
