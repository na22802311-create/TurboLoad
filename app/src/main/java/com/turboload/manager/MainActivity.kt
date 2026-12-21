package com.turboload.manager

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.turboload.manager.domain.looksLikeDownload
import com.turboload.manager.i18n.WithLanguage
import com.turboload.manager.ui.AddPrefill
import com.turboload.manager.ui.MainViewModel
import com.turboload.manager.ui.setBrowserIntegration
import com.turboload.manager.ui.toPrefills
import com.turboload.manager.update.UpdateNotificationManager
import com.turboload.manager.ui.TurboLoadRoot
import com.turboload.manager.ui.TurboLoadTheme

class MainActivity : ComponentActivity() {
    private val vm by viewModels<MainViewModel> {
        viewModelFactory { initializer { MainViewModel(application as TurboLoadApp) } }
    }
    private var queue by mutableStateOf(listOf<AddPrefill>())
    private var clipUrl by mutableStateOf<String?>(null)
    private var lastClip: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setBrowserIntegration(this, vm.prefs.value.extEnabled)
        if (savedInstanceState == null) handle(intent)
        vm.updates.startupCheck()
        setContent {
            val prefs by vm.prefs.collectAsStateWithLifecycle()
            WithLanguage {
                TurboLoadTheme(prefs.theme) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        TurboLoadRoot(vm, queue.firstOrNull(), clipUrl, { queue = queue.drop(1) }, { clipUrl = null })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i == null) return
        if (i.getBooleanExtra(UpdateNotificationManager.EXTRA_OPEN_UPDATE, false)) vm.updates.checkAsync(showDialog = true)
        queue = queue + i.toPrefills()
    }

    // Android 10+ hanya mengizinkan baca clipboard saat aplikasi sedang fokus.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !vm.prefs.value.clipboardWatch) return
        val t = getSystemService(ClipboardManager::class.java).primaryClip
            ?.getItemAt(0)?.coerceToText(this)?.toString()?.trim() ?: return
        if (t != lastClip && (t.startsWith("http://") || t.startsWith("https://")) && !t.contains(' ') &&
            (!vm.prefs.value.detectLinks || looksLikeDownload(t))) {
            lastClip = t
            clipUrl = t
        }
    }
}
