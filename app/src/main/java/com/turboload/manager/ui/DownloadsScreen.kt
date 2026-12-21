package com.turboload.manager.ui

import androidx.annotation.StringRes
import com.turboload.manager.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.data.Status
import com.turboload.manager.domain.*
import java.text.DateFormat
import java.util.Date

@Composable
fun DownloadCard(u: DownloadUi, vm: MainViewModel) {
    val d = u.d
    val ctx = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var alsoFile by remember { mutableStateOf(false) }
    val refresh by vm.refresh.collectAsStateWithLifecycle()
    val refreshing = refresh?.takeIf { it.id == d.id }
    val cs = MaterialTheme.colorScheme
    val statusColor = when (d.status) {
        Status.COMPLETED -> cs.secondary
        Status.FAILED, Status.CANCELED -> cs.error
        else -> cs.primary
    }

    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = cs.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(categoryIcon(Category.parse(d.category)), null, tint = cs.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    val sched = if (d.scheduledAt > System.currentTimeMillis() && d.status != Status.COMPLETED)
                        stringResource(R.string.dl_scheduled, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(d.scheduledAt))) else ""
                    Text(stringResource(statusRes(d.status)) + sched, style = MaterialTheme.typography.bodySmall, color = statusColor)
                }
            }
            if (d.status == Status.COMPLETED) {
                Text(formatBytes(d.totalBytes), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            } else {
                if (u.total > 0) LinearProgressIndicator(progress = { u.progress }, Modifier.fillMaxWidth(), color = cs.secondary)
                else if (d.status == Status.DOWNLOADING) LinearProgressIndicator(Modifier.fillMaxWidth())
                val pct = if (u.total > 0) " • ${(u.progress * 100).toInt()}%" else ""
                Text("${formatBytes(u.downloaded)} / ${formatBytes(u.total)}$pct", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                if (d.status == Status.DOWNLOADING && u.speed > 0)
                    Text(stringResource(R.string.dl_speed_line, formatSpeed(u.speed), formatEta(ctx, u.etaSeconds), if (d.resumable) stringResource(R.string.dl_connections, d.connections) else stringResource(R.string.dl_one_connection)),
                        style = MaterialTheme.typography.bodySmall, color = cs.secondary)
            }
            d.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.error) }
            refreshing?.let {
                Text(
                    stringResource(R.string.rl_card_status, phaseText(it)),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (it.phase == RefreshPhase.MISMATCH || it.phase == RefreshPhase.FAILED) cs.error else cs.secondary,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when (d.status) {
                    Status.DOWNLOADING, Status.QUEUED, Status.WAITING_NETWORK -> {
                        IconButton({ vm.pause(d.id) }) { Icon(Icons.Rounded.Pause, stringResource(R.string.dl_pause)) }
                        IconButton({ vm.cancel(d.id) }) { Icon(Icons.Rounded.Close, stringResource(R.string.dl_stop)) }
                    }
                    Status.PAUSED -> {
                        IconButton({ vm.resume(d.id) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.dl_resume)) }
                        IconButton({ vm.cancel(d.id) }) { Icon(Icons.Rounded.Close, stringResource(R.string.dl_stop)) }
                        RefreshLinkButton { vm.startRefresh(d.id) }
                    }
                    Status.FAILED, Status.CANCELED -> {
                        IconButton({ vm.resume(d.id) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.dl_retry)) }
                        IconButton({ vm.restart(d.id) }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.dl_restart)) }
                        // Dibatalkan menghapus .part dan segmen, jadi tidak ada progres yang bisa dilanjutkan dengan link baru.
                        if (d.status == Status.FAILED) RefreshLinkButton { vm.startRefresh(d.id) }
                    }
                    Status.COMPLETED -> {
                        IconButton({ d.filePath?.let { openWithGuard(ctx, d.category, it, d.mimeType) } }) { Icon(Icons.Rounded.OpenInNew, stringResource(R.string.dl_open)) }
                        IconButton({ vm.restart(d.id) }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.dl_redownload)) }
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton({ confirmDelete = true }) { Icon(Icons.Rounded.Delete, stringResource(R.string.dl_delete)) }
            }
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.dl_delete_title)) },
        text = {
            Column {
                Text(d.fileName)
                if (d.status == Status.COMPLETED) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(alsoFile, { alsoFile = it }); Text(stringResource(R.string.dl_delete_file))
                }
            }
        },
        confirmButton = { TextButton({ vm.delete(d.id, alsoFile && d.status == Status.COMPLETED); confirmDelete = false }) { Text(stringResource(R.string.dl_delete)) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text(stringResource(R.string.dl_cancel)) } },
    )
}

private var apkPending by mutableStateOf<Pair<String, String?>?>(null)

/** APK tidak pernah dibuka otomatis; pengguna harus mengonfirmasi dulu. */
fun openWithGuard(ctx: android.content.Context, category: String, path: String, mime: String?) {
    if (category == Category.APK.name) apkPending = path to mime else openFile(ctx, path, mime)
}

@Composable
fun ApkGuardDialog() {
    val ctx = LocalContext.current
    apkPending?.let { (path, mime) ->
        AlertDialog(
            onDismissRequest = { apkPending = null },
            title = { Text(stringResource(R.string.dl_apk_title)) },
            text = { Text(stringResource(R.string.dl_apk_body)) },
            confirmButton = { TextButton({ apkPending = null; openFile(ctx, path, mime) }) { Text(stringResource(R.string.dl_continue)) } },
            dismissButton = { TextButton({ apkPending = null }) { Text(stringResource(R.string.dl_cancel)) } },
        )
    }
}

private enum class Filter(@StringRes val labelRes: Int) { ALL(R.string.dl_filter_all), ACTIVE(R.string.dl_filter_active), PAUSED(R.string.dl_filter_paused), DONE(R.string.dl_filter_done), FAILED(R.string.dl_filter_failed) }

@Composable
fun DownloadsScreen(vm: MainViewModel, onAdd: () -> Unit) {
    val list by vm.downloads.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(Filter.ALL) }
    val shown = list.filter {
        when (filter) {
            Filter.ALL -> true
            Filter.ACTIVE -> it.d.status in setOf(Status.DOWNLOADING, Status.QUEUED, Status.WAITING_NETWORK)
            Filter.PAUSED -> it.d.status == Status.PAUSED
            Filter.DONE -> it.d.status == Status.COMPLETED
            Filter.FAILED -> it.d.status in setOf(Status.FAILED, Status.CANCELED)
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Filter.values().forEach { f -> FilterChip(filter == f, { filter = f }, label = { Text(stringResource(f.labelRes)) }) }
            }
            if (shown.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.dl_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else LazyColumn(
                state = rememberLazyListState(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { items(shown, key = { it.d.id }) { DownloadCard(it, vm) } }
        }
        FloatingActionButton(onClick = onAdd, Modifier.align(Alignment.BottomEnd).padding(20.dp), containerColor = MaterialTheme.colorScheme.secondary) {
            Icon(Icons.Rounded.Add, stringResource(R.string.dl_add_download))
        }
    }
    ApkGuardDialog()
}
