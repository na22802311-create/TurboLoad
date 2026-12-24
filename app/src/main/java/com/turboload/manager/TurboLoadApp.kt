package com.turboload.manager

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.turboload.manager.adblock.AdBlock
import com.turboload.manager.data.AppDatabase
import com.turboload.manager.data.AppSettings
import com.turboload.manager.data.DownloadManager
import com.turboload.manager.domain.AddDownloadUseCase
import com.turboload.manager.service.Notifications
import com.turboload.manager.update.UpdateChecker
import com.turboload.manager.update.UpdateNotificationManager
import com.turboload.manager.update.UpdateSettings

class AppContainer(ctx: Context) {
    val settings = AppSettings(ctx)
    val dao = Room.databaseBuilder(ctx, AppDatabase::class.java, "turboload_database").addMigrations(AppDatabase.MIGRATION_1_2).build().dao()
    val manager = DownloadManager(ctx, dao, settings)
    val addDownload = AddDownloadUseCase(ctx, dao, manager, settings)
    val updates = UpdateChecker(ctx, UpdateSettings(ctx))
    val adblock = AdBlock(ctx)
}

class TurboLoadApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.turboload.manager.i18n.Lang.init(this)
        Notifications.createChannels(this)
        UpdateNotificationManager.createChannel(this)
        container = AppContainer(this)
        container.updates.schedule()
        container.adblock.start()
    }
}
