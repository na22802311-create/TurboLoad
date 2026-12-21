package com.turboload.manager.update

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
import com.turboload.manager.i18n.Lang

object UpdateNotificationManager {
    const val CHANNEL = "updates"
    const val EXTRA_OPEN_UPDATE = "openUpdate"

    fun createChannel(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, Lang.ctx(ctx).getString(R.string.upd_channel), NotificationManager.IMPORTANCE_DEFAULT))
    }

    /** Hanya memberi tahu; tidak mengunduh atau memasang apa pun. */
    fun notifyAvailable(ctx: Context, info: UpdateInfo) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            ctx, 77, Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN_UPDATE, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val l = Lang.ctx(ctx)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(l.getString(R.string.upd_notif_title))
            .setContentText(l.getString(R.string.upd_notif_text, info.tag.removePrefix("v")))
            .setContentIntent(open).setAutoCancel(true).build()
        NotificationManagerCompat.from(ctx).notify(2001, n)
    }
}
