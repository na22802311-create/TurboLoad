package com.turboload.manager.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.turboload.manager.R
import androidx.core.content.FileProvider
import java.io.File

/** Pemasangan lewat Package Installer resmi Android; pengguna selalu menyetujui sendiri. Tidak ada instalasi senyap. */
object ApkInstaller {
    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    fun openPermissionSettings(ctx: Context) = ctx.startActivity(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    @Throws(UpdateException::class)
    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(i) } catch (e: ActivityNotFoundException) {
            throw UpdateException(UpdateError.INCOMPATIBLE, R.string.upd_err_no_installer)
        }
    }
}
