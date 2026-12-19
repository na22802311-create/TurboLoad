package com.turboload.manager.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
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
            throw UpdateException(UpdateError.DOWNLOAD, "Downloaded file size does not match the release (${file.length()} vs $expectedSize bytes).")
        if (!sha256(file).equals(expectedSha, true))
            throw UpdateException(UpdateError.CHECKSUM, "Checksum mismatch. The file was not installed.")
        val pm = ctx.packageManager
        val apk = pm.getPackageArchiveInfo(file.path, flags)
            ?: throw UpdateException(UpdateError.INCOMPATIBLE, "The downloaded file is not a valid APK.")
        if (apk.packageName != ctx.packageName)
            throw UpdateException(UpdateError.INCOMPATIBLE, "The APK belongs to a different app (${apk.packageName}).")
        val installed = pm.getPackageInfo(ctx.packageName, flags)
        if (PackageInfoCompat.getLongVersionCode(apk) <= PackageInfoCompat.getLongVersionCode(installed))
            throw UpdateException(UpdateError.INCOMPATIBLE, "The APK is not newer than the installed version.")
        if (Build.VERSION.SDK_INT >= 24 && (apk.applicationInfo?.minSdkVersion ?: 0) > Build.VERSION.SDK_INT)
            throw UpdateException(UpdateError.INCOMPATIBLE, "This update needs a newer Android version.")
        val a = signers(apk)
        if (a.isEmpty() || a != signers(installed))
            throw UpdateException(
                UpdateError.SIGNATURE,
                "Signature mismatch: the update is signed with a different key than the installed app, so Android would refuse it. " +
                    "If you installed a development build, uninstall it once and install the official release; later updates will then work.",
            )
    }
}
