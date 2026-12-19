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
                query, { query = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Cari berkas") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
            )
            IconButton({ newFolder = true }) { Icon(Icons.Rounded.CreateNewFolder, "Buat folder") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(cat == null, { cat = null }, label = { Text("Semua") })
            Category.values().forEach { c -> FilterChip(cat == c, { cat = c }, label = { Text(c.label) }, leadingIcon = { Icon(categoryIcon(c), null, Modifier.size(18.dp)) }) }
        }
        if (files.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Belum ada berkas.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(files, key = { it.id }) { d ->
                var menu by remember { mutableStateOf(false) }
                val path = d.filePath!!
                val exists = remember(path) { Storage.exists(ctx, path) }
                ListItem(
                    leadingContent = { Icon(categoryIcon(Category.parse(d.category)), null, tint = MaterialTheme.colorScheme.primary) },
                    headlineContent = { Text(d.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(if (exists) formatBytes(Storage.size(ctx, path)) + " • " + Category.parse(d.category).label else "Berkas tidak ditemukan",
                            color = if (exists) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                    },
                    trailingContent = {
                        Box {
                            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Menu") }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Buka") }, { menu = false; openWithGuard(ctx, d.category, path, d.mimeType) }, enabled = exists)
                                DropdownMenuItem({ Text("Bagikan") }, { menu = false; shareFile(ctx, path, d.mimeType) }, enabled = exists)
                                DropdownMenuItem({ Text("Ganti nama") }, { menu = false; renaming = d }, enabled = exists)
                                if (Storage.canMove(path)) DropdownMenuItem({ Text("Pindahkan") }, { menu = false; moving = d }, enabled = exists)
                                DropdownMenuItem({ Text("Info & lokasi") }, { menu = false; info = d })
                                DropdownMenuItem({ Text("Hapus") }, { menu = false; deleting = d })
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
            onDismissRequest = { renaming = null }, title = { Text("Ganti nama") },
            text = { OutlinedTextField(n, { n = it }, singleLine = true) },
            confirmButton = {
                TextButton({
                    scope.launch { if (!vm.rename(d, n)) toast(ctx, "Gagal mengganti nama (nama sudah dipakai?)") }
                    renaming = null
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton({ renaming = null }) { Text("Batal") } },
        )
    }

    moving?.let { d ->
        val folders = remember { vm.folders() }
        val base = remember { Storage.baseDir(ctx) }
        AlertDialog(
            onDismissRequest = { moving = null }, title = { Text("Pindahkan ke folder") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    folders.forEach { f: File ->
                        TextButton({
                            scope.launch { if (!vm.move(d, f)) toast(ctx, "Gagal memindahkan berkas") }
                            moving = null
                        }) { Text(if (f == base) "TurboLoad" else "TurboLoad/" + f.relativeTo(base).path) }
                    }
                }
            },
            confirmButton = {}, dismissButton = { TextButton({ moving = null }) { Text("Batal") } },
        )
    }

    info?.let { d ->
        AlertDialog(
            onDismissRequest = { info = null }, title = { Text(d.fileName) },
            text = {
                Text("Ukuran: ${formatBytes(Storage.size(ctx, d.filePath!!))}\nKategori: ${Category.parse(d.category).label}\nSumber: ${d.url}\nLokasi: ${Storage.location(d.filePath!!)}")
            },
            confirmButton = { TextButton({ info = null }) { Text("Tutup") } },
        )
    }

    deleting?.let { d ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text("Hapus berkas?") },
            text = { Text("\"${d.fileName}\" akan dihapus dari penyimpanan dan dari daftar.") },
            confirmButton = { TextButton({ vm.delete(d.id, true); deleting = null }) { Text("Hapus") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Batal") } },
        )
    }

    if (newFolder) {
        var n by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newFolder = false }, title = { Text("Folder baru") },
            text = { OutlinedTextField(n, { n = it }, singleLine = true, label = { Text("Nama folder") }) },
            confirmButton = {
                TextButton({
                    scope.launch { toast(ctx, if (n.isNotBlank() && vm.createFolder(n)) "Folder dibuat" else "Gagal membuat folder") }
                    newFolder = false
                }) { Text("Buat") }
            },
            dismissButton = { TextButton({ newFolder = false }) { Text("Batal") } },
        )
    }
}
