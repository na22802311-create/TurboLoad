package com.turboload.manager

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.turboload.manager.data.AppDatabase
import com.turboload.manager.data.AppSettings
import com.turboload.manager.data.DownloadManager
import com.turboload.manager.domain.AddDownloadUseCase
import com.turboload.manager.service.Notifications

class AppContainer(ctx: Context) {
    val settings = AppSettings(ctx)
    val dao = Room.databaseBuilder(ctx, AppDatabase::class.java, "turboload_database").build().dao()
    val manager = DownloadManager(ctx, dao, settings)
    val addDownload = AddDownloadUseCase(ctx, dao, manager, settings)
}

class TurboLoadApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        container = AppContainer(this)
    }
}
