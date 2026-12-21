package com.turboload.manager.ui

import android.content.ClipboardManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.turboload.manager.R
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.data.DownloadEntity
import com.turboload.manager.domain.AddRequest
import com.turboload.manager.domain.AddResult
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

data class AddPrefill(
    val url: String = "", val fileName: String = "", val headers: String = "",
    val cookie: String = "", val userAgent: String = "", val mime: String = "",
)

private fun nextOccurrence(hour: Int, minute: Int): Long {
    val c = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    if (c.timeInMillis <= System.currentTimeMillis()) c.add(Calendar.DAY_OF_YEAR, 1)
    return c.timeInMillis
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddDownloadDialog(pre: AddPrefill, vm: MainViewModel, onDismiss: () -> Unit) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(pre.url) }
    var name by remember { mutableStateOf(pre.fileName) }
    var conns by remember { mutableFloatStateOf(prefs.maxConnections.toFloat()) }
    var advanced by remember { mutableStateOf(pre.headers.isNotBlank() || pre.cookie.isNotBlank()) }
    var headers by remember { mutableStateOf(pre.headers) }
    var cookie by remember { mutableStateOf(pre.cookie) }
    var ua by remember { mutableStateOf(pre.userAgent) }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var sha by remember { mutableStateOf("") }
    var schedule by remember { mutableLongStateOf(0L) }
    var showTime by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var dup by remember { mutableStateOf<DownloadEntity?>(null) }

    fun submit(allowDup: Boolean) {
        scope.launch {
            val r = AddRequest(
                url, name, conns.toInt(), headers, cookie, ua, user, pass, sha, schedule,
            )
            when (val res = vm.add(r, allowDup)) {
                is AddResult.Added -> {
                    toast(ctx, com.turboload.manager.i18n.Lang.ctx(ctx).getString(if (schedule > 0) R.string.add_scheduled else R.string.add_added))
                    onDismiss()
                }
                is AddResult.Duplicate -> dup = res.existing
                is AddResult.Invalid -> error = res.reason
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    url, { url = it; error = null }, label = { Text(stringResource(R.string.add_url_label)) },
                    isError = error != null, supportingText = error?.let { { Text(stringResource(it)) } },
                    trailingIcon = {
                        IconButton(onClick = {
                            val cm = ctx.getSystemService(ClipboardManager::class.java)
                            cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()?.let { url = it }
                        }) { Icon(Icons.Rounded.ContentPaste, stringResource(R.string.add_paste_cd)) }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.add_name_label)) }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.add_conns, conns.toInt()), style = MaterialTheme.typography.bodySmall)
                Slider(conns, { conns = it }, valueRange = 1f..32f, steps = 30)
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    OutlinedButton(onClick = { showTime = true }) {
                        Icon(Icons.Rounded.Schedule, null); Spacer(Modifier.width(6.dp))
                        Text(if (schedule > 0) DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(schedule)) else stringResource(R.string.add_schedule))
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { advanced = !advanced }) { Text(stringResource(if (advanced) R.string.add_hide_adv else R.string.add_advanced)) }
                }
                if (advanced) {
                    OutlinedTextField(headers, { headers = it }, label = { Text(stringResource(R.string.add_headers)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(cookie, { cookie = it }, label = { Text(stringResource(R.string.add_cookie)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(ua, { ua = it }, label = { Text(stringResource(R.string.add_ua)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(user, { user = it }, label = { Text(stringResource(R.string.add_user)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        pass, { pass = it }, label = { Text(stringResource(R.string.add_pass)) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(sha, { sha = it }, label = { Text(stringResource(R.string.add_sha)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { TextButton(onClick = { submit(false) }) { Text(stringResource(if (schedule > 0) R.string.add_schedule else R.string.add_download)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.add_cancel)) } },
    )

    dup?.let { d ->
        AlertDialog(
            onDismissRequest = { dup = null },
            title = { Text(stringResource(R.string.add_dup_title)) },
            text = { Text(stringResource(R.string.add_dup_msg, d.fileName)) },
            confirmButton = { TextButton(onClick = { dup = null; submit(true) }) { Text(stringResource(R.string.add_add)) } },
            dismissButton = { TextButton(onClick = { dup = null }) { Text(stringResource(R.string.add_cancel)) } },
        )
    }

    if (showTime) {
        val st = rememberTimePickerState(is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            text = { TimePicker(state = st) },
            confirmButton = { TextButton(onClick = { schedule = nextOccurrence(st.hour, st.minute); showTime = false }) { Text(stringResource(R.string.add_set)) } },
            dismissButton = { TextButton(onClick = { schedule = 0; showTime = false }) { Text(stringResource(R.string.add_no_schedule)) } },
        )
    }
}
