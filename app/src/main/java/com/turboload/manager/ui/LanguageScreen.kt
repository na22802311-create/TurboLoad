package com.turboload.manager.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.R
import com.turboload.manager.i18n.Lang

/** Pengaturan > Umum > Bahasa. Pilihan langsung berlaku (tanpa restart) dan tersimpan permanen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext
    val current by Lang.tag.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    BackHandler(onBack = onBack)
    val shown = Lang.all.filter { q.isBlank() || it.native.contains(q, true) || it.english.contains(q, true) || it.tag.contains(q, true) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.lang_title)) },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.browser_back)) } },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) }, placeholder = { Text(stringResource(R.string.lang_search)) },
            )
            LazyColumn(Modifier.weight(1f)) {
                if (q.isBlank()) item {
                    Row(Modifier.fillMaxWidth().clickable { Lang.set(app, "") }.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.lang_follow_system)) },
                            supportingContent = { Text(stringResource(R.string.lang_follow_system_hint)) },
                            trailingContent = { if (current.isEmpty()) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.secondary) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HorizontalDivider()
                }
                items(shown, key = { it.tag }) { l ->
                    ListItem(
                        headlineContent = { Text(l.native) },
                        supportingContent = { Text(if (l.tag == "en") stringResource(R.string.lang_default_en, l.english) else l.english) },
                        trailingContent = { if (current == l.tag) Icon(Icons.Rounded.Check, stringResource(R.string.lang_selected), tint = MaterialTheme.colorScheme.secondary) },
                        modifier = Modifier.clickable { Lang.set(app, l.tag) }.padding(horizontal = 16.dp),
                    )
                }
                if (shown.isEmpty()) item { Text(stringResource(R.string.lang_none), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text(stringResource(R.string.lang_fallback_note), Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
