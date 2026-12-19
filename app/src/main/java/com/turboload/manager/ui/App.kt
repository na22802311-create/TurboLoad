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

private val tabs = listOf(
    "Beranda" to Icons.Rounded.Home,
    "Unduhan" to Icons.Rounded.Download,
    "Browser" to Icons.Rounded.Public,
    "Berkas" to Icons.Rounded.Folder,
    "Pengaturan" to Icons.Rounded.Settings,
)

@Composable
fun TurboLoadRoot(vm: MainViewModel, pendingUrl: String?, clipUrl: String?, onPendingHandled: () -> Unit, onClipHandled: () -> Unit) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var stage by rememberSaveable { mutableIntStateOf(0) } // 0 splash, 1 onboarding, 2 utama
    when (stage) {
        0 -> SplashScreen { stage = if (prefs.onboarded) 2 else 1 }
        1 -> OnboardingScreen { vm.update { it.copy(onboarded = true) }; stage = 2 }
        else -> MainScaffold(vm, pendingUrl, clipUrl, onPendingHandled, onClipHandled)
    }
}

@Composable
private fun MainScaffold(vm: MainViewModel, pendingUrl: String?, clipUrl: String?, onPendingHandled: () -> Unit, onClipHandled: () -> Unit) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var addDialog by remember { mutableStateOf<AddPrefill?>(null) }
    val browser = remember { BrowserHolder(ctx) { addDialog = it } }

    LaunchedEffect(pendingUrl) {
        if (pendingUrl != null) { addDialog = AddPrefill(url = pendingUrl); onPendingHandled() }
    }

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
                2 -> BrowserScreen(browser) { addDialog = it }
                3 -> FilesScreen(vm)
                else -> SettingsScreen(vm)
            }
        }
    }

    addDialog?.let { AddDownloadDialog(it, vm) { addDialog = null } }

    if (clipUrl != null) AlertDialog(
        onDismissRequest = onClipHandled,
        title = { Text("Link terdeteksi") },
        text = { Text("TurboLoad menemukan link di clipboard:\n$clipUrl\n\nUnduh dengan TurboLoad?") },
        confirmButton = { TextButton({ addDialog = AddPrefill(url = clipUrl); onClipHandled() }) { Text("Unduh") } },
        dismissButton = { TextButton(onClipHandled) { Text("Abaikan") } },
    )
}
