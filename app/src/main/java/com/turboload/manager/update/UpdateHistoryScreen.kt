package com.turboload.manager.update

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.R
import com.turboload.manager.ui.SectionCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateHistoryScreen(u: UpdateChecker, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val latest by u.latest.collectAsStateWithLifecycle()
    var releases by remember { mutableStateOf<List<UpdateInfo>?>(null) }
    var error by remember { mutableStateOf<Pair<Int, List<Any>>?>(null) }
    LaunchedEffect(Unit) {
        try { releases = u.repo.history().also { r -> if (u.latest.value == null) u.latest.value = r.firstOrNull { parseSemver(it.tag) != null } } }
        catch (e: UpdateException) { error = e.res to e.args.toList() }
        catch (e: Exception) { error = R.string.upd_err_load_releases to emptyList() }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.upd_history_title)) }, navigationIcon = {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.upd_back)) }
        })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard(stringResource(R.string.upd_versions)) {
                    Text(stringResource(R.string.upd_installed_version, u.installed))
                    Text(stringResource(R.string.upd_latest_version, latest?.tag ?: "—"))
                }
            }
            error?.let { e -> item { Text(stringResource(e.first, *e.second.toTypedArray()), color = MaterialTheme.colorScheme.error) } }
            if (releases == null && error == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            items(releases.orEmpty()) { r ->
                var open by remember { mutableStateOf(false) }
                SectionCard(if (r.tag.removePrefix("v") == u.installed) stringResource(R.string.upd_release_installed, r.name) else r.name) {
                    Text("${r.tag}  •  ${r.date}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        plainNotes(r.notes).ifBlank { stringResource(R.string.upd_no_notes) }, style = MaterialTheme.typography.bodySmall,
                        maxLines = if (open) Int.MAX_VALUE else 5, modifier = Modifier.clickable { open = !open },
                    )
                    TextButton({ openRelease(ctx, r.pageUrl) }) { Text(stringResource(R.string.upd_open_release)) }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
