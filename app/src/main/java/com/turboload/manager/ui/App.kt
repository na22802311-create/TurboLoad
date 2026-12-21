package com.turboload.manager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.turboload.manager.R
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.domain.AddResult
import com.turboload.manager.domain.RefreshPhase
import com.turboload.manager.update.UpdateDialog
import com.turboload.manager.update.UpdateHistoryScreen
import com.turboload.manager.domain.looksLikeDownload

private val tabs = listOf(
    R.string.nav_home to Icons.Rounded.Home,
    R.string.nav_downloads to Icons.Rounded.Download,
    R.string.nav_browser to Icons.Rounded.Public,
    R.string.nav_files to Icons.Rounded.Folder,
    R.string.nav_settings to Icons.Rounded.Settings,
)
private const val DOWNLOADS_TAB = 1
private const val BROWSER_TAB = 2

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
    val refresh by vm.refresh.collectAsStateWithLifecycle()
    // Saat mode Refresh Link aktif, link yang ditangkap Browser memperbarui unduhan lama, bukan membuka dialog unduhan baru.
    val route: (AddPrefill) -> Unit = { if (vm.refresh.value != null) vm.submitRefresh(it) else addDialog = it }
    val browser = remember { BrowserHolder(ctx) { route(it) } }

    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<AddPrefill?>(null) }

    // Refresh Link dimulai: buka Browser yang sudah ada dan arahkan ke halaman asal bila tersimpan.
    LaunchedEffect(refresh?.startedAt) {
        val s = refresh ?: return@LaunchedEffect
        tab = BROWSER_TAB
        s.pageUrl?.let { browser.webView.loadUrl(it) }
    }
    // Link baru terverifikasi dan unduhan dilanjutkan: kembali ke daftar Unduhan.
    LaunchedEffect(refresh?.phase) {
        val s = refresh ?: return@LaunchedEffect
        if (s.phase == RefreshPhase.RESUMING) {
            tab = DOWNLOADS_TAB
            toast(ctx, ctx.getString(R.string.rl_toast_resuming, s.detail.orEmpty()))
        }
    }

    // Link dari browser/aplikasi lain: satu per satu. Tanpa konfirmasi hanya untuk berkas yang jelas
    // (bertipe MIME file atau ekstensi dikenal); teks biasa yang dibagikan selalu ditanyakan dulu.
    LaunchedEffect(pending, confirm) {
        val p = pending ?: return@LaunchedEffect
        if (confirm != null) return@LaunchedEffect
        val supported = p.mime.isNotBlank() || looksLikeDownload(p.url)
        if ((!prefs.askBefore || prefs.alwaysUse) && supported) {
            val r = vm.addExternal(p, prefs.autoStart)
            val lc = com.turboload.manager.i18n.Lang.ctx(ctx)
            toast(ctx, when (r) {
                is AddResult.Added -> lc.getString(if (prefs.autoStart) R.string.ext_started else R.string.ext_added_paused)
                is AddResult.Duplicate -> lc.getString(R.string.ext_duplicate)
                is AddResult.Invalid -> lc.getString(r.reason)
            })
        } else confirm = p
        onPendingHandled()
    }
    LaunchedEffect(clipUrl, confirm) {
        if (clipUrl != null && confirm == null) { confirm = AddPrefill(url = clipUrl); onClipHandled() }
    }

    UpdateDialog(vm.updates)
    if (page == "history") { UpdateHistoryScreen(vm.updates) { page = "" }; return }
    if (page == "language") { LanguageScreen { page = "" }; return }
    if (page == "adblock") { AdBlockScreen(vm.adblock) { page = "" }; return }

    Scaffold(
        // Browser memakai toolbar sendiri di paling atas (address bar), tanpa judul aplikasi di atasnya.
        topBar = { if (tab != BROWSER_TAB) BrandTopBar(stringResource(tabs[tab].first)) },
        bottomBar = { TurboNavBar(tabs, tab) { tab = it } },
    ) { pad ->
        // Tanpa topBar, toolbar browser sendiri yang menangani inset status bar agar warnanya menyambung.
        val content = if (tab == BROWSER_TAB) PaddingValues(bottom = pad.calculateBottomPadding()) else pad
        Box(Modifier.padding(content).fillMaxSize()) {
            when (tab) {
                0 -> HomeScreen(vm) { addDialog = AddPrefill() }
                1 -> DownloadsScreen(vm) { addDialog = AddPrefill() }
                2 -> BrowserScreen(browser, { page = "adblock" }, route) { if (refresh != null) vm.submitRefresh(it) else confirm = it }
                3 -> FilesScreen(vm)
                else -> SettingsScreen(vm) { page = it }
            }
            if (tab == BROWSER_TAB) refresh?.let { s ->
                RefreshBanner(s, onPaste = { vm.submitRefresh(AddPrefill(url = it)) }, onCancel = vm::cancelRefresh, modifier = Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    addDialog?.let { AddDownloadDialog(it, vm) { addDialog = null } }

    confirm?.let { ExternalDownloadDialog(it, vm) { confirm = null } }
}
