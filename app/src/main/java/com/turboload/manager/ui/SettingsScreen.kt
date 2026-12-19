package com.turboload.manager.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.update.UpdatePrefs
import com.turboload.manager.update.UpdateState
import kotlinx.coroutines.launch

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel, onOpen: (String) -> Unit) {
    val p by vm.prefs.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val up by vm.updates.settings.state.collectAsStateWithLifecycle()
    val upState by vm.updates.state.collectAsStateWithLifecycle()
    fun updateSettings(f: (UpdatePrefs) -> UpdatePrefs) { vm.updates.settings.update(f); vm.updates.schedule() }
    fun checkNow() = scope.launch {
        when (val s = vm.updates.check(showDialog = true)) {
            is UpdateState.UpToDate -> toast(ctx, "TurboLoad is up to date.")
            is UpdateState.Failed -> toast(ctx, s.message)
            else -> {}
        }
    }
    var speedText by remember(p.speedLimitKbps) { mutableStateOf(p.speedLimitKbps.toString()) }
    var uaText by remember { mutableStateOf(p.userAgent) }
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "1.0.0" }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            vm.update { it.copy(saveTreeUri = uri.toString()) }
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) scope.launch { toast(ctx, if (vm.export(uri)) "Ekspor berhasil" else "Ekspor gagal") }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val n = vm.import(uri)
            toast(ctx, if (n >= 0) "Impor berhasil: $n unduhan ditambahkan (dijeda)" else "Berkas bukan cadangan TurboLoad yang valid")
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionCard("Mesin unduh") {
            Text("Unduhan bersamaan maksimum: ${p.maxSimultaneous}")
            Slider(p.maxSimultaneous.toFloat(), { v -> vm.update { it.copy(maxSimultaneous = v.toInt()) } }, valueRange = 1f..10f, steps = 8)
            Text("Koneksi per unduhan: ${p.maxConnections}")
            Slider(p.maxConnections.toFloat(), { v -> vm.update { it.copy(maxConnections = v.toInt()) } }, valueRange = 1f..32f, steps = 30)
            OutlinedTextField(
                speedText, { t -> speedText = t.filter(Char::isDigit); vm.update { it.copy(speedLimitKbps = speedText.toIntOrNull() ?: 0) } },
                label = { Text("Batas kecepatan (KB/s, 0 = tanpa batas)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
            )
            SwitchRow("Coba ulang otomatis", p.autoRetry) { v -> vm.update { it.copy(autoRetry = v) } }
            SwitchRow("Lanjutkan otomatis saat aplikasi dibuka", p.autoResume) { v -> vm.update { it.copy(autoResume = v) } }
        }
        SectionCard("Jaringan") {
            Text("Mode jaringan")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!p.wifiOnly, { vm.update { it.copy(wifiOnly = false) } }, label = { Text("Wi-Fi + data seluler") })
                FilterChip(p.wifiOnly, { vm.update { it.copy(wifiOnly = true) } }, label = { Text("Hanya Wi-Fi") })
            }
            OutlinedTextField(
                uaText, { uaText = it; vm.update { s -> s.copy(userAgent = it) } },
                label = { Text("User-Agent") }, modifier = Modifier.fillMaxWidth(),
            )
        }
        SectionCard("Browser Integration") {
            SwitchRow("Enable External Browser Integration", p.extEnabled) { v -> vm.update { it.copy(extEnabled = v) }; setBrowserIntegration(ctx, v) }
            SwitchRow("Always Open Supported Downloads in TurboLoad", p.alwaysUse) { v -> vm.update { it.copy(alwaysUse = v) } }
            SwitchRow("Ask Before Downloading", p.askBefore) { v -> vm.update { it.copy(askBefore = v) } }
            SwitchRow("Automatically Start Download", p.autoStart) { v -> vm.update { it.copy(autoStart = v) } }
            SwitchRow("Detect Download Links", p.detectLinks) { v -> vm.update { it.copy(detectLinks = v) } }
            SwitchRow("Enable Clipboard Detection", p.clipboardWatch) { v -> vm.update { it.copy(clipboardWatch = v) } }
            Text(
                "Detect Download Links: clipboard only suggests links that look like files (zip, mp4, pdf, apk…). " +
                    "Always Open / Ask Before apply to links sent by other apps that are clearly files; shared plain text is always asked.",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "How it works: Android decides which app opens a link. When a browser offers \"Open with\", pick TurboLoad (tap Always to make it the default for file links). " +
                    "Chrome, Brave, Opera, Firefox, Edge and Samsung Internet start their own built-in download when you tap a file link, and Android gives other apps no way to intercept that. " +
                    "For those browsers: long-press the link > Share > TurboLoad, select the link text > TurboLoad, or copy the link.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        SectionCard("Browser") {
            val ab = vm.adblock
            val abp by ab.prefs.collectAsStateWithLifecycle()
            val abs by ab.stats.collectAsStateWithLifecycle()
            Text("AdBlock: ${if (abp.enabled) "ON" else "OFF"}  •  ${abs.requests} requests blocked", style = MaterialTheme.typography.bodySmall)
            Text("Works only inside TurboLoad's built-in browser. It never affects Chrome, Brave, Opera, Firefox, Edge or other apps.", style = MaterialTheme.typography.bodySmall)
            Button({ onOpen("adblock") }) { Text("AdBlock") }
        }
        SectionCard("Penyimpanan") {
            Text(
                if (p.saveTreeUri.isBlank()) "Folder: Android/data/com.turboload.manager/files/TurboLoad (bawaan)"
                else "Folder: " + Uri.decode(p.saveTreeUri.substringAfterLast("/tree/")),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ pickFolder.launch(null) }) { Text("Pilih folder") }
                if (p.saveTreeUri.isNotBlank()) OutlinedButton({ vm.update { it.copy(saveTreeUri = "") } }) { Text("Pakai bawaan") }
            }
            Text("Folder bawaan hanya terlihat oleh TurboLoad. Pilih folder (mis. Download/TurboLoad) agar berkas muncul di aplikasi File lain.", style = MaterialTheme.typography.bodySmall)
        }
        SectionCard("Tampilan") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("DARK" to "Gelap", "LIGHT" to "Terang", "SYSTEM" to "Ikuti sistem").forEach { (k, l) ->
                    FilterChip(p.theme == k, { vm.update { it.copy(theme = k) } }, label = { Text(l) })
                }
            }
        }
        SectionCard("Optimasi baterai") {
            Text("Agar unduhan tidak dihentikan sistem saat layar mati, izinkan TurboLoad berjalan tanpa pembatasan baterai.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton({ ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) { Text("Buka pengaturan baterai") }
        }
        SectionCard("Cadangan") {
            Text("Mengekspor daftar unduhan dan konfigurasi ke berkas JSON. Password dan cookie tidak ikut diekspor.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ exporter.launch("turboload-backup.json") }) { Text("Ekspor") }
                OutlinedButton({ importer.launch(arrayOf("application/json", "*/*")) }) { Text("Impor") }
            }
        }
        SectionCard("Updates") {
            SwitchRow("Automatic Update Check", up.auto) { v -> updateSettings { it.copy(auto = v) } }
            SwitchRow("Check on App Startup", up.onStartup) { v -> updateSettings { it.copy(onStartup = v) } }
            SwitchRow("Notify When Update Available", up.notify) { v -> updateSettings { it.copy(notify = v) } }
            SwitchRow("Download over Wi-Fi Only", up.wifiOnly) { v -> updateSettings { it.copy(wifiOnly = v) } }
            Text("Check Interval")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(6 to "6h", 12 to "12h", 24 to "1d", 72 to "3d", 168 to "7d").forEach { (h, l) ->
                    FilterChip(up.intervalHours == h, { updateSettings { it.copy(intervalHours = h) } }, label = { Text(l) })
                }
            }
            Button({ checkNow() }, enabled = upState !is UpdateState.Checking) {
                Text(if (upState is UpdateState.Checking) "Checking…" else "Check for Updates")
            }
            Text("TurboLoad never downloads or installs an update silently: you approve every update, and Android's installer asks again.", style = MaterialTheme.typography.bodySmall)
        }
        SectionCard("Tentang aplikasi") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TurboLogo(56.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("TurboLoad", style = MaterialTheme.typography.titleLarge)
                    Text("Advanced Android Download Manager", style = MaterialTheme.typography.bodySmall)
                    Text("Versi $version", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("TurboLoad adalah aplikasi Android Advanced Download Manager yang dirancang untuk memberikan pengalaman download cepat, stabil, dan efisien seperti Internet Download Manager (IDM) di PC.")
            Text("\"Download Faster. Download Smarter.\"", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.titleMedium)
            Text("© TurboLoad Team", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ checkNow() }, enabled = upState !is UpdateState.Checking) { Text("Check for Updates") }
                OutlinedButton({ onOpen("history") }) { Text("Update History") }
            }
        }
    }
}
