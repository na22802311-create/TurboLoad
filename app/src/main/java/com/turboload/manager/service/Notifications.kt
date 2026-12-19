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
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, "Progres unduhan", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_DONE, "Unduhan selesai/gagal", NotificationManager.IMPORTANCE_DEFAULT))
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
        val n = NotificationCompat.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (ok) "TurboLoad • Unduhan selesai" else "TurboLoad • Unduhan gagal")
            .setContentText(if (ok) d.fileName else "${d.fileName}: ${d.error ?: "kesalahan"}")
            .setContentIntent(openApp(ctx)).setAutoCancel(true).build()
        NotificationManagerCompat.from(ctx).notify(1000 + d.id.toInt(), n)
    }
}
