package com.turboload.manager.update

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.R
import com.turboload.manager.domain.formatBytes

fun openRelease(ctx: android.content.Context, url: String) {
    if (url.startsWith(RELEASE_PAGE_PREFIX)) ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun UpdateDialog(u: UpdateChecker) {
    val show by u.dialog.collectAsStateWithLifecycle()
    val st by u.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    if (!show) return
    val close = { u.dialog.value = false }

    when (val s = st) {
        is UpdateState.Available -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.upd_title_available)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.upd_current_version, u.installed))
                    Text(stringResource(R.string.upd_latest_version, s.info.tag))
                    Text(stringResource(R.string.upd_file_size, formatBytes(s.info.apkSize)))
                    Text(stringResource(R.string.upd_release_date, s.info.date))
                    Text(stringResource(R.string.upd_whats_new), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                    Text(plainNotes(s.info.notes).ifBlank { stringResource(R.string.upd_no_notes) }, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton({ u.download(s.info) }) { Text(stringResource(R.string.upd_update_now)) } },
            dismissButton = {
                Row {
                    TextButton(close) { Text(stringResource(R.string.upd_later)) }
                    TextButton({ openRelease(ctx, s.info.pageUrl) }) { Text(stringResource(R.string.upd_view_changelog)) }
                }
            },
        )
        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.upd_downloading, s.info.tag)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.total > 0) LinearProgressIndicator({ (s.done.toFloat() / s.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("${formatBytes(s.done)} / ${formatBytes(s.total)}", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ u.cancel() }) { Text(stringResource(R.string.upd_cancel)) } },
        )
        is UpdateState.Verifying -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.upd_verifying_title)) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp)); Text(stringResource(R.string.upd_verifying_msg))
                }
            },
            confirmButton = {},
        )
        is UpdateState.Ready -> {
            LaunchedEffect(s) { u.install(s.info, s.file) }
            AlertDialog(
                onDismissRequest = close,
                title = { Text(stringResource(R.string.upd_ready_title)) },
                text = { Text(stringResource(R.string.upd_ready_msg)) },
                confirmButton = { TextButton({ u.install(s.info, s.file) }) { Text(stringResource(R.string.upd_install)) } },
                dismissButton = { TextButton(close) { Text(stringResource(R.string.upd_close)) } },
            )
        }
        is UpdateState.NeedPermission -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.upd_perm_title)) },
            text = { Text(stringResource(R.string.upd_perm_msg)) },
            confirmButton = { TextButton({ u.install(s.info, s.file) }) { Text(stringResource(R.string.upd_continue)) } },
            dismissButton = { TextButton(close) { Text(stringResource(R.string.upd_later)) } },
        )
        is UpdateState.Failed -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.upd_failed_title)) },
            text = { Text(s.text(ctx)) },
            confirmButton = { if (s.info != null) TextButton({ u.download(s.info) }) { Text(stringResource(R.string.upd_retry)) } else TextButton(close) { Text(stringResource(R.string.upd_close)) } },
            dismissButton = { if (s.info != null) TextButton(close) { Text(stringResource(R.string.upd_close)) } },
        )
        else -> {}
    }
}
