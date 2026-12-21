package com.turboload.manager.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.R
import com.turboload.manager.adblock.*
import com.turboload.manager.domain.formatBytes
import com.turboload.manager.i18n.Lang
import java.text.DateFormat
import java.util.Date

@Composable
private fun Toggle(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); Switch(checked, onChange, enabled = enabled)
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier, accent: Color = MaterialTheme.colorScheme.primary) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, color = accent, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun n(v: Long) = "%,d".format(v)
@Composable
private fun whenStr(ms: Long) = if (ms <= 0) stringResource(R.string.adblock_never) else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdBlockScreen(ab: AdBlock, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val titles = listOf(stringResource(R.string.adblock_tab_dashboard), stringResource(R.string.adblock_tab_protection), stringResource(R.string.adblock_tab_filters), stringResource(R.string.adblock_tab_rules), stringResource(R.string.adblock_tab_sites))
    Scaffold(topBar = {
        TopAppBar(title = { Text("AdBlock") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.adblock_back)) } })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            ScrollableTabRow(tab, edgePadding = 8.dp) { titles.forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) } }
            when (tab) {
                0 -> DashboardTab(ab)
                1 -> ProtectionTab(ab)
                2 -> FiltersTab(ab)
                3 -> RulesTab(ab)
                else -> SitesTab(ab)
            }
        }
    }
}

