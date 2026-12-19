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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
            title = { Text("TurboLoad Update Available") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Current Version: v${u.installed}")
                    Text("Latest Version: ${s.info.tag}")
                    Text("File Size: ${formatBytes(s.info.apkSize)}")
                    Text("Release Date: ${s.info.date}")
                    Text("What's New", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                    Text(plainNotes(s.info.notes).ifBlank { "No release notes." }, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton({ u.download(s.info) }) { Text("Update Now") } },
            dismissButton = {
                Row {
                    TextButton(close) { Text("Later") }
                    TextButton({ openRelease(ctx, s.info.pageUrl) }) { Text("View Changelog") }
                }
            },
        )
        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Downloading ${s.info.tag}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.total > 0) LinearProgressIndicator({ (s.done.toFloat() / s.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("${formatBytes(s.done)} / ${formatBytes(s.total)}", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ u.cancel() }) { Text("Cancel") } },
        )
        is UpdateState.Verifying -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Verifying update") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp)); Text("Checking SHA-256, package and signature…")
                }
            },
            confirmButton = {},
        )
        is UpdateState.Ready -> {
            LaunchedEffect(s) { u.install(s.info, s.file) }
            AlertDialog(
                onDismissRequest = close,
                title = { Text("Ready to install") },
                text = { Text("The update passed verification. Confirm the installation in the Android installer. Your downloads, settings and AdBlock configuration are kept.") },
                confirmButton = { TextButton({ u.install(s.info, s.file) }) { Text("Install") } },
                dismissButton = { TextButton(close) { Text("Close") } },
            )
        }
        is UpdateState.NeedPermission -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Allow installing updates") },
            text = { Text("Android needs your permission for TurboLoad to install the verified update. Turn on \"Allow from this source\", go back, then tap Continue.") },
            confirmButton = { TextButton({ u.install(s.info, s.file) }) { Text("Continue") } },
            dismissButton = { TextButton(close) { Text("Later") } },
        )
        is UpdateState.Failed -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Update failed") },
            text = { Text(s.message) },
            confirmButton = { if (s.info != null) TextButton({ u.download(s.info) }) { Text("Retry") } else TextButton(close) { Text("Close") } },
            dismissButton = { if (s.info != null) TextButton(close) { Text("Close") } },
        )
        else -> {}
    }
}
