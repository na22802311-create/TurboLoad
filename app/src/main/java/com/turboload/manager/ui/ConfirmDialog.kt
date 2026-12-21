package com.turboload.manager.ui

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.turboload.manager.R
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
            val lc = com.turboload.manager.i18n.Lang.ctx(ctx)
            val msg = when (val r = vm.addExternal(pre, start)) {
                is AddResult.Added -> lc.getString(if (start) R.string.ext_started else R.string.ext_added_paused)
                is AddResult.Duplicate -> lc.getString(R.string.ext_duplicate)
                is AddResult.Invalid -> lc.getString(r.reason)
            }
            toast(ctx, msg)
            onDismiss()
        }
    }

    val i = info?.getOrNull()
    val mime = i?.mime ?: pre.mime.ifBlank { null }
    val name = i?.name ?: pre.fileName.ifBlank { com.turboload.manager.data.Names.fromUrl(pre.url) }
    val where = if (prefs.saveTreeUri.isBlank()) stringResource(R.string.ext_default_folder) else Uri.decode(prefs.saveTreeUri.substringAfterLast("/tree/"))

    @Composable fun row(k: String, v: String, lines: Int = 1) = Column {
        Text(k, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        Text(v, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ext_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                row(stringResource(R.string.ext_file_name), name, 2)
                when {
                    info == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.ext_checking), style = MaterialTheme.typography.bodySmall)
                    }
                    i == null -> Text(
                        stringResource(R.string.ext_info_error, info?.exceptionOrNull()?.message ?: stringResource(R.string.ext_error_generic)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                    else -> {
                        row(stringResource(R.string.ext_size), if (i.size > 0) formatBytes(i.size) else stringResource(R.string.ext_unknown))
                        row(stringResource(R.string.ext_multi), stringResource(if (i.ranges) R.string.ext_supported else R.string.ext_not_supported))
                    }
                }
                row(stringResource(R.string.ext_format), listOfNotNull(stringResource(Category.of(name, mime).labelRes), mime).joinToString(" • "))
                row(stringResource(R.string.ext_source), pre.url, 3)
                row(stringResource(R.string.ext_save_to), where)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(always, { always = it })
                    Text(stringResource(R.string.ext_always), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row {
                TextButton({ go(false) }) { Text(stringResource(R.string.ext_later)) }
                TextButton({ go(true) }) { Text(stringResource(R.string.ext_now)) }
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.ext_cancel)) } },
    )
}
