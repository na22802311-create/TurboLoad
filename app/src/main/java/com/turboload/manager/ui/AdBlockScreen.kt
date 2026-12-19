package com.turboload.manager.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.adblock.*
import com.turboload.manager.domain.formatBytes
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
private fun whenStr(ms: Long) = if (ms <= 0) "never" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdBlockScreen(ab: AdBlock, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val titles = listOf("Dashboard", "Protection", "Filters", "My rules", "Websites")
    Scaffold(topBar = {
        TopAppBar(title = { Text("AdBlock") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } })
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
                    Text("AdBlock Status", style = MaterialTheme.typography.bodySmall)
                    Text(
                        if (p.enabled) "ON" else "OFF", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                        color = if (p.enabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    )
                    Text(
                        if (building || !ab.ready) "Loading filters…" else "${n(lists.filter { it.enabled }.sumOf { it.rules }.toLong())} rules active • ${p.level.name.lowercase().replaceFirstChar { it.uppercase() }}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(p.enabled, { v -> ab.update { it.copy(enabled = v) } })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Ads Blocked", n(s.ads), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
            Stat("Trackers Blocked", n(s.trackers), Modifier.weight(1f), MaterialTheme.colorScheme.secondary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Requests Blocked", n(s.requests), Modifier.weight(1f))
            Stat("Data Saving (estimate)", formatBytes(s.bytes), Modifier.weight(1f), MaterialTheme.colorScheme.secondary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Protected Websites (this session)", n(protectedSites.toLong()), Modifier.weight(1f))
            Stat("Pop-ups Blocked", n(s.popups), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Redirects Blocked", n(s.redirects), Modifier.weight(1f))
            Stat("Malicious Blocked", n(s.malware), Modifier.weight(1f), MaterialTheme.colorScheme.error)
        }
        Text(
            "Numbers count real blocks inside TurboLoad's browser. Data saving is an estimate from typical sizes per resource type. " +
                "Protected Websites counts sites where something was blocked during this session only; no browsing history is stored.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton({ ab.resetStats() }) { Text("Reset statistics") }
    }
}

@Composable
private fun ProtectionTab(ab: AdBlock) {
    val p by ab.prefs.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Protection level") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Level.entries.forEach { l -> FilterChip(p.level == l, { ab.setLevel(l) }, label = { Text(l.name.lowercase().replaceFirstChar { it.uppercase() }) }) }
            }
            Text(
                when (p.level) {
                    Level.EASY -> "Ads and malicious domains only, pop-ups without a tap. No cosmetic filtering, no tracker blocking. Fewest broken sites."
                    Level.BALANCED -> "Ads, trackers, malicious domains, pop-ups, ad redirects and cosmetic filtering. Recommended."
                    Level.STRICT -> "Everything in Balanced, plus: scripted cross-site redirects and cross-site pop-ups are blocked, more cosmetic rules, floating ad removal. Some sites may break."
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
        SectionCard("AdBlock") {
            Toggle("Enable AdBlock", p.enabled) { v -> ab.update { it.copy(enabled = v) } }
            Toggle("Block Advertisements", p.ads) { v -> ab.update { it.copy(ads = v) } }
            Toggle("Block Trackers", p.trackers) { v -> ab.update { it.copy(trackers = v) } }
            Toggle("Block Pop-ups", p.popups) { v -> ab.update { it.copy(popups = v) } }
            Toggle("Block Redirects", p.redirects) { v -> ab.update { it.copy(redirects = v) } }
            Toggle("Cosmetic Filtering", p.cosmetic) { v -> ab.update { it.copy(cosmetic = v) } }
            Toggle("Malicious Domain Protection", p.malicious) { v -> ab.update { it.copy(malicious = v) } }
            Toggle("Automatic Filter Updates", p.autoUpdate) { v -> ab.update { it.copy(autoUpdate = v) } }
            Text("Choosing a level resets these switches to that level's preset; you can change them afterwards.", style = MaterialTheme.typography.bodySmall)
        }
        SectionCard("What this can and cannot do") {
            Text(
                "Works only in TurboLoad's browser: requests are checked locally in the WebView. No VPN, no HTTPS interception, no Accessibility Service, nothing is sent anywhere. " +
                    "Third-party cookies are refused while Block Trackers is on.\n\n" +
                    "Filter syntax: network rules (||domain^, wildcards, \$third-party, \$domain=, resource types), hosts files, and basic element hiding (##selector, #@#). " +
                    "Not supported and skipped: regex rules, \$csp/\$redirect/\$removeparam/\$popup, scriptlets (+js), extended selectors (:has-text, :xpath). " +
                    "Pop-ups that pass the check open in the current tab.",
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
        if (uri != null) ab.importList(uri, uri.lastPathSegment?.substringAfterLast('/').orEmpty()) { ok -> toast(ctx, if (ok) "List imported" else "Not a valid filter list") }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ ab.updateAll() }, enabled = updating.isEmpty()) { Text(if (updating.isEmpty()) "Update all" else "Updating…") }
                OutlinedButton({ addUrl = true }) { Text("Add URL") }
                OutlinedButton({ picker.launch(arrayOf("text/*", "*/*")) }) { Text("Import") }
            }
        }
        items(lists, key = { it.id }) { m ->
            SectionCard(m.name) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${m.kind.name.lowercase().replaceFirstChar { it.uppercase() }} • ${if (m.rules > 0) "${n(m.rules.toLong())} rules" else "no rules loaded"}",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                    )
                    Switch(m.enabled, { v -> ab.setListEnabled(m.id, v) })
                }
                Text("Version: ${m.version.ifBlank { "—" }}  •  Last updated: ${whenStr(m.updated)}", style = MaterialTheme.typography.bodySmall)
                m.error?.let { Text("Error: $it (previous copy kept)", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (m.url != null) OutlinedButton({ ab.updateOne(m.id) }, enabled = m.id !in updating) {
                        if (m.id in updating) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.Refresh, null)
                        Spacer(Modifier.width(6.dp)); Text("Update")
                    }
                    if (!m.builtin) OutlinedButton({ ab.removeList(m.id) }) { Icon(Icons.Rounded.Delete, null); Spacer(Modifier.width(6.dp)); Text("Remove") }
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
            title = { Text("Custom filter URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name (optional)") }, singleLine = true)
                    OutlinedTextField(url, { url = it }, label = { Text("https:// address of a filter list") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton({ if (ab.addListUrl(name, url)) addUrl = false else toast(ctx, "Use an https:// address") }) { Text("Add") }
            },
            dismissButton = { TextButton({ addUrl = false }) { Text("Cancel") } },
        )
    }
}

private enum class RuleType(val label: String) { BLOCK("Block domain"), ALLOW("Allow domain"), PATTERN("URL pattern") }

@Composable
private fun RulesTab(ab: AdBlock) {
    val ctx = LocalContext.current
    val rules by ab.user.collectAsStateWithLifecycle()
    var type by remember { mutableStateOf(RuleType.BLOCK) }
    var input by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Int?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        if (uri != null) toast(ctx, if (runCatching { ctx.contentResolver.openOutputStream(uri, "w")!!.use { it.write(ab.exportRules().toByteArray()) } }.isSuccess) "Exported" else "Export failed")
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
            .onSuccess { toast(ctx, "${ab.importRules(it)} rules imported") }.onFailure { toast(ctx, "Import failed") }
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
                RuleType.entries.forEach { t -> FilterChip(type == t, { type = t }, label = { Text(t.label) }) }
            }
            OutlinedTextField(
                input, { input = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(if (type == RuleType.PATTERN) "Pattern, e.g. /banners/*.gif" else "Domain, e.g. ads.example.com") },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({
                    val l = line(type, input)
                    if (l == null) toast(ctx, "Enter a valid ${if (type == RuleType.PATTERN) "pattern" else "domain"}") else { ab.addRule(l); input = "" }
                }) { Text("Add rule") }
                OutlinedButton({ importer.launch(arrayOf("text/*", "*/*")) }) { Text("Import") }
                OutlinedButton({ exporter.launch("turboload-adblock-rules.txt") }, enabled = rules.isNotEmpty()) { Text("Export") }
            }
            if (rules.isEmpty()) Text("No custom rules yet. Block rules always apply, even if Block Advertisements is off.", style = MaterialTheme.typography.bodySmall)
        }
        itemsIndexed(rules) { i, r ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(r, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (r.startsWith("@@")) "Allow" else "Block", style = MaterialTheme.typography.labelSmall,
                            color = if (r.startsWith("@@")) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton({ editing = i }) { Icon(Icons.Rounded.Edit, "Edit") }
                    IconButton({ ab.removeRule(i) }) { Icon(Icons.Rounded.Delete, "Delete") }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    editing?.let { idx ->
        var text by remember(idx) { mutableStateOf(rules.getOrElse(idx) { "" }) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit rule") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton({ ab.editRule(idx, text); editing = null }) { Text("Save") } },
            dismissButton = { TextButton({ editing = null }) { Text("Cancel") } },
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
            Text("Websites with their own AdBlock settings. Add a site to turn AdBlock off for it (whitelist) or tune it. A site also covers its subdomains.", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), singleLine = true, label = { Text("example.com") })
                Button({
                    val h = ab.normHost(input)
                    if (!h.contains('.')) toast(ctx, "Enter a valid website") else { ab.setSite(h) { it.copy(enabled = false) }; input = "" }
                }) { Text("Add") }
            }
        }
        items(sites.entries.sortedBy { it.key }, key = { it.key }) { (host, r) ->
            val paused = r.until > System.currentTimeMillis()
            SectionCard(host) {
                Text(
                    when { !r.enabled -> "AdBlock is OFF for this site"; paused -> "Paused until ${whenStr(r.until)}"; else -> "AdBlock is ON for this site" },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (r.enabled && !paused) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Toggle("AdBlock", r.enabled && !paused) { v -> ab.setSite(host) { it.copy(enabled = v, until = 0) } }
                Toggle("Cosmetic filtering", r.cosmetic) { v -> ab.setSite(host) { it.copy(cosmetic = v) } }
                Toggle("Allow pop-ups", r.allowPopups) { v -> ab.setSite(host) { it.copy(allowPopups = v) } }
                OutlinedButton({ ab.removeSite(host) }) { Icon(Icons.Rounded.Delete, null); Spacer(Modifier.width(6.dp)); Text("Remove website") }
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
        Text(if (host.isBlank()) "AdBlock" else "AdBlock on $host", style = MaterialTheme.typography.titleMedium)
        Text(
            when {
                !p.enabled -> "AdBlock is OFF globally"
                active -> "Protection is ON"
                paused -> "Paused until ${whenStr(rule?.until ?: 0)}"
                else -> "AdBlock is OFF for this site"
            },
            color = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
        )
        Text("This page: ${b.pageAds} ads, ${b.pageTrackers} trackers, ${b.pagePopups} pop-ups blocked", style = MaterialTheme.typography.bodySmall)
        if (host.isNotBlank()) {
            Toggle("AdBlock on this site", active, enabled = p.enabled) { v ->
                ab.setSite(host) { it.copy(enabled = v, until = 0) }
            }
            Toggle("Cosmetic filtering", rule?.cosmetic ?: true, enabled = p.enabled) { v -> ab.setSite(host) { it.copy(cosmetic = v) } }
            Toggle("Allow pop-ups", rule?.allowPopups ?: false, enabled = p.enabled) { v -> ab.setSite(host) { it.copy(allowPopups = v) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (active) OutlinedButton({ ab.setSite(host) { it.copy(until = System.currentTimeMillis() + 3_600_000L) } }) { Text("Pause 1 hour") }
                else if (p.enabled) OutlinedButton({ ab.setSite(host) { it.copy(enabled = true, until = 0) } }) { Text("Restore blocking") }
                Button({ b.webView.reload(); onClose() }) { Text("Reload") }
            }
        }
        TextButton(onOpenSettings) { Text("AdBlock settings & dashboard") }
    }
}
