package com.turboload.manager.service

import android.content.Context
import androidx.work.*
import com.turboload.manager.TurboLoadApp
import java.util.concurrent.TimeUnit

class ScheduleWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        (applicationContext as TurboLoadApp).container.manager.pump()
        return Result.success()
    }
}

/** Membangunkan antrean pada waktu terjadwal; pump() hanya menjalankan unduhan yang sudah jatuh tempo. */
fun scheduleAt(ctx: Context, at: Long) {
    val delay = (at - System.currentTimeMillis()).coerceAtLeast(0)
    WorkManager.getInstance(ctx).enqueueUniqueWork(
        "turboload_sched_$at", ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<ScheduleWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build(),
    )
}
