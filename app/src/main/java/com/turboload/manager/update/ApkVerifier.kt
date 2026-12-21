package com.turboload.manager.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.turboload.manager.R
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.security.MessageDigest

/** Memeriksa APK hasil unduhan SEBELUM boleh dipasang: ukuran, SHA-256, paket, versionCode, dan sertifikat penanda tangan. */
object ApkVerifier {
    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val b = ByteArray(64 * 1024); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private val flags get() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES

    private fun signers(pi: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) pi.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        else @Suppress("DEPRECATION") pi.signatures
        return sigs.orEmpty().map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
    }

    @Throws(UpdateException::class)
    fun verify(ctx: Context, file: File, expectedSha: String, expectedSize: Long) {
        if (expectedSize > 0 && file.length() != expectedSize)
            throw UpdateException(UpdateError.DOWNLOAD, R.string.upd_err_size, file.length(), expectedSize)
        if (!sha256(file).equals(expectedSha, true))
            throw UpdateException(UpdateError.CHECKSUM, R.string.upd_err_mismatch)
        val pm = ctx.packageManager
        val apk = pm.getPackageArchiveInfo(file.path, flags)
            ?: throw UpdateException(UpdateError.INCOMPATIBLE, R.string.upd_err_invalid_apk)
        if (apk.packageName != ctx.packageName)
            throw UpdateException(UpdateError.INCOMPATIBLE, R.string.upd_err_other_app, apk.packageName)
        val installed = pm.getPackageInfo(ctx.packageName, flags)
        if (PackageInfoCompat.getLongVersionCode(apk) <= PackageInfoCompat.getLongVersionCode(installed))
            throw UpdateException(UpdateError.INCOMPATIBLE, R.string.upd_err_not_newer)
        if (Build.VERSION.SDK_INT >= 24 && (apk.applicationInfo?.minSdkVersion ?: 0) > Build.VERSION.SDK_INT)
            throw UpdateException(UpdateError.INCOMPATIBLE, R.string.upd_err_needs_newer_android)
        val a = signers(apk)
        if (a.isEmpty() || a != signers(installed))
            throw UpdateException(UpdateError.SIGNATURE, R.string.upd_err_signature)
    }
}
