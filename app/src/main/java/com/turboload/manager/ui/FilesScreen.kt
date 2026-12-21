package com.turboload.manager.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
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
import com.turboload.manager.data.DownloadEntity
import com.turboload.manager.data.Status
import com.turboload.manager.data.Storage
import com.turboload.manager.domain.Category
import com.turboload.manager.domain.formatBytes
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun FilesScreen(vm: MainViewModel) {
    val list by vm.downloads.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var cat by remember { mutableStateOf<Category?>(null) }
    var query by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<DownloadEntity?>(null) }
    var moving by remember { mutableStateOf<DownloadEntity?>(null) }
    var info by remember { mutableStateOf<DownloadEntity?>(null) }
    var deleting by remember { mutableStateOf<DownloadEntity?>(null) }
    var newFolder by remember { mutableStateOf(false) }

    val files = list.map { it.d }.filter {
        it.status == Status.COMPLETED && it.filePath != null &&
            (cat == null || it.category == cat!!.name) && it.fileName.contains(query, ignoreCase = true)
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                query, { query = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text(stringResource(R.string.files_search)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
            )
            IconButton({ newFolder = true }) { Icon(Icons.Rounded.CreateNewFolder, stringResource(R.string.files_new_folder_cd)) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(cat == null, { cat = null }, label = { Text(stringResource(R.string.files_all)) })
            Category.values().forEach { c -> FilterChip(cat == c, { cat = c }, label = { Text(stringResource(c.labelRes)) }, leadingIcon = { Icon(categoryIcon(c), null, Modifier.size(18.dp)) }) }
        }
        if (files.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.files_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(files, key = { it.id }) { d ->
                var menu by remember { mutableStateOf(false) }
                val path = d.filePath!!
                val exists = remember(path) { Storage.exists(ctx, path) }
                ListItem(
                    leadingContent = { Icon(categoryIcon(Category.parse(d.category)), null, tint = MaterialTheme.colorScheme.primary) },
                    headlineContent = { Text(d.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(if (exists) stringResource(R.string.files_size_cat, formatBytes(Storage.size(ctx, path)), stringResource(Category.parse(d.category).labelRes)) else stringResource(R.string.files_missing),
                            color = if (exists) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                    },
                    trailingContent = {
                        Box {
                            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.files_menu)) }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text(stringResource(R.string.files_open)) }, { menu = false; openWithGuard(ctx, d.category, path, d.mimeType) }, enabled = exists)
                                DropdownMenuItem({ Text(stringResource(R.string.files_share)) }, { menu = false; shareFile(ctx, path, d.mimeType) }, enabled = exists)
                                DropdownMenuItem({ Text(stringResource(R.string.files_rename)) }, { menu = false; renaming = d }, enabled = exists)
                                if (Storage.canMove(path)) DropdownMenuItem({ Text(stringResource(R.string.files_move)) }, { menu = false; moving = d }, enabled = exists)
                                DropdownMenuItem({ Text(stringResource(R.string.files_info)) }, { menu = false; info = d })
                                DropdownMenuItem({ Text(stringResource(R.string.files_delete)) }, { menu = false; deleting = d })
                            }
                        }
                    },
                )
            }
        }
    }
    ApkGuardDialog()

    renaming?.let { d ->
        var n by remember { mutableStateOf(d.fileName) }
        AlertDialog(
            onDismissRequest = { renaming = null }, title = { Text(stringResource(R.string.files_rename)) },
            text = { OutlinedTextField(n, { n = it }, singleLine = true) },
            confirmButton = {
                TextButton({
                    scope.launch { if (!vm.rename(d, n)) toast(ctx, com.turboload.manager.i18n.Lang.ctx(ctx).getString(R.string.files_rename_failed)) }
                    renaming = null
                }) { Text(stringResource(R.string.files_save)) }
            },
            dismissButton = { TextButton({ renaming = null }) { Text(stringResource(R.string.files_cancel)) } },
        )
    }

    moving?.let { d ->
        val folders = remember { vm.folders() }
        val base = remember { Storage.baseDir(ctx) }
        AlertDialog(
            onDismissRequest = { moving = null }, title = { Text(stringResource(R.string.files_move_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    folders.forEach { f: File ->
                        TextButton({
                            scope.launch { if (!vm.move(d, f)) toast(ctx, com.turboload.manager.i18n.Lang.ctx(ctx).getString(R.string.files_move_failed)) }
                            moving = null
                        }) { Text(if (f == base) "TurboLoad" else "TurboLoad/" + f.relativeTo(base).path) }
                    }
                }
            },
            confirmButton = {}, dismissButton = { TextButton({ moving = null }) { Text(stringResource(R.string.files_cancel)) } },
        )
    }

    info?.let { d ->
        AlertDialog(
            onDismissRequest = { info = null }, title = { Text(d.fileName) },
            text = {
                Text(stringResource(R.string.files_info_body, formatBytes(Storage.size(ctx, d.filePath!!)), stringResource(Category.parse(d.category).labelRes), d.url, Storage.location(d.filePath!!)))
            },
            confirmButton = { TextButton({ info = null }) { Text(stringResource(R.string.files_close)) } },
        )
    }

    deleting?.let { d ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.files_delete_title)) },
            text = { Text(stringResource(R.string.files_delete_msg, d.fileName)) },
            confirmButton = { TextButton({ vm.delete(d.id, true); deleting = null }) { Text(stringResource(R.string.files_delete)) } },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.files_cancel)) } },
        )
    }

    if (newFolder) {
        var n by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newFolder = false }, title = { Text(stringResource(R.string.files_folder_new)) },
            text = { OutlinedTextField(n, { n = it }, singleLine = true, label = { Text(stringResource(R.string.files_folder_name)) }) },
            confirmButton = {
                TextButton({
                    scope.launch { toast(ctx, if (n.isNotBlank() && vm.createFolder(n)) com.turboload.manager.i18n.Lang.ctx(ctx).getString(R.string.files_folder_created) else com.turboload.manager.i18n.Lang.ctx(ctx).getString(R.string.files_folder_failed)) }
                    newFolder = false
                }) { Text(stringResource(R.string.files_create)) }
            },
            dismissButton = { TextButton({ newFolder = false }) { Text(stringResource(R.string.files_cancel)) } },
        )
    }
}
