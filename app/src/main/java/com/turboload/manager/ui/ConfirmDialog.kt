package com.turboload.manager.ui

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.data.LinkInfo
import com.turboload.manager.domain.AddResult
import com.turboload.manager.domain.Category
import com.turboload.manager.domain.formatBytes
import kotlinx.coroutines.launch

/** "Download with TurboLoad?" untuk link yang diteruskan browser atau aplikasi lain. */
@Composable
fun ExternalDownloadDialog(pre: AddPrefill, vm: MainViewModel, onDismiss: () -> Unit) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val info by produceState<Result<LinkInfo>?>(null, pre) { value = vm.peek(pre) }
    var always by remember { mutableStateOf(false) }

    fun go(start: Boolean) {
        scope.launch {
            if (always) vm.update { it.copy(alwaysUse = true) }
            val msg = when (val r = vm.addExternal(pre, start)) {
                is AddResult.Added -> if (start) "TurboLoad Download Started" else "Added to TurboLoad (paused)"
                is AddResult.Duplicate -> "Already in TurboLoad"
                is AddResult.Invalid -> r.reason
            }
            toast(ctx, msg)
            onDismiss()
        }
    }

    val i = info?.getOrNull()
    val mime = i?.mime ?: pre.mime.ifBlank { null }
    val name = i?.name ?: pre.fileName.ifBlank { com.turboload.manager.data.Names.fromUrl(pre.url) }
    val where = if (prefs.saveTreeUri.isBlank()) "TurboLoad (app default folder)" else Uri.decode(prefs.saveTreeUri.substringAfterLast("/tree/"))

    @Composable fun row(k: String, v: String, lines: Int = 1) = Column {
        Text(k, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        Text(v, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download with TurboLoad?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                row("File name", name, 2)
                when {
                    info == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp)); Text("Checking link…", style = MaterialTheme.typography.bodySmall)
                    }
                    i == null -> Text(
                        "Could not read file info (${info?.exceptionOrNull()?.message ?: "error"}). You can still try to download.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                    else -> {
                        row("Size", if (i.size > 0) formatBytes(i.size) else "Unknown")
                        row("Multi-connection / resume", if (i.ranges) "Supported" else "Not supported by server")
                    }
                }
                row("Format", listOfNotNull(Category.of(name, mime).label, mime).joinToString(" • "))
                row("Source", pre.url, 3)
                row("Save to", where)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(always, { always = it })
                    Text("Always use TurboLoad for supported downloads", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row {
                TextButton({ go(false) }) { Text("Download Later") }
                TextButton({ go(true) }) { Text("Download Now") }
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
