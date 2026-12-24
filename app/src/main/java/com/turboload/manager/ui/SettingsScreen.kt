package com.turboload.manager.ui

import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import com.turboload.manager.i18n.Lang
import com.turboload.manager.R
import androidx.compose.ui.res.stringResource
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
            is UpdateState.UpToDate -> toast(ctx, Lang.ctx(ctx).getString(R.string.set_up_to_date))
            is UpdateState.Failed -> toast(ctx, s.text(ctx))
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
        if (uri != null) scope.launch { toast(ctx, Lang.ctx(ctx).getString(if (vm.export(uri)) R.string.set_export_ok else R.string.set_export_fail)) }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val n = vm.import(uri)
            toast(ctx, if (n >= 0) Lang.ctx(ctx).getString(R.string.set_import_ok, n) else Lang.ctx(ctx).getString(R.string.set_import_invalid))
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionCard(stringResource(R.string.lang_general)) {
            val tag by Lang.tag.collectAsStateWithLifecycle()
            OutlinedButton({ onOpen("language") }, Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.lang_current), style = MaterialTheme.typography.labelSmall)
                    Text(Lang.current(tag)?.native ?: stringResource(R.string.lang_follow_system))
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
            }
        }
        SectionCard(stringResource(R.string.set_sec_engine)) {
            Text(stringResource(R.string.set_max_simultaneous, p.maxSimultaneous))
            Slider(p.maxSimultaneous.toFloat(), { v -> vm.update { it.copy(maxSimultaneous = v.toInt()) } }, valueRange = 1f..10f, steps = 8)
            Text(stringResource(R.string.set_connections, p.maxConnections))
            Slider(p.maxConnections.toFloat(), { v -> vm.update { it.copy(maxConnections = v.toInt()) } }, valueRange = 1f..32f, steps = 30)
            OutlinedTextField(
                speedText, { t -> speedText = t.filter(Char::isDigit).take(7); vm.update { it.copy(speedLimitKbps = speedText.toIntOrNull() ?: 0) } },
                label = { Text(stringResource(R.string.set_speed_limit)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
            )
            SwitchRow(stringResource(R.string.set_auto_retry), p.autoRetry) { v -> vm.update { it.copy(autoRetry = v) } }
            SwitchRow(stringResource(R.string.set_auto_resume), p.autoResume) { v -> vm.update { it.copy(autoResume = v) } }
        }
        SectionCard(stringResource(R.string.set_sec_network)) {
            Text(stringResource(R.string.set_network_mode))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!p.wifiOnly, { vm.update { it.copy(wifiOnly = false) } }, label = { Text(stringResource(R.string.set_net_wifi_cell)) })
                FilterChip(p.wifiOnly, { vm.update { it.copy(wifiOnly = true) } }, label = { Text(stringResource(R.string.set_net_wifi_only)) })
            }
            OutlinedTextField(
                uaText, { uaText = it; vm.update { s -> s.copy(userAgent = it) } },
                label = { Text("User-Agent") }, modifier = Modifier.fillMaxWidth(),
            )
        }
        SectionCard(stringResource(R.string.set_sec_browser_integration)) {
            SwitchRow(stringResource(R.string.set_ext_enable), p.extEnabled) { v -> vm.update { it.copy(extEnabled = v) }; setBrowserIntegration(ctx, v) }
            SwitchRow(stringResource(R.string.set_always_use), p.alwaysUse) { v -> vm.update { it.copy(alwaysUse = v) } }
            SwitchRow(stringResource(R.string.set_ask_before), p.askBefore) { v -> vm.update { it.copy(askBefore = v) } }
            SwitchRow(stringResource(R.string.set_auto_start), p.autoStart) { v -> vm.update { it.copy(autoStart = v) } }
            SwitchRow(stringResource(R.string.set_detect_links), p.detectLinks) { v -> vm.update { it.copy(detectLinks = v) } }
            SwitchRow(stringResource(R.string.set_clipboard), p.clipboardWatch) { v -> vm.update { it.copy(clipboardWatch = v) } }
            Text(
                stringResource(R.string.set_browser_note1),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(R.string.set_browser_note2),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        SectionCard(stringResource(R.string.set_sec_browser)) {
            val ab = vm.adblock
            val abp by ab.prefs.collectAsStateWithLifecycle()
            val abs by ab.stats.collectAsStateWithLifecycle()
            Text(stringResource(if (abp.enabled) R.string.set_adblock_on else R.string.set_adblock_off, abs.requests), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.set_adblock_note), style = MaterialTheme.typography.bodySmall)
            Button({ onOpen("adblock") }) { Text("AdBlock") }
        }
        SectionCard(stringResource(R.string.set_sec_storage)) {
            Text(
                if (p.saveTreeUri.isBlank()) stringResource(R.string.set_folder_default)
                else stringResource(R.string.set_folder_custom, Uri.decode(p.saveTreeUri.substringAfterLast("/tree/"))),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ pickFolder.launch(null) }) { Text(stringResource(R.string.set_pick_folder)) }
                if (p.saveTreeUri.isNotBlank()) OutlinedButton({ vm.update { it.copy(saveTreeUri = "") } }) { Text(stringResource(R.string.set_use_default)) }
            }
            Text(stringResource(R.string.set_folder_note), style = MaterialTheme.typography.bodySmall)
        }
        SectionCard(stringResource(R.string.set_sec_appearance)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("DARK" to R.string.set_theme_dark, "LIGHT" to R.string.set_theme_light, "SYSTEM" to R.string.set_theme_system).forEach { (k, l) ->
                    FilterChip(p.theme == k, { vm.update { it.copy(theme = k) } }, label = { Text(stringResource(l)) })
                }
            }
        }
        SectionCard(stringResource(R.string.set_sec_battery)) {
            Text(stringResource(R.string.set_battery_note), style = MaterialTheme.typography.bodySmall)
            OutlinedButton({ ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) { Text(stringResource(R.string.set_battery_open)) }
        }
        SectionCard(stringResource(R.string.set_sec_backup)) {
            Text(stringResource(R.string.set_backup_note), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ exporter.launch("turboload-backup.json") }) { Text(stringResource(R.string.set_export)) }
                OutlinedButton({ importer.launch(arrayOf("application/json", "*/*")) }) { Text(stringResource(R.string.set_import)) }
            }
        }
        SectionCard(stringResource(R.string.set_sec_updates)) {
            SwitchRow(stringResource(R.string.set_upd_auto), up.auto) { v -> updateSettings { it.copy(auto = v) } }
            SwitchRow(stringResource(R.string.set_upd_startup), up.onStartup) { v -> updateSettings { it.copy(onStartup = v) } }
            SwitchRow(stringResource(R.string.set_upd_notify), up.notify) { v -> updateSettings { it.copy(notify = v) } }
            SwitchRow(stringResource(R.string.set_upd_wifi), up.wifiOnly) { v -> updateSettings { it.copy(wifiOnly = v) } }
            Text(stringResource(R.string.set_upd_interval))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(6 to R.string.set_interval_6h, 12 to R.string.set_interval_12h, 24 to R.string.set_interval_1d, 72 to R.string.set_interval_3d, 168 to R.string.set_interval_7d).forEach { (h, l) ->
                    FilterChip(up.intervalHours == h, { updateSettings { it.copy(intervalHours = h) } }, label = { Text(stringResource(l)) })
                }
            }
            Button({ checkNow() }, enabled = upState !is UpdateState.Checking) {
                Text(stringResource(if (upState is UpdateState.Checking) R.string.set_upd_checking else R.string.set_upd_check))
            }
            Text(stringResource(R.string.set_upd_note), style = MaterialTheme.typography.bodySmall)
        }
        SectionCard(stringResource(R.string.set_sec_about)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TurboLogo(56.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("TurboLoad", style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.intro_tagline), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.set_version, version), style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(stringResource(R.string.set_about_desc))
            Text(stringResource(R.string.set_about_slogan), color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.titleMedium)
            Text("© TurboLoad Team", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ checkNow() }, enabled = upState !is UpdateState.Checking) { Text(stringResource(R.string.set_upd_check)) }
                OutlinedButton({ onOpen("history") }) { Text(stringResource(R.string.set_upd_history)) }
            }
        }
    }
}
