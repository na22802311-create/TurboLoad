package com.turboload.manager.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Navigasi bawah lima menu dengan lebar sama. Label selalu satu baris: ukuran huruf mengecil bersama
 * (satu ukuran untuk semua menu, supaya seragam) sampai label terpanjang muat, minimal 8sp.
 */
@Composable
fun TurboNavBar(tabs: List<Pair<Int, ImageVector>>, selected: Int, onSelect: (Int) -> Unit) {
    val labels = tabs.map { stringResource(it.first) }
    var labelSp by remember(labels) { mutableFloatStateOf(12f) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 4.dp, vertical = 6.dp).selectableGroup(),
        ) {
            tabs.forEachIndexed { i, (_, icon) ->
                NavItem(labels[i], icon, i == selected, labelSp, { if (labelSp > 8f) labelSp -= 0.5f }, Modifier.weight(1f)) { onSelect(i) }
            }
        }
    }
}

@Composable
private fun NavItem(label: String, icon: ImageVector, selected: Boolean, labelSp: Float, onOverflow: () -> Unit, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    // Biru Electric terang di tema gelap agar kontras teks kecil cukup; biru asli di tema terang.
    val accent = if (cs.background.luminance() < 0.5f) Color(0xFF7FA4FF) else cs.primary
    val tint by animateColorAsState(if (selected) accent else cs.onSurfaceVariant, label = "navTint")
    val pill by animateColorAsState(if (selected) cs.primary.copy(alpha = 0.22f) else Color.Transparent, label = "navPill")
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).selectable(selected, role = Role.Tab, onClick = onClick).padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(30.dp).fillMaxWidth(0.8f).widthIn(max = 56.dp).clip(CircleShape).background(pill), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = tint)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label, Modifier.fillMaxWidth().padding(horizontal = 2.dp), color = tint, fontSize = labelSp.sp, letterSpacing = 0.sp,
            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
            onTextLayout = { if (it.hasVisualOverflow) onOverflow() },
        )
    }
}
