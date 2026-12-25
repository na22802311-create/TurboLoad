package com.turboload.manager.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import com.turboload.manager.data.Folders
import com.turboload.manager.data.Names
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    var folder by remember { mutableStateOf<String?>(null) } // null = daftar folder, "" = unduhan lama di akar TurboLoad
    var query by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }
    var renaming by remember { mutableStateOf<Folders.Entry?>(null) }
    var moving by remember { mutableStateOf<DownloadEntity?>(null) }
    var info by remember { mutableStateOf<Folders.Entry?>(null) }
    var deleting by remember { mutableStateOf<Folders.Entry?>(null) }
    var newFolder by remember { mutableStateOf(false) }
    val state = list.map { it.d.filePath to it.d.fileName }

    var overview by remember { mutableStateOf<Pair<List<Folders.Info>, Int>?>(null) }
    var entries by remember { mutableStateOf<List<Folders.Entry>>(emptyList()) }
    LaunchedEffect(folder, tick, state) {
        if (folder == null) overview = vm.folderOverview() else entries = vm.folderFiles(folder!!)
    }
    BackHandler(folder != null) { folder = null; query = "" }
    // URI dari listing SAF dan dari catatan unduhan bisa berbeda bentuk; bandingkan lewat id dokumennya.
    fun dl(path: String) = list.firstOrNull { it.d.filePath?.let { p -> Storage.location(p) } == Storage.location(path) }?.d
    val date = remember { android.text.format.DateFormat.getMediumDateFormat(ctx) }
    @Composable fun modified(t: Long) = if (t > 0) stringResource(R.string.files_modified, date.format(java.util.Date(t))) else ""

    if (folder == null) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                IconButton({ newFolder = true }) { Icon(Icons.Rounded.CreateNewFolder, stringResource(R.string.files_new_folder_cd)) }
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                val (infos, rootCount) = overview ?: (emptyList<Folders.Info>() to 0)
                items(infos, key = { it.name }) { f ->
                    ListItem(
                        modifier = Modifier.clickable { folder = f.name },
                        leadingContent = { Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text(f.name) },
                        supportingContent = { Text(listOf(stringResource(R.string.files_count, f.count), modified(f.modified)).filter { it.isNotEmpty() }.joinToString(" • ")) },
                        trailingContent = { Icon(Icons.Rounded.ChevronRight, null) },
                    )
                }
                if (rootCount > 0) item {
                    ListItem(
                        modifier = Modifier.clickable { folder = "" },
                        leadingContent = { Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        headlineContent = { Text(stringResource(R.string.files_root)) },
                        supportingContent = { Text(stringResource(R.string.files_count, rootCount)) },
                        trailingContent = { Icon(Icons.Rounded.ChevronRight, null) },
                    )
                }
            }
        }
    } else {
        val files = entries.filter { it.name.contains(query, ignoreCase = true) }.sortedByDescending { it.modified }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ folder = null; query = "" }) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.files_close)) }
                OutlinedTextField(
                    query, { query = it }, Modifier.weight(1f).padding(end = 8.dp), singleLine = true,
                    placeholder = { Text(if (folder!!.isEmpty()) stringResource(R.string.files_root) else folder!!) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                )
            }
            if (files.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.files_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                items(files, key = { it.path }) { e ->
                    var menu by remember { mutableStateOf(false) }
                    val d = dl(e.path)
                    val mime = d?.mimeType ?: Storage.guessMime(e.name)
                    val cat = Category.of(e.name, mime)
                    ListItem(
                        leadingContent = { Icon(categoryIcon(cat), null, tint = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(listOf(formatBytes(e.size), modified(e.modified)).filter { it.isNotEmpty() }.joinToString(" • "), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        trailingContent = {
                            Box {
                                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.files_menu)) }
                                DropdownMenu(menu, { menu = false }) {
                                    DropdownMenuItem({ Text(stringResource(R.string.files_open)) }, { menu = false; openWithGuard(ctx, cat.name, e.path, mime) })
                                    DropdownMenuItem({ Text(stringResource(R.string.files_share)) }, { menu = false; shareFile(ctx, e.path, mime) })
                                    DropdownMenuItem({ Text(stringResource(R.string.files_rename)) }, { menu = false; renaming = e })
                                    if (d != null && Storage.canMove(e.path)) DropdownMenuItem({ Text(stringResource(R.string.files_move)) }, { menu = false; moving = d })
                                    DropdownMenuItem({ Text(stringResource(R.string.files_info)) }, { menu = false; info = e })
                                    DropdownMenuItem({ Text(stringResource(R.string.files_delete)) }, { menu = false; deleting = e })
                                }
                            }
                        },
                    )
                }
            }
        }
    }
    ApkGuardDialog()

    renaming?.let { e ->
        var n by remember { mutableStateOf(e.name) }
        AlertDialog(
            onDismissRequest = { renaming = null }, title = { Text(stringResource(R.string.files_rename)) },
            text = { OutlinedTextField(n, { n = it }, singleLine = true) },
            confirmButton = {
                TextButton({
                    scope.launch {
                        val d = dl(e.path)
                        val ok = if (d != null) vm.rename(d, n) else withContext(Dispatchers.IO) { Storage.rename(ctx, e.path, Names.sanitize(n)) != null }
                        if (!ok) toast(ctx, com.turboload.manager.i18n.Lang.ctx(ctx).getString(R.string.files_rename_failed))
                        tick++
                    }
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
                            scope.launch { if (!vm.move(d, f)) toast(ctx, com.turboload.manager.i18n.Lang.ctx(ctx).getString(R.string.files_move_failed)); tick++ }
                            moving = null
                        }) { Text(if (f == base) "TurboLoad" else "TurboLoad/" + f.relativeTo(base).path) }
                    }
                }
            },
            confirmButton = {}, dismissButton = { TextButton({ moving = null }) { Text(stringResource(R.string.files_cancel)) } },
        )
    }

    info?.let { e ->
        val d = dl(e.path)
        AlertDialog(
            onDismissRequest = { info = null }, title = { Text(e.name) },
            text = {
                Text(stringResource(R.string.files_info_body, formatBytes(e.size), stringResource(Category.of(e.name, d?.mimeType ?: Storage.guessMime(e.name)).labelRes), d?.url ?: "-", Storage.location(e.path)))
            },
            confirmButton = { TextButton({ info = null }) { Text(stringResource(R.string.files_close)) } },
        )
    }

    deleting?.let { e ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.files_delete_title)) },
            text = { Text(stringResource(R.string.files_delete_msg, e.name)) },
            confirmButton = {
                TextButton({
                    val d = dl(e.path)
                    if (d != null) vm.delete(d.id, true) else scope.launch { withContext(Dispatchers.IO) { Storage.delete(ctx, e.path) }; tick++ }
                    deleting = null
                }) { Text(stringResource(R.string.files_delete)) }
            },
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
                    scope.launch { toast(ctx, if (n.isNotBlank() && vm.createFolder(n).also { tick++ }) com.turboload.manager.i18n.Lang.ctx(ctx).getString(R.string.files_folder_created) else com.turboload.manager.i18n.Lang.ctx(ctx).getString(R.string.files_folder_failed)) }
                    newFolder = false
                }) { Text(stringResource(R.string.files_create)) }
            },
            dismissButton = { TextButton({ newFolder = false }) { Text(stringResource(R.string.files_cancel)) } },
        )
    }
}
