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
import com.turboload.manager.ui.MainViewModel
import com.turboload.manager.ui.TurboLoadRoot
import com.turboload.manager.ui.TurboLoadTheme

class MainActivity : ComponentActivity() {
    private val vm by viewModels<MainViewModel> {
        viewModelFactory { initializer { MainViewModel(application as TurboLoadApp) } }
    }
    private var pending by mutableStateOf<String?>(null)
    private var clipUrl by mutableStateOf<String?>(null)
    private var lastClip: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            val prefs by vm.prefs.collectAsStateWithLifecycle()
            TurboLoadTheme(prefs.theme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    TurboLoadRoot(vm, pending, clipUrl, { pending = null }, { clipUrl = null })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        val url = { t: CharSequence? -> t?.let { Regex("https?://\\S+").find(it)?.value } }
        when (i?.action) {
            Intent.ACTION_SEND -> pending = url(i.getStringExtra(Intent.EXTRA_TEXT))
            Intent.ACTION_PROCESS_TEXT -> pending = url(i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT))
            Intent.ACTION_VIEW -> pending = i.dataString
        }
    }

    // Android 10+ hanya mengizinkan baca clipboard saat aplikasi sedang fokus.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !vm.prefs.value.clipboardWatch) return
        val t = getSystemService(ClipboardManager::class.java).primaryClip
            ?.getItemAt(0)?.coerceToText(this)?.toString()?.trim() ?: return
        if (t != lastClip && (t.startsWith("http://") || t.startsWith("https://")) && !t.contains(' ')) {
            lastClip = t
            clipUrl = t
        }
    }
}
