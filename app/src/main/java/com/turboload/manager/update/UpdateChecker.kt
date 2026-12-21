package com.turboload.manager.update

import android.content.Context
import android.net.ConnectivityManager
import androidx.annotation.StringRes
import androidx.work.*
import com.turboload.manager.R
import com.turboload.manager.TurboLoadApp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val done: Long, val total: Long) : UpdateState
    data class Verifying(val info: UpdateInfo) : UpdateState
    data class Ready(val info: UpdateInfo, val file: File) : UpdateState
    data class NeedPermission(val info: UpdateInfo, val file: File) : UpdateState
    data class Failed(@StringRes val res: Int, val args: List<Any>, val info: UpdateInfo?) : UpdateState {
        fun text(ctx: Context): String = ctx.getString(res, *args.toTypedArray())
    }
}

/** Alur update: cek -> (disetujui pengguna) unduh -> verifikasi -> Package Installer. */
class UpdateChecker(private val ctx: Context, val settings: UpdateSettings) {
    private val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    val repo = GitHubReleaseRepository(client)
    private val downloader = ApkDownloader(ctx, client)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val dialog = MutableStateFlow(false)
    val latest = MutableStateFlow<UpdateInfo?>(null)

    val installed: String get() = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0.0.0"

    suspend fun check(showDialog: Boolean): UpdateState {
        val cur = state.value
        if (cur is UpdateState.Downloading || cur is UpdateState.Verifying || cur is UpdateState.Checking) return cur
        state.value = UpdateState.Checking
        val s: UpdateState = try {
            val info = repo.latest()
            latest.value = info
            settings.lastCheck = System.currentTimeMillis()
            when {
                parseSemver(info.tag) == null -> UpdateState.Failed(R.string.upd_err_no_version, listOf(info.tag), null)
                !isNewer(info.tag, installed) -> UpdateState.UpToDate
                info.apkUrl == null -> UpdateState.Failed(R.string.upd_err_latest_no_apk, emptyList(), info)
                else -> UpdateState.Available(info).also { if (showDialog) dialog.value = true }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: UpdateException) { UpdateState.Failed(e.res, e.args.toList(), null) }
        catch (e: Exception) { UpdateState.Failed(R.string.upd_err_read_release, emptyList(), null) }
        state.value = s
        return s
    }

    /** Cek saat aplikasi dibuka (jika diaktifkan), tidak lebih sering dari tiap 3 jam. */
    fun startupCheck() {
        if (!settings.state.value.onStartup || System.currentTimeMillis() - settings.lastCheck < 3 * 3600_000L) return
        scope.launch { check(showDialog = true) }
    }

    fun checkAsync(showDialog: Boolean) { scope.launch { check(showDialog) } }

    fun download(info: UpdateInfo) {
        if (state.value is UpdateState.Downloading || state.value is UpdateState.Verifying) return
        job = scope.launch {
            try {
                val cm = ctx.getSystemService(ConnectivityManager::class.java)
                if (settings.state.value.wifiOnly && cm.isActiveNetworkMetered)
                    throw UpdateException(UpdateError.WIFI_ONLY, R.string.upd_err_wifi_only)
                state.value = UpdateState.Downloading(info, 0, info.apkSize)
                val sha = repo.checksum(info)
                val f = downloader.download(info) { d, t -> state.value = UpdateState.Downloading(info, d, t) }
                state.value = UpdateState.Verifying(info)
                withContext(Dispatchers.IO) { ApkVerifier.verify(ctx, f, sha, info.apkSize) }
                state.value = UpdateState.Ready(info, f)
            } catch (e: CancellationException) {
                downloader.clear(); state.value = UpdateState.Available(info); throw e
            } catch (e: UpdateException) {
                downloader.clear(); state.value = UpdateState.Failed(e.res, e.args.toList(), info)
            } catch (e: Exception) {
                downloader.clear(); state.value = UpdateState.Failed(R.string.upd_err_failed, listOf(e.message ?: e.javaClass.simpleName), info)
            }
        }
    }

    fun cancel() { job?.cancel() }

    /** Dipanggil hanya setelah verifikasi lolos. Tanpa izin "Install unknown apps", pengguna dibawa ke pengaturannya. */
    fun install(info: UpdateInfo, file: File) {
        if (!ApkInstaller.canInstall(ctx)) {
            state.value = UpdateState.NeedPermission(info, file)
            ApkInstaller.openPermissionSettings(ctx)
            return
        }
        state.value = UpdateState.Ready(info, file)
        try { ApkInstaller.install(ctx, file) } catch (e: UpdateException) { state.value = UpdateState.Failed(e.res, e.args.toList(), info) }
    }

    fun schedule() {
        val wm = WorkManager.getInstance(ctx)
        val p = settings.state.value
        if (!p.auto) { wm.cancelUniqueWork(WORK); return }
        wm.enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<UpdateWorker>(p.intervalHours.toLong(), TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build(),
        )
    }

    companion object { const val WORK = "turboload_update_check" }
}

class UpdateWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val u = (applicationContext as TurboLoadApp).container.updates
        val s = u.check(showDialog = false)
        if (s is UpdateState.Available && u.settings.state.value.notify && u.settings.lastNotified != s.info.tag) {
            UpdateNotificationManager.notifyAvailable(applicationContext, s.info)
            u.settings.lastNotified = s.info.tag
        }
        return Result.success()
    }
}
