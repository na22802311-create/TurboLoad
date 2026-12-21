package com.turboload.manager.update

import androidx.annotation.StringRes

/** Satu-satunya sumber update resmi. APK dari URL lain ditolak. */
const val REPO_OWNER = "na22802311-create"
const val REPO_NAME = "TurboLoad"
const val RELEASE_DOWNLOAD_PREFIX = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/"
const val RELEASE_PAGE_PREFIX = "https://github.com/$REPO_OWNER/$REPO_NAME/"

data class UpdateInfo(
    val tag: String,
    val name: String,
    val notes: String,
    val publishedAt: String,
    val pageUrl: String,
    val apkUrl: String?,
    val apkName: String?,
    val apkSize: Long,
    val sha256Url: String?,
) {
    val date get() = publishedAt.take(10)
}

enum class UpdateError { OFFLINE, API, NOT_FOUND, NO_APK, NO_CHECKSUM, DOWNLOAD, CHECKSUM, SIGNATURE, INCOMPATIBLE, STORAGE, WIFI_ONLY }

/** [res] + [args] di-resolve saat ditampilkan (UpdateState.Failed.text). */
class UpdateException(val kind: UpdateError, @StringRes val res: Int, vararg val args: Any) : Exception(kind.name)

fun parseSemver(s: String): List<Int>? =
    Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)").find(s.trim())?.groupValues?.drop(1)?.map { it.toInt() }

/** true jika versi [latest] lebih baru dari [current]; tag yang bukan semver dianggap tidak lebih baru. */
fun isNewer(latest: String, current: String): Boolean {
    val a = parseSemver(latest) ?: return false
    val b = parseSemver(current) ?: return false
    for (i in 0..2) if (a[i] != b[i]) return a[i] > b[i]
    return false
}

/** Mengambil hash SHA-256 dari isi berkas checksum ("<hash>  <nama>" atau hanya hash). */
fun parseChecksum(text: String): String? =
    Regex("(?<![0-9a-fA-F])[0-9a-fA-F]{64}(?![0-9a-fA-F])").find(text)?.value?.lowercase()

/** Catatan rilis GitHub (markdown) -> teks polos sederhana. */
fun plainNotes(md: String): String =
    md.lines().joinToString("\n") { it.trimStart('#', ' ').replace("**", "").replace("`", "") }.trim()
