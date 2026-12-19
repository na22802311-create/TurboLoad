package com.turboload.manager.domain

import android.content.Context
import com.turboload.manager.data.*
import com.turboload.manager.service.scheduleAt
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

enum class Category(val label: String) {
    VIDEO("Video"), AUDIO("Audio"), DOCUMENT("Dokumen"), APK("APK"),
    IMAGE("Gambar"), ARCHIVE("Arsip"), OTHER("Lainnya");

    companion object {
        private val video = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "flv", "wmv", "m4v", "ts")
        private val audio = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma")
        private val doc = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "epub", "odt", "rtf")
        private val image = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic")
        private val archive = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso")

        fun of(name: String, mime: String?): Category {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when {
                ext in setOf("apk", "xapk", "apks") -> APK
                ext in video || mime?.startsWith("video/") == true -> VIDEO
                ext in audio || mime?.startsWith("audio/") == true -> AUDIO
                ext in image || mime?.startsWith("image/") == true -> IMAGE
                ext in archive -> ARCHIVE
                ext in doc || mime == "application/pdf" -> DOCUMENT
                else -> OTHER
            }
        }

        fun parse(s: String) = runCatching { valueOf(s) }.getOrDefault(OTHER)
    }
}

/** Heuristik murah: ekstensi di URL dikenali sebagai berkas (video, arsip, dokumen, APK, ...). */
fun looksLikeDownload(url: String) = Category.of(Names.fromUrl(url), null) != Category.OTHER

fun statusLabel(s: Status) = when (s) {
    Status.QUEUED -> "Antre"
    Status.DOWNLOADING -> "Mengunduh"
    Status.PAUSED -> "Dijeda"
    Status.COMPLETED -> "Selesai"
    Status.FAILED -> "Gagal"
    Status.CANCELED -> "Dibatalkan"
    Status.WAITING_NETWORK -> "Menunggu jaringan"
}

fun formatBytes(b: Long): String {
    if (b < 0) return "—"
    if (b < 1024) return "$b B"
    val u = arrayOf("KB", "MB", "GB", "TB")
    var v = b / 1024.0
    var i = 0
    while (v >= 1024 && i < u.lastIndex) { v /= 1024; i++ }
    return String.format(Locale.getDefault(), "%.1f %s", v, u[i])
}

fun formatSpeed(bps: Long) = formatBytes(bps) + "/s"

fun formatEta(seconds: Long): String = when {
    seconds < 0 -> "—"
    seconds < 60 -> "${seconds}d"
    seconds < 3600 -> "${seconds / 60}m ${seconds % 60}d"
    else -> "${seconds / 3600}j ${(seconds % 3600) / 60}m"
}

data class AddRequest(
    val url: String,
    val fileName: String = "",
    val connections: Int? = null,
    val headers: String = "",
    val cookie: String = "",
    val userAgent: String = "",
    val authUser: String = "",
    val authPass: String = "",
    val sha256: String = "",
    val scheduledAt: Long = 0,
    val startNow: Boolean = true,
)

sealed interface AddResult {
    data class Added(val id: Long) : AddResult
    data class Duplicate(val existing: DownloadEntity) : AddResult
    data class Invalid(val reason: String) : AddResult
}

class AddDownloadUseCase(
    private val ctx: Context,
    private val dao: DownloadDao,
    private val manager: DownloadManager,
    private val settings: AppSettings,
) {
    suspend operator fun invoke(r: AddRequest, allowDuplicate: Boolean = false): AddResult {
        val raw = r.url.trim()
        val http = raw.toHttpUrlOrNull()
            ?: return AddResult.Invalid(
                if (raw.startsWith("ftp://", true)) "Protokol FTP belum didukung di versi 1.0.0"
                else "URL tidak valid. Gunakan alamat http:// atau https://"
            )
        if (!allowDuplicate) dao.findByUrl(http.toString())?.let { return AddResult.Duplicate(it) }
        val name = Names.sanitize(r.fileName.ifBlank { Names.fromUrl(http.toString()) })
        val id = dao.insert(
            DownloadEntity(
                url = http.toString(), fileName = name, nameLocked = r.fileName.isNotBlank(),
                connections = (r.connections ?: settings.state.value.maxConnections).coerceIn(1, 32),
                headers = r.headers.trim(), cookie = r.cookie.trim(), userAgent = r.userAgent.trim(),
                authUser = r.authUser.trim(), authPassEnc = Crypto.encrypt(r.authPass),
                sha256 = r.sha256.trim(), category = Category.of(name, null).name,
                status = if (r.startNow) Status.QUEUED else Status.PAUSED, scheduledAt = r.scheduledAt,
            )
        )
        if (r.scheduledAt > System.currentTimeMillis()) scheduleAt(ctx, r.scheduledAt)
        if (r.startNow) manager.pump()
        return AddResult.Added(id)
    }
}
