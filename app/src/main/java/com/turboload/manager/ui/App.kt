package com.turboload.manager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.domain.AddResult
import com.turboload.manager.update.UpdateDialog
import com.turboload.manager.update.UpdateHistoryScreen
import com.turboload.manager.domain.looksLikeDownload

private val tabs = listOf(
    "Beranda" to Icons.Rounded.Home,
    "Unduhan" to Icons.Rounded.Download,
    "Browser" to Icons.Rounded.Public,
    "Berkas" to Icons.Rounded.Folder,
    "Pengaturan" to Icons.Rounded.Settings,
)

@Composable
fun TurboLoadRoot(vm: MainViewModel, pending: AddPrefill?, clipUrl: String?, onPendingHandled: () -> Unit, onClipHandled: () -> Unit) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var stage by rememberSaveable { mutableIntStateOf(0) } // 0 splash, 1 onboarding, 2 utama
    when (stage) {
        0 -> SplashScreen { stage = if (prefs.onboarded) 2 else 1 }
        1 -> OnboardingScreen { vm.update { it.copy(onboarded = true) }; stage = 2 }
        else -> MainScaffold(vm, pending, clipUrl, onPendingHandled, onClipHandled)
    }
}

@Composable
private fun MainScaffold(vm: MainViewModel, pending: AddPrefill?, clipUrl: String?, onPendingHandled: () -> Unit, onClipHandled: () -> Unit) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableStateOf("") }
    var addDialog by remember { mutableStateOf<AddPrefill?>(null) }
    val browser = remember { BrowserHolder(ctx) { addDialog = it } }

    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<AddPrefill?>(null) }

    // Link dari browser/aplikasi lain: satu per satu. Tanpa konfirmasi hanya untuk berkas yang jelas
    // (bertipe MIME file atau ekstensi dikenal); teks biasa yang dibagikan selalu ditanyakan dulu.
    LaunchedEffect(pending, confirm) {
        val p = pending ?: return@LaunchedEffect
        if (confirm != null) return@LaunchedEffect
        val supported = p.mime.isNotBlank() || looksLikeDownload(p.url)
        if ((!prefs.askBefore || prefs.alwaysUse) && supported) {
            val r = vm.addExternal(p, prefs.autoStart)
            toast(ctx, when (r) {
                is AddResult.Added -> if (prefs.autoStart) "TurboLoad Download Started" else "Added to TurboLoad (paused)"
                is AddResult.Duplicate -> "Already in TurboLoad"
                is AddResult.Invalid -> r.reason
            })
        } else confirm = p
        onPendingHandled()
    }
    LaunchedEffect(clipUrl, confirm) {
        if (clipUrl != null && confirm == null) { confirm = AddPrefill(url = clipUrl); onClipHandled() }
    }

    UpdateDialog(vm.updates)
    if (page == "history") { UpdateHistoryScreen(vm.updates) { page = "" }; return }
    if (page == "adblock") { AdBlockScreen(vm.adblock) { page = "" }; return }

    Scaffold(
        topBar = { BrandTopBar(tabs[tab].first) },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(tab == i, { tab = i }, icon = { Icon(icon, label) }, label = { Text(label) })
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> HomeScreen(vm) { addDialog = AddPrefill() }
                1 -> DownloadsScreen(vm) { addDialog = AddPrefill() }
                2 -> BrowserScreen(browser, { page = "adblock" }) { addDialog = it }
                3 -> FilesScreen(vm)
                else -> SettingsScreen(vm) { page = it }
            }
        }
    }

    addDialog?.let { AddDownloadDialog(it, vm) { addDialog = null } }

    confirm?.let { ExternalDownloadDialog(it, vm) { confirm = null } }
}