@Composable
private fun DashboardTab(ab: AdBlock) {
    val p by ab.prefs.collectAsStateWithLifecycle()
    val s by ab.stats.collectAsStateWithLifecycle()
    val protectedSites by ab.protectedSites.collectAsStateWithLifecycle()
    val building by ab.building.collectAsStateWithLifecycle()
    val lists by ab.lists.lists.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.adblock_status), style = MaterialTheme.typography.bodySmall)
                    Text(
                        if (p.enabled) stringResource(R.string.adblock_on) else stringResource(R.string.adblock_off), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                        color = if (p.enabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    )
                    Text(
                        if (building || !ab.ready) stringResource(R.string.adblock_loading_filters) else stringResource(R.string.adblock_rules_active, n(lists.filter { it.enabled }.sumOf { it.rules }.toLong()), stringResource(p.level.labelRes)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(p.enabled, { v -> ab.update { it.copy(enabled = v) } })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(stringResource(R.string.adblock_stat_ads), n(s.ads), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
            Stat(stringResource(R.string.adblock_stat_trackers), n(s.trackers), Modifier.weight(1f), MaterialTheme.colorScheme.secondary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(stringResource(R.string.adblock_stat_requests), n(s.requests), Modifier.weight(1f))
            Stat(stringResource(R.string.adblock_stat_saving), formatBytes(s.bytes), Modifier.weight(1f), MaterialTheme.colorScheme.secondary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(stringResource(R.string.adblock_stat_sites), n(protectedSites.toLong()), Modifier.weight(1f))
            Stat(stringResource(R.string.adblock_stat_popups), n(s.popups), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(stringResource(R.string.adblock_stat_redirects), n(s.redirects), Modifier.weight(1f))
            Stat(stringResource(R.string.adblock_stat_malicious), n(s.malware), Modifier.weight(1f), MaterialTheme.colorScheme.error)
        }
        Text(
            stringResource(R.string.adblock_stats_note),
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton({ ab.resetStats() }) { Text(stringResource(R.string.adblock_reset_stats)) }
    }
}

@Composable
private fun ProtectionTab(ab: AdBlock) {
    val p by ab.prefs.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(stringResource(R.string.adblock_protection_level)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Level.entries.forEach { l -> FilterChip(p.level == l, { ab.setLevel(l) }, label = { Text(stringResource(l.labelRes)) }) }
            }
            Text(
                when (p.level) {
                    Level.EASY -> stringResource(R.string.adblock_level_easy_desc)
                    Level.BALANCED -> stringResource(R.string.adblock_level_balanced_desc)
                    Level.STRICT -> stringResource(R.string.adblock_level_strict_desc)
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
        SectionCard("AdBlock") {
            Toggle(stringResource(R.string.adblock_enable), p.enabled) { v -> ab.update { it.copy(enabled = v) } }
            Toggle(stringResource(R.string.adblock_block_ads), p.ads) { v -> ab.update { it.copy(ads = v) } }
            Toggle(stringResource(R.string.adblock_block_trackers), p.trackers) { v -> ab.update { it.copy(trackers = v) } }
            Toggle(stringResource(R.string.adblock_block_popups), p.popups) { v -> ab.update { it.copy(popups = v) } }
            Toggle(stringResource(R.string.adblock_block_redirects), p.redirects) { v -> ab.update { it.copy(redirects = v) } }
            Toggle(stringResource(R.string.adblock_cosmetic_filtering), p.cosmetic) { v -> ab.update { it.copy(cosmetic = v) } }
            Toggle(stringResource(R.string.adblock_malicious_protection), p.malicious) { v -> ab.update { it.copy(malicious = v) } }
            Toggle(stringResource(R.string.adblock_auto_update), p.autoUpdate) { v -> ab.update { it.copy(autoUpdate = v) } }
            Text(stringResource(R.string.adblock_presets_note), style = MaterialTheme.typography.bodySmall)
        }
        SectionCard(stringResource(R.string.adblock_limits_title)) {
            Text(
                stringResource(R.string.adblock_limits_body),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun FiltersTab(ab: AdBlock) {
    val ctx = LocalContext.current
    val lists by ab.lists.lists.collectAsStateWithLifecycle()
    val updating by ab.lists.updating.collectAsStateWithLifecycle()
    var addUrl by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) ab.importList(uri, uri.lastPathSegment?.substringAfterLast('/').orEmpty()) { ok -> toast(ctx, Lang.ctx(ctx).getString(if (ok) R.string.adblock_toast_list_imported else R.string.adblock_toast_list_invalid)) }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ ab.updateAll() }, enabled = updating.isEmpty()) { Text(stringResource(if (updating.isEmpty()) R.string.adblock_update_all else R.string.adblock_updating)) }
                OutlinedButton({ addUrl = true }) { Text(stringResource(R.string.adblock_add_url)) }
                OutlinedButton({ picker.launch(arrayOf("text/*", "*/*")) }) { Text(stringResource(R.string.adblock_import)) }
            }
        }
        items(lists, key = { it.id }) { m ->
            SectionCard(m.name) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.adblock_kind_rules, stringResource(kindLabel(m.kind)), if (m.rules > 0) stringResource(R.string.adblock_rules_count, n(m.rules.toLong())) else stringResource(R.string.adblock_no_rules_loaded)),
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                    )
                    Switch(m.enabled, { v -> ab.setListEnabled(m.id, v) })
                }
                Text(stringResource(R.string.adblock_version_line, m.version.ifBlank { "—" }, whenStr(m.updated)), style = MaterialTheme.typography.bodySmall)
                m.error?.let { Text(stringResource(R.string.adblock_error_line, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (m.url != null) OutlinedButton({ ab.updateOne(m.id) }, enabled = m.id !in updating) {
                        if (m.id in updating) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.Refresh, null)
                        Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.adblock_update))
                    }
                    if (!m.builtin) OutlinedButton({ ab.removeList(m.id) }) { Icon(Icons.Rounded.Delete, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.adblock_remove)) }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (addUrl) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addUrl = false },
            title = { Text(stringResource(R.string.adblock_url_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.adblock_name_optional)) }, singleLine = true)
                    OutlinedTextField(url, { url = it }, label = { Text(stringResource(R.string.adblock_url_label)) }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton({ if (ab.addListUrl(name, url)) addUrl = false else toast(ctx, Lang.ctx(ctx).getString(R.string.adblock_toast_use_https)) }) { Text(stringResource(R.string.adblock_add)) }
            },
            dismissButton = { TextButton({ addUrl = false }) { Text(stringResource(R.string.adblock_cancel)) } },
        )
    }
}

