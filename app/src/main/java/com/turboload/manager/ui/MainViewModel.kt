package com.turboload.manager.ui

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.turboload.manager.R
import com.turboload.manager.TurboLoadApp
import com.turboload.manager.data.*
import com.turboload.manager.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class DownloadUi(val d: DownloadEntity, val downloaded: Long, val total: Long, val speed: Long) {
    val progress get() = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f
    val etaSeconds get() = if (speed > 0 && total > 0) (total - downloaded) / speed else -1L
}

data class Stats(val total: Int = 0, val active: Int = 0, val done: Int = 0, val failed: Int = 0, val bytes: Long = 0, val speed: Long = 0)

class MainViewModel(private val app: TurboLoadApp) : ViewModel() {
    private val c = app.container
    private val dao = c.dao
    val prefs = c.settings.state
    val updates get() = c.updates
    val adblock get() = c.adblock

    val downloads: StateFlow<List<DownloadUi>> = combine(dao.observeAll(), c.manager.live) { list, live ->
        list.map { d ->
            val l = live[d.id]
            DownloadUi(d, l?.downloaded ?: d.downloadedBytes, if (l != null && l.total > 0) l.total else d.totalBytes, l?.speed ?: 0)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stats: StateFlow<Stats> = downloads.map { l ->
        Stats(
            total = l.size,
            active = l.count { it.d.status in setOf(Status.DOWNLOADING, Status.QUEUED, Status.WAITING_NETWORK) },
            done = l.count { it.d.status == Status.COMPLETED },
            failed = l.count { it.d.status == Status.FAILED },
            bytes = l.sumOf { it.downloaded.coerceAtLeast(0) },
            speed = l.sumOf { it.speed },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Stats())

    val speedHistory: StateFlow<List<Float>> = c.manager.live
        .map { it.values.sumOf { v -> v.speed }.toFloat() }
        .runningFold(emptyList<Float>()) { acc, s -> (acc + s).takeLast(60) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun add(r: AddRequest, allowDuplicate: Boolean = false) = c.addDownload(r, allowDuplicate)

    /** Info berkas untuk dialog konfirmasi; gagal (mis. HTTP 403) dikembalikan sebagai Result, bukan crash. */
    suspend fun peek(p: AddPrefill): Result<LinkInfo> = runCatching {
        c.manager.peek(DownloadEntity(url = p.url, fileName = "", headers = p.headers, cookie = p.cookie, userAgent = p.userAgent))
    }

    suspend fun addExternal(p: AddPrefill, start: Boolean) =
        add(AddRequest(p.url, p.fileName, headers = p.headers, cookie = p.cookie, userAgent = p.userAgent, startNow = start))

    fun pause(id: Long) = c.manager.pause(id)
    fun resume(id: Long) = c.manager.resume(id)
    fun cancel(id: Long) = c.manager.cancel(id)
    fun restart(id: Long) = c.manager.restart(id)
    fun delete(id: Long, withFile: Boolean) = c.manager.delete(id, withFile)

    // ---- Refresh Link: ganti URL unduhan gagal/terhenti tanpa membuat tugas baru ----
    val refresh = MutableStateFlow<RefreshState?>(null)

    fun startRefresh(id: Long) {
        viewModelScope.launch {
            val d = dao.get(id) ?: return@launch
            val page = d.pageUrl
            refresh.value = RefreshState(id, d.fileName, page, if (page != null) RefreshPhase.BROWSER_OPEN else RefreshPhase.WAITING)
        }
    }

    fun cancelRefresh() { refresh.value = null }

    /** Mengubah tahap hanya bila sesi refresh ini masih aktif (belum dibatalkan atau diganti sesi lain). */
    private fun RefreshState.push(phase: RefreshPhase, detail: String? = null): Boolean {
        var active = false
        refresh.update { if (it?.startedAt == startedAt) { active = true; copy(phase = phase, detail = detail) } else it }
        return active
    }

    /** Link baru dari browser/clipboard saat mode Refresh Link: diverifikasi terhadap unduhan lama, baru dipakai. */
    fun submitRefresh(p: AddPrefill) {
        val s = refresh.value ?: return
        if (s.phase.busy || !s.push(RefreshPhase.FOUND)) return
        viewModelScope.launch {
            val lc = com.turboload.manager.i18n.Lang.ctx(app)
            val old = dao.get(s.id)
            if (old == null) { refresh.value = null; return@launch }
            if (!s.push(RefreshPhase.VERIFYING)) return@launch
            // Header/cookie/User-Agent hasil tangkapan baru menggantikan yang lama; yang kosong (link ditempel) memakai yang lama.
            val cand = old.copy(
                url = p.url.trim(), headers = p.headers.ifBlank { old.headers },
                cookie = p.cookie.ifBlank { old.cookie }, userAgent = p.userAgent.ifBlank { old.userAgent },
            )
            val info = runCatching { c.manager.peek(cand) }.getOrElse {
                s.push(RefreshPhase.FAILED, it.message ?: it.javaClass.simpleName)
                return@launch
            }
            val why = linkMismatch(old, cand, info)
            if (why != null) { s.push(RefreshPhase.MISMATCH, lc.getString(why.res, *why.args.toTypedArray())); return@launch }
            if (!s.push(RefreshPhase.UPDATED)) return@launch
            c.manager.replaceLink(old.id, cand.url, cand.headers, cand.cookie, cand.userAgent, info.etag)
            s.push(
                RefreshPhase.RESUMING,
                if (old.resumable && old.totalBytes > 0) lc.getString(R.string.rl_detail_from_pct, "${old.downloadedBytes * 100 / old.totalBytes}%") else lc.getString(R.string.rl_detail_from_start),
            )
            delay(2500)
            if (refresh.value?.phase == RefreshPhase.RESUMING) refresh.value = null
        }
    }

    fun update(f: (Prefs) -> Prefs) { c.settings.update(f); c.manager.pump() }

    fun networkInfo(): String {
        val lc = com.turboload.manager.i18n.Lang.ctx(app)
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return lc.getString(R.string.vm_offline)
        val t = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> lc.getString(R.string.vm_cellular)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> lc.getString(R.string.vm_network)
        }
        val mbps = caps.linkDownstreamBandwidthKbps / 1000
        return if (mbps > 0) lc.getString(R.string.vm_speed_est, t, mbps) else t
    }

    // ---- Operasi berkas ----
    suspend fun rename(d: DownloadEntity, newName: String): Boolean = withContext(Dispatchers.IO) {
        val path = d.filePath ?: return@withContext false
        val clean = Names.sanitize(newName)
        val np = Storage.rename(app, path, clean) ?: return@withContext false
        dao.update(d.copy(filePath = np, fileName = Storage.displayName(app, np), nameLocked = true))
        true
    }

    suspend fun move(d: DownloadEntity, folder: File): Boolean = withContext(Dispatchers.IO) {
        val path = d.filePath ?: return@withContext false
        val np = Storage.move(path, folder) ?: return@withContext false
        dao.update(d.copy(filePath = np))
        true
    }

    suspend fun createFolder(name: String) = withContext(Dispatchers.IO) {
        Storage.createFolder(app, prefs.value.saveTreeUri, name)
    }

    fun folders(): List<File> = Storage.folders(app)
    val saveTree get() = prefs.value.saveTreeUri
    suspend fun folderOverview() = withContext(Dispatchers.IO) { Folders.overview(app, saveTree) }
    suspend fun folderFiles(f: String) = withContext(Dispatchers.IO) { Folders.list(app, saveTree, f) }

    // ---- Ekspor/impor daftar + konfigurasi (password dan cookie sengaja tidak diekspor) ----
    suspend fun export(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            dao.observeAll().first().forEach {
                arr.put(JSONObject().put("url", it.url).put("fileName", it.fileName).put("headers", it.headers))
            }
            val json = JSONObject().put("app", "TurboLoad").put("version", 1)
                .put("settings", c.settings.toJson()).put("downloads", arr)
            app.contentResolver.openOutputStream(uri, "w")!!.use { it.write(json.toString(2).toByteArray()) }
        }.isSuccess
    }

    /** Mengembalikan jumlah unduhan yang ditambahkan (dalam keadaan jeda), atau -1 jika berkas tidak valid. */
    suspend fun import(uri: Uri): Int = withContext(Dispatchers.IO) {
        runCatching {
            val text = app.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
            val json = JSONObject(text)
            require(json.optString("app") == "TurboLoad")
            json.optJSONObject("settings")?.let { c.settings.applyJson(it) }
            var n = 0
            val arr = json.optJSONArray("downloads") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val r = c.addDownload(
                    AddRequest(o.getString("url"), o.optString("fileName"), headers = o.optString("headers"), startNow = false)
                )
                if (r is AddResult.Added) n++
            }
            n
        }.getOrDefault(-1)
    }
}
