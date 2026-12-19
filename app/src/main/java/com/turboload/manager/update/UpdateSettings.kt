package com.turboload.manager.update

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UpdatePrefs(
    val auto: Boolean = true,
    val onStartup: Boolean = true,
    val intervalHours: Int = 24,
    val wifiOnly: Boolean = true,
    val notify: Boolean = true,
)

class UpdateSettings(ctx: Context) {
    private val sp = ctx.getSharedPreferences("turboload_updates", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        UpdatePrefs(
            sp.getBoolean("auto", true), sp.getBoolean("onStartup", true),
            sp.getInt("intervalHours", 24).coerceIn(6, 24 * 14), sp.getBoolean("wifiOnly", true), sp.getBoolean("notify", true),
        )
    )
    val state: StateFlow<UpdatePrefs> = _state.asStateFlow()

    fun update(f: (UpdatePrefs) -> UpdatePrefs) {
        val n = f(_state.value)
        _state.value = n
        sp.edit().putBoolean("auto", n.auto).putBoolean("onStartup", n.onStartup).putInt("intervalHours", n.intervalHours)
            .putBoolean("wifiOnly", n.wifiOnly).putBoolean("notify", n.notify).apply()
    }

    var lastCheck: Long
        get() = sp.getLong("lastCheck", 0)
        set(v) = sp.edit().putLong("lastCheck", v).apply()

    var lastNotified: String
        get() = sp.getString("lastNotified", "") ?: ""
        set(v) = sp.edit().putString("lastNotified", v).apply()
}
