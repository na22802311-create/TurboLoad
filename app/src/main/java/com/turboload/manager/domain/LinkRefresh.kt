package com.turboload.manager.domain

import androidx.annotation.StringRes
import com.turboload.manager.R
import com.turboload.manager.data.DownloadEntity
import com.turboload.manager.data.LinkInfo
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Tahap Refresh Link; labelnya tampil di banner Browser dan di kartu unduhan. */
enum class RefreshPhase(@StringRes val labelRes: Int) {
    BROWSER_OPEN(R.string.rl_phase_browser_open),
    WAITING(R.string.rl_phase_waiting),
    FOUND(R.string.rl_phase_found),
    VERIFYING(R.string.rl_phase_verifying),
    UPDATED(R.string.rl_phase_updated),
    RESUMING(R.string.rl_phase_resuming),
    MISMATCH(R.string.rl_phase_mismatch),
    FAILED(R.string.rl_phase_failed);

    /** Sedang diproses: link lain yang masuk pada tahap ini diabaikan. */
    val busy get() = this == FOUND || this == VERIFYING || this == UPDATED || this == RESUMING
}

data class RefreshState(
    val id: Long,
    val fileName: String,
    val pageUrl: String?,
    val phase: RefreshPhase,
    val detail: String? = null,
    val startedAt: Long = System.currentTimeMillis(),
)

/** Halaman asal unduhan. Browser TurboLoad menyimpannya sebagai header Referer, jadi tidak perlu kolom database baru. */
val DownloadEntity.pageUrl: String?
    get() = headers.lines().firstOrNull { it.startsWith("Referer:", true) }
        ?.substringAfter(':')?.trim()?.takeIf { it.startsWith("http", true) }

// shortcut: dua label terakhir host, bukan Public Suffix List; ganti bila domain seperti .co.id memicu salah cocok.
private fun hostKey(url: String) = url.toHttpUrlOrNull()?.host?.split('.')?.takeLast(2)?.joinToString(".")

/** Alasan penolakan: id string + argumen, diterjemahkan di tempat tampil. */
class Mismatch(@StringRes val res: Int, val args: List<Any> = emptyList())

/**
 * Memeriksa apakah [cand] (link baru) adalah berkas yang sama dengan unduhan [old]; null = cocok, selain itu [Mismatch].
 * Wajib: ukuran sama, dan Range didukung bila unduhan lama memakainya. ETag yang berbeda menolak; ETag yang sama cukup.
 * Tanpa ETag perlu minimal dua kesamaan dari: jalur URL (ID konten), nama berkas, domain sumber, halaman asal.
 * Nama berkas saja tidak pernah cukup.
 */
fun linkMismatch(old: DownloadEntity, cand: DownloadEntity, info: LinkInfo): Mismatch? {
    if (old.totalBytes > 0 && info.size != old.totalBytes)
        return Mismatch(R.string.rl_err_size, listOf(formatBytes(info.size), formatBytes(old.totalBytes)))
    if (old.resumable && !info.ranges) return Mismatch(R.string.rl_err_range)
    if (old.etag != null && info.etag != null && old.etag != info.etag) return Mismatch(R.string.rl_err_etag)
    if (old.etag != null && old.etag == info.etag) return null
    val oldPath = old.url.toHttpUrlOrNull()?.encodedPath
    val oldHost = hostKey(old.url)
    val oldPage = old.pageUrl?.toHttpUrlOrNull()?.host
    val signals = listOf(
        oldPath != null && oldPath != "/" && oldPath == cand.url.toHttpUrlOrNull()?.encodedPath,
        old.fileName.equals(info.name, ignoreCase = true),
        oldHost != null && oldHost == hostKey(cand.url),
        oldPage != null && oldPage == cand.pageUrl?.toHttpUrlOrNull()?.host,
    ).count { it }
    return if (signals >= 2) null else Mismatch(R.string.rl_err_nomatch)
}
