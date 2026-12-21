package com.turboload.manager.ui

import com.turboload.manager.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.turboload.manager.data.Status
import com.turboload.manager.domain.formatBytes
import com.turboload.manager.domain.formatSpeed

@Composable
private fun StatCard(label: String, value: String, color: Color, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, color = color)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SpeedGraph(history: List<Float>, modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.secondary
    Canvas(modifier.fillMaxWidth().height(90.dp)) {
        if (history.size < 2) return@Canvas
        val maxV = maxOf(history.max(), 1f)
        val dx = size.width / (history.size - 1)
        val path = Path()
        history.forEachIndexed { i, v ->
            val p = Offset(i * dx, size.height - (v / maxV) * size.height * 0.9f)
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        val fill = Path().apply {
            addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(path, line, style = Stroke(width = 4f, cap = StrokeCap.Round))
    }
}

@Composable
fun HomeScreen(vm: MainViewModel, onAdd: () -> Unit) {
    val stats by vm.stats.collectAsStateWithLifecycle()
    val history by vm.speedHistory.collectAsStateWithLifecycle()
    val list by vm.downloads.collectAsStateWithLifecycle()
    val net = remember(stats.active, stats.speed > 0) { vm.networkInfo() }
    val cs = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = cs.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.home_current_speed), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                Text(formatSpeed(stats.speed), style = MaterialTheme.typography.headlineMedium, color = cs.secondary)
                Text(stringResource(R.string.home_network, net), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                SpeedGraph(history)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(stringResource(R.string.home_total), "${stats.total}", cs.onSurface, Modifier.weight(1f))
            StatCard(stringResource(R.string.home_active), "${stats.active}", cs.primary, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(stringResource(R.string.home_done), "${stats.done}", cs.secondary, Modifier.weight(1f))
            StatCard(stringResource(R.string.home_failed), "${stats.failed}", cs.error, Modifier.weight(1f))
        }
        StatCard(stringResource(R.string.home_total_bytes), formatBytes(stats.bytes), cs.onSurface, Modifier.fillMaxWidth())
        Button(onClick = onAdd, Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.home_add_download))
        }
        val active = list.filter { it.d.status in setOf(Status.DOWNLOADING, Status.QUEUED, Status.WAITING_NETWORK) }.take(3)
        if (active.isNotEmpty()) {
            Text(stringResource(R.string.home_running), style = MaterialTheme.typography.titleMedium)
            active.forEach { DownloadCard(it, vm) }
        }
    }
    ApkGuardDialog()
}
