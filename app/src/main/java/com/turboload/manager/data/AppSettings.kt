package com.turboload.manager.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

const val DEFAULT_UA =
    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36 TurboLoad/1.0.0"

data class Prefs(
    val maxSimultaneous: Int = 3,
    val maxConnections: Int = 8,
    val speedLimitKbps: Int = 0,
    val saveTreeUri: String = "",
    val wifiOnly: Boolean = false,
    val autoRetry: Boolean = true,
    val autoResume: Boolean = true,
    val clipboardWatch: Boolean = true,
    val extEnabled: Boolean = true,
    val alwaysUse: Boolean = false,
    val askBefore: Boolean = true,
    val autoStart: Boolean = true,
    val detectLinks: Boolean = true,
    val theme: String = "DARK",
    val userAgent: String = DEFAULT_UA,
    val onboarded: Boolean = false,
)

class AppSettings(ctx: Context) {
    private val sp = ctx.getSharedPreferences("turboload_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Prefs> = _state.asStateFlow()

    private fun load() = Prefs(
        maxSimultaneous = sp.getInt("maxSimultaneous", 3),
        maxConnections = sp.getInt("maxConnections", 8),
        speedLimitKbps = sp.getInt("speedLimitKbps", 0),
        saveTreeUri = sp.getString("saveTreeUri", "") ?: "",
        wifiOnly = sp.getBoolean("wifiOnly", false),
        autoRetry = sp.getBoolean("autoRetry", true),
        autoResume = sp.getBoolean("autoResume", true),
        clipboardWatch = sp.getBoolean("clipboardWatch", true),
        extEnabled = sp.getBoolean("extEnabled", true),
        alwaysUse = sp.getBoolean("alwaysUse", false),
        askBefore = sp.getBoolean("askBefore", true),
        autoStart = sp.getBoolean("autoStart", true),
        detectLinks = sp.getBoolean("detectLinks", true),
        theme = sp.getString("theme", "DARK") ?: "DARK",
        userAgent = sp.getString("userAgent", DEFAULT_UA) ?: DEFAULT_UA,
        onboarded = sp.getBoolean("onboarded", false),
    ).clamp()

    private fun Prefs.clamp() = copy(
        maxSimultaneous = maxSimultaneous.coerceIn(1, 10),
        maxConnections = maxConnections.coerceIn(1, 32),
        speedLimitKbps = speedLimitKbps.coerceAtLeast(0),
        userAgent = userAgent.ifBlank { DEFAULT_UA },
    )

    fun update(f: (Prefs) -> Prefs) {
        val n = f(_state.value).clamp()
        _state.value = n
        sp.edit()
            .putInt("maxSimultaneous", n.maxSimultaneous)
            .putInt("maxConnections", n.maxConnections)
            .putInt("speedLimitKbps", n.speedLimitKbps)
            .putString("saveTreeUri", n.saveTreeUri)
            .putBoolean("wifiOnly", n.wifiOnly)
            .putBoolean("autoRetry", n.autoRetry)
            .putBoolean("autoResume", n.autoResume)
            .putBoolean("clipboardWatch", n.clipboardWatch)
            .putBoolean("extEnabled", n.extEnabled)
            .putBoolean("alwaysUse", n.alwaysUse)
            .putBoolean("askBefore", n.askBefore)
            .putBoolean("autoStart", n.autoStart)
            .putBoolean("detectLinks", n.detectLinks)
            .putString("theme", n.theme)
            .putString("userAgent", n.userAgent)
            .putBoolean("onboarded", n.onboarded)
            .apply()
    }

    /** Folder penyimpanan tidak diekspor: izin SAF bersifat per-perangkat. */
    fun toJson(): JSONObject = _state.value.let {
        JSONObject()
            .put("maxSimultaneous", it.maxSimultaneous).put("maxConnections", it.maxConnections)
            .put("speedLimitKbps", it.speedLimitKbps).put("wifiOnly", it.wifiOnly)
            .put("autoRetry", it.autoRetry).put("autoResume", it.autoResume)
            .put("clipboardWatch", it.clipboardWatch).put("theme", it.theme).put("userAgent", it.userAgent)
    }

    fun applyJson(j: JSONObject) = update {
        it.copy(
            maxSimultaneous = j.optInt("maxSimultaneous", it.maxSimultaneous),
            maxConnections = j.optInt("maxConnections", it.maxConnections),
            speedLimitKbps = j.optInt("speedLimitKbps", it.speedLimitKbps),
            wifiOnly = j.optBoolean("wifiOnly", it.wifiOnly),
            autoRetry = j.optBoolean("autoRetry", it.autoRetry),
            autoResume = j.optBoolean("autoResume", it.autoResume),
            clipboardWatch = j.optBoolean("clipboardWatch", it.clipboardWatch),
            theme = j.optString("theme", it.theme),
            userAgent = j.optString("userAgent", it.userAgent),
        )
    }
}
