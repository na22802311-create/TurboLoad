package com.turboload.manager.ui

import androidx.annotation.StringRes
import com.turboload.manager.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SplashScreen(onDone: () -> Unit) {
    val t = rememberInfiniteTransition(label = "pulse")
    val s by t.animateFloat(0.92f, 1.08f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "s")
    LaunchedEffect(Unit) { delay(1600); onDone() }
    Column(
        Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.scale(s)) { TurboLogo(120.dp) }
        Spacer(Modifier.height(20.dp))
        Text("TurboLoad", style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.intro_tagline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        LinearProgressIndicator(Modifier.width(160.dp), color = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.intro_slogan), style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.8f))
    }
}

private data class Page(val icon: ImageVector, @StringRes val title: Int, @StringRes val body: Int)

private val pages = listOf(
    Page(Icons.Rounded.Bolt, R.string.intro_p1_title, R.string.intro_p1_body),
    Page(Icons.Rounded.PlayArrow, R.string.intro_p2_title, R.string.intro_p2_body),
    Page(Icons.Rounded.Public, R.string.intro_p3_title, R.string.intro_p3_body),
    Page(Icons.Rounded.Folder, R.string.intro_p4_title, R.string.intro_p4_body),
)

@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val state = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onFinish() }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onFinish) { Text(stringResource(R.string.intro_skip)) }
        }
        HorizontalPager(state, Modifier.weight(1f)) { i ->
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(pages[i].icon, null, Modifier.size(96.dp), tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(24.dp))
                Text(stringResource(pages[i].title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(pages[i].body), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 16.dp)) {
            repeat(pages.size) { i ->
                Surface(
                    Modifier.size(if (state.currentPage == i) 22.dp else 8.dp, 8.dp), shape = MaterialTheme.shapes.small,
                    color = if (state.currentPage == i) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                ) {}
            }
        }
        val last = state.currentPage == pages.lastIndex
        Button(
            onClick = {
                if (!last) scope.launch { state.animateScrollToPage(state.currentPage + 1) }
                else if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS) else onFinish()
            },
            Modifier.fillMaxWidth(),
        ) { Text(stringResource(if (last) R.string.intro_start else R.string.intro_next)) }
    }
}