private enum class RuleType(@StringRes val labelRes: Int) { BLOCK(R.string.adblock_type_block), ALLOW(R.string.adblock_type_allow), PATTERN(R.string.adblock_type_pattern) }

private fun kindLabel(k: Kind) = when (k) {
    Kind.AD -> R.string.adblock_kind_ad
    Kind.TRACKER -> R.string.adblock_kind_tracker
    Kind.MALWARE -> R.string.adblock_kind_malware
    Kind.CUSTOM -> R.string.adblock_kind_custom
}

@Composable
private fun RulesTab(ab: AdBlock) {
    val ctx = LocalContext.current
    val rules by ab.user.collectAsStateWithLifecycle()
    var type by remember { mutableStateOf(RuleType.BLOCK) }
    var input by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Int?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        if (uri != null) toast(ctx, if (runCatching { ctx.contentResolver.openOutputStream(uri, "w")!!.use { it.write(ab.exportRules().toByteArray()) } }.isSuccess) Lang.ctx(ctx).getString(R.string.adblock_toast_exported) else Lang.ctx(ctx).getString(R.string.adblock_toast_export_failed))
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
            .onSuccess { toast(ctx, Lang.ctx(ctx).getString(R.string.adblock_toast_rules_imported, ab.importRules(it))) }.onFailure { toast(ctx, Lang.ctx(ctx).getString(R.string.adblock_toast_import_failed)) }
    }
    fun line(t: RuleType, s: String): String? {
        val x = s.trim()
        if (x.isEmpty()) return null
        return when (t) {
            RuleType.BLOCK -> ab.normHost(x).takeIf { it.contains('.') }?.let { "||$it^" }
            RuleType.ALLOW -> ab.normHost(x).takeIf { it.contains('.') }?.let { "@@||$it^" }
            RuleType.PATTERN -> x
        }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RuleType.entries.forEach { t -> FilterChip(type == t, { type = t }, label = { Text(stringResource(t.labelRes)) }) }
            }
            OutlinedTextField(
                input, { input = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(if (type == RuleType.PATTERN) R.string.adblock_hint_pattern else R.string.adblock_hint_domain)) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({
                    val l = line(type, input)
                    if (l == null) toast(ctx, Lang.ctx(ctx).getString(if (type == RuleType.PATTERN) R.string.adblock_toast_enter_pattern else R.string.adblock_toast_enter_domain)) else { ab.addRule(l); input = "" }
                }) { Text(stringResource(R.string.adblock_add_rule)) }
                OutlinedButton({ importer.launch(arrayOf("text/*", "*/*")) }) { Text(stringResource(R.string.adblock_import)) }
                OutlinedButton({ exporter.launch("turboload-adblock-rules.txt") }, enabled = rules.isNotEmpty()) { Text(stringResource(R.string.adblock_export)) }
            }
            if (rules.isEmpty()) Text(stringResource(R.string.adblock_no_custom_rules), style = MaterialTheme.typography.bodySmall)
        }
        itemsIndexed(rules) { i, r ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(r, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(if (r.startsWith("@@")) R.string.adblock_rule_allow else R.string.adblock_rule_block), style = MaterialTheme.typography.labelSmall,
                            color = if (r.startsWith("@@")) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton({ editing = i }) { Icon(Icons.Rounded.Edit, stringResource(R.string.adblock_edit)) }
                    IconButton({ ab.removeRule(i) }) { Icon(Icons.Rounded.Delete, stringResource(R.string.adblock_delete)) }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    editing?.let { idx ->
        var text by remember(idx) { mutableStateOf(rules.getOrElse(idx) { "" }) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.adblock_edit_rule)) },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton({ ab.editRule(idx, text); editing = null }) { Text(stringResource(R.string.adblock_save)) } },
            dismissButton = { TextButton({ editing = null }) { Text(stringResource(R.string.adblock_cancel)) } },
        )
    }
}

