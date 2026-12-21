package com.turboload.manager.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.turboload.manager.MainActivity
import com.turboload.manager.R
import com.turboload.manager.data.DownloadEntity
import com.turboload.manager.data.Status

object Notifications {
    const val CH_PROGRESS = "progress"
    const val CH_DONE = "done"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val c = com.turboload.manager.i18n.Lang.ctx(ctx)
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, c.getString(R.string.svc_ch_progress), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_DONE, c.getString(R.string.svc_ch_done), NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun result(ctx: Context, d: DownloadEntity) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val ok = d.status == Status.COMPLETED
        val c = com.turboload.manager.i18n.Lang.ctx(ctx)
        val n = NotificationCompat.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(c.getString(if (ok) R.string.svc_done_title else R.string.svc_failed_title))
            .setContentText(if (ok) d.fileName else c.getString(R.string.svc_failed_text, d.fileName, d.error ?: c.getString(R.string.svc_error_generic)))
            .setContentIntent(openApp(ctx)).setAutoCancel(true).build()
        NotificationManagerCompat.from(ctx).notify(1000 + d.id.toInt(), n)
    }
}
