package com.turboload.manager.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

private val MEDIA_EXT = setOf("mp4", "mkv", "webm", "mp3", "m4a", "aac", "ogg", "flac", "wav", "3gp")

/** WebView yang hidup selama activity, agar halaman tidak hilang saat pindah tab. */
class BrowserHolder @SuppressLint("SetJavaScriptEnabled") constructor(ctx: Context, onDownload: (AddPrefill) -> Unit) {
    var url by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var canGoBack by mutableStateOf(false)
    val media: SnapshotStateList<String> = mutableStateListOf()

    val webView = WebView(ctx).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, u: String, favicon: Bitmap?) { media.clear(); this@BrowserHolder.url = u }
            override fun onPageFinished(view: WebView, u: String) { this@BrowserHolder.url = u; this@BrowserHolder.canGoBack = view.canGoBack() }
            override fun shouldInterceptRequest(view: WebView, r: WebResourceRequest): WebResourceResponse? {
                val ext = r.url.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
                if (ext in MEDIA_EXT) view.post { if (r.url.toString() !in media) media.add(r.url.toString()) }
                return null
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) { this@BrowserHolder.progress = p }
        }
        setDownloadListener { u, ua, cd, mime, _ ->
            val name = if (cd.isNullOrBlank()) "" else URLUtil.guessFileName(u, cd, mime)
            onDownload(
                AddPrefill(
                    url = u, fileName = name,
                    headers = "Referer: ${this@BrowserHolder.url}",
                    cookie = CookieManager.getInstance().getCookie(u).orEmpty(), userAgent = ua.orEmpty(),
                )
            )
        }
        loadUrl("https://www.google.com")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(b: BrowserHolder, onDownload: (AddPrefill) -> Unit) {
    var input by remember(b.url) { mutableStateOf(b.url) }
    var showMedia by remember { mutableStateOf(false) }
    BackHandler(enabled = b.canGoBack) { b.webView.goBack() }

    fun go() {
        val t = input.trim()
        val target = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.contains('.') && !t.contains(' ') -> "https://$t"
            else -> "https://www.google.com/search?q=" + java.net.URLEncoder.encode(t, "UTF-8")
        }
        b.webView.loadUrl(target)
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ b.webView.goBack() }, enabled = b.canGoBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali") }
            IconButton({ b.webView.goForward() }) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, "Maju") }
            OutlinedTextField(
                input, { input = it }, Modifier.weight(1f), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }),
            )
            IconButton({ b.webView.reload() }) { Icon(Icons.Rounded.Refresh, "Muat ulang") }
            BadgedBox(badge = { if (b.media.isNotEmpty()) Badge { Text("${b.media.size}") } }) {
                IconButton({ showMedia = true }) { Icon(Icons.Rounded.VideoLibrary, "Media terdeteksi") }
            }
        }
        if (b.progress in 1..99) LinearProgressIndicator(progress = { b.progress / 100f }, Modifier.fillMaxWidth())
        AndroidView(factory = { b.webView }, modifier = Modifier.fillMaxSize())
    }

    if (showMedia) ModalBottomSheet(onDismissRequest = { showMedia = false }) {
        Column(Modifier.padding(16.dp)) {
            Text("Media terdeteksi di halaman ini", style = MaterialTheme.typography.titleMedium)
            Text("Unduh hanya konten yang Anda berhak mengunduhnya dan yang diizinkan oleh sumbernya.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            if (b.media.isEmpty()) Text("Belum ada. Putar video/audio di halaman agar terdeteksi.")
            LazyColumn {
                items(b.media.toList()) { m ->
                    ListItem(
                        headlineContent = { Text(m, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            IconButton({
                                showMedia = false
                                onDownload(AddPrefill(url = m, headers = "Referer: ${b.url}", cookie = CookieManager.getInstance().getCookie(m).orEmpty()))
                            }) { Icon(Icons.Rounded.Download, "Unduh") }
                        },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
