package com.turboload.manager.ui

import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.turboload.manager.R
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.turboload.manager.domain.RefreshPhase
import com.turboload.manager.domain.RefreshState

/** Rantai dengan panah melingkar kecil: berbeda dari tombol Mulai ulang (panah saja). */
@Composable
fun RefreshLinkButton(onClick: () -> Unit) = IconButton(onClick) {
    Box(contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Link, stringResource(R.string.rl_button))
        Icon(
            Icons.Rounded.Sync, null,
            Modifier.align(Alignment.BottomEnd).offset(5.dp, 4.dp).size(14.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
            tint = MaterialTheme.colorScheme.secondary,
        )
    }
}

/** Panel status di atas Browser selama mode Refresh Link; Browser dan WebView-nya tetap yang lama. */
@Composable
fun RefreshBanner(s: RefreshState, onPaste: (String) -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val bad = s.phase == RefreshPhase.MISMATCH || s.phase == RefreshPhase.FAILED
    Card(
        modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.rl_banner_title, s.fileName), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(
                    phaseText(s),
                    style = MaterialTheme.typography.bodySmall, color = if (bad) cs.error else cs.secondary,
                )
                if (s.pageUrl == null && !s.phase.busy) Text(
                    stringResource(R.string.rl_no_page),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
            TextButton(enabled = !s.phase.busy, onClick = {
                val clip = ctx.getSystemService(ClipboardManager::class.java).primaryClip
                    ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)
                val url = findUrls(clip).firstOrNull()
                if (url == null) toast(ctx, ctx.getString(R.string.rl_clip_invalid)) else onPaste(url)
            }) { Text(stringResource(R.string.rl_paste)) }
            IconButton(onCancel) { Icon(Icons.Rounded.Close, stringResource(R.string.rl_cancel)) }
        }
    }
}

/** "Tahap" atau "Tahap • rincian", diterjemahkan. */
@Composable
fun phaseText(s: RefreshState): String {
    val label = stringResource(s.phase.labelRes)
    return s.detail?.let { stringResource(R.string.rl_with_detail, label, it) } ?: label
}