@Composable
private fun SitesTab(ab: AdBlock) {
    val sites by ab.sites.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.adblock_sites_intro), style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), singleLine = true, label = { Text("example.com") })
                Button({
                    val h = ab.normHost(input)
                    if (!h.contains('.')) toast(ctx, Lang.ctx(ctx).getString(R.string.adblock_toast_enter_site)) else { ab.setSite(h) { it.copy(enabled = false) }; input = "" }
                }) { Text(stringResource(R.string.adblock_add)) }
            }
        }
        items(sites.entries.sortedBy { it.key }, key = { it.key }) { (host, r) ->
            val paused = r.until > System.currentTimeMillis()
            SectionCard(host) {
                Text(
                    when { !r.enabled -> stringResource(R.string.adblock_site_off); paused -> stringResource(R.string.adblock_paused_until, whenStr(r.until)); else -> stringResource(R.string.adblock_site_on) },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (r.enabled && !paused) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Toggle("AdBlock", r.enabled && !paused) { v -> ab.setSite(host) { it.copy(enabled = v, until = 0) } }
                Toggle(stringResource(R.string.adblock_cosmetic_filtering), r.cosmetic) { v -> ab.setSite(host) { it.copy(cosmetic = v) } }
                Toggle(stringResource(R.string.adblock_allow_popups), r.allowPopups) { v -> ab.setSite(host) { it.copy(allowPopups = v) } }
                OutlinedButton({ ab.removeSite(host) }) { Icon(Icons.Rounded.Delete, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.adblock_remove_site)) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Lembar di browser: kontrol cepat untuk situs yang sedang dibuka. */
@Composable
fun ShieldSheet(b: BrowserHolder, ab: AdBlock, onOpenSettings: () -> Unit, onClose: () -> Unit) {
    val p by ab.prefs.collectAsStateWithLifecycle()
    val sites by ab.sites.collectAsStateWithLifecycle()
    val host = b.host.removePrefix("www.")
    val rule = remember(sites, host) { ab.ruleFor(host) }
    val paused = (rule?.until ?: 0) > System.currentTimeMillis()
    val active = p.enabled && ab.activeFor(host)
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (host.isBlank()) "AdBlock" else stringResource(R.string.adblock_shield_title, host), style = MaterialTheme.typography.titleMedium)
        Text(
            when {
                !p.enabled -> stringResource(R.string.adblock_off_global)
                active -> stringResource(R.string.adblock_protection_on)
                paused -> stringResource(R.string.adblock_paused_until, whenStr(rule?.until ?: 0))
                else -> stringResource(R.string.adblock_site_off)
            },
            color = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
        )
        Text(stringResource(R.string.adblock_page_counts, b.pageAds, b.pageTrackers, b.pagePopups), style = MaterialTheme.typography.bodySmall)
        if (host.isNotBlank()) {
            Toggle(stringResource(R.string.adblock_toggle_this_site), active, enabled = p.enabled) { v ->
                ab.setSite(host) { it.copy(enabled = v, until = 0) }
            }
            Toggle(stringResource(R.string.adblock_cosmetic_filtering), rule?.cosmetic ?: true, enabled = p.enabled) { v -> ab.setSite(host) { it.copy(cosmetic = v) } }
            Toggle(stringResource(R.string.adblock_allow_popups), rule?.allowPopups ?: false, enabled = p.enabled) { v -> ab.setSite(host) { it.copy(allowPopups = v) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (active) OutlinedButton({ ab.setSite(host) { it.copy(until = System.currentTimeMillis() + 3_600_000L) } }) { Text(stringResource(R.string.adblock_pause_hour)) }
                else if (p.enabled) OutlinedButton({ ab.setSite(host) { it.copy(enabled = true, until = 0) } }) { Text(stringResource(R.string.adblock_restore)) }
                Button({ b.webView.reload(); onClose() }) { Text(stringResource(R.string.adblock_reload)) }
            }
        }
        TextButton(onOpenSettings) { Text(stringResource(R.string.adblock_settings_dashboard)) }
    }
}
