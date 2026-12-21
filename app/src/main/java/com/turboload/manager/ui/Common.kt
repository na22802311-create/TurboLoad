package com.turboload.manager.ui

import com.turboload.manager.i18n.Lang
import com.turboload.manager.R
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.turboload.manager.data.Storage
import com.turboload.manager.domain.Category

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrandTopBar(page: String) {
    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TurboLogo(34.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("TurboLoad", style = MaterialTheme.typography.titleLarge)
                    Text(page, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

fun categoryIcon(c: Category): ImageVector = when (c) {
    Category.VIDEO -> Icons.Rounded.VideoLibrary
    Category.AUDIO -> Icons.Rounded.AudioFile
    Category.DOCUMENT -> Icons.Rounded.Description
    Category.APK -> Icons.Rounded.Android
    Category.IMAGE -> Icons.Rounded.Image
    Category.ARCHIVE -> Icons.Rounded.FolderZip
    Category.OTHER -> Icons.Rounded.InsertDriveFile
}

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

fun openFile(ctx: Context, path: String, mime: String?) {
    val i = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Storage.uriOf(ctx, path), mime ?: Storage.guessMime(path))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try { ctx.startActivity(Intent.createChooser(i, Lang.ctx(ctx).getString(R.string.common_open_with))) }
    catch (_: ActivityNotFoundException) { toast(ctx, Lang.ctx(ctx).getString(R.string.common_no_app)) }
}

fun shareFile(ctx: Context, path: String, mime: String?) {
    val i = Intent(Intent.ACTION_SEND).setType(mime ?: Storage.guessMime(path))
        .putExtra(Intent.EXTRA_STREAM, Storage.uriOf(ctx, path))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, Lang.ctx(ctx).getString(R.string.common_share)))
}

@Composable
fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
            content()
        }
    }
}
