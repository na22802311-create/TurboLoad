package com.turboload.manager.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Message
import android.text.TextUtils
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.turboload.manager.TurboLoadApp
import com.turboload.manager.adblock.Kind
import com.turboload.manager.adblock.T
import com.turboload.manager.adblock.hostOf
import java.io.ByteArrayInputStream

private val MEDIA_EXT = setOf("mp4", "mkv", "webm", "mp3", "m4a", "aac", "ogg", "flac", "wav", "3gp")

/** WebView yang hidup selama activity, agar halaman tidak hilang saat pindah tab. AdBlock hanya berlaku di WebView ini. */
class BrowserHolder @SuppressLint("SetJavaScriptEnabled") constructor(ctx: Context, onDownload: (AddPrefill) -> Unit) {
    private val ab = (ctx.applicationContext as TurboLoadApp).container.adblock
    var url by mutableStateOf("")
    var host by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var canGoBack by mutableStateOf(false)
    var pageAds by mutableIntStateOf(0)
    var pageTrackers by mutableIntStateOf(0)
    var pagePopups by mutableIntStateOf(0)
    val media: SnapshotStateList<String> = mutableStateListOf()
    @Volatile private var pageUrl = "" // dibaca dari thread jaringan WebView; WebView.getUrl() hanya boleh di UI thread

    private fun inject(view: WebView, u: String) { ab.cosmeticScript(u)?.let { view.evaluateJavascript(it, null) } }

    private fun refuse() = WebResourceResponse("text/plain", "utf-8", 204, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    private fun warning(): WebResourceResponse = WebResourceResponse(
        "text/html", "utf-8",
        ("<html><head><meta name='viewport' content='width=device-width'></head><body style='font-family:sans-serif;background:#0A1128;color:#E8ECFF;padding:24px'>" +
            "<h2>Blocked by TurboLoad AdBlock</h2><p>This address is on a malicious-domain list.</p>" +
            "<p style='color:#A9B4DB;word-break:break-all'>${TextUtils.htmlEncode(host)}</p></body></html>").byteInputStream(),
    )

    val webView = WebView(ctx).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true // agar pop-up tanpa sentuhan sampai ke onCreateWindow dan terhitung
        webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, u: String, favicon: Bitmap?) {
                media.clear(); this@BrowserHolder.url = u; pageUrl = u; host = hostOf(u.lowercase())
                pageAds = 0; pageTrackers = 0; pagePopups = 0
                CookieManager.getInstance().setAcceptThirdPartyCookies(view, !ab.blockThirdPartyCookies(u))
            }
            override fun onPageCommitVisible(view: WebView, u: String) = inject(view, u)
            override fun onPageFinished(view: WebView, u: String) {
                this@BrowserHolder.url = u; this@BrowserHolder.canGoBack = view.canGoBack(); inject(view, u); ab.flush()
            }
            override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean {
                if (!r.isForMainFrame) return false
                val s = r.url.scheme
                if (s != "http" && s != "https") return ab.blockNonWeb(r.hasGesture())
                return ab.blockNavigation(r.url.toString(), pageUrl, r.hasGesture(), r.isRedirect)
            }
            override fun shouldInterceptRequest(view: WebView, r: WebResourceRequest): WebResourceResponse? {
                val u = r.url.toString()
                if (r.isForMainFrame) {
                    if (!ab.isMaliciousPage(u)) return null
                    ab.record(Kind.MALWARE, T.DOC, u); return warning()
                }
                val ext = r.url.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
                if (ext in MEDIA_EXT) view.post { if (u !in media) media.add(u) }
                val type = ab.typeOf(r.url.path.orEmpty(), r.requestHeaders, false)
                val k = ab.blockKind(u, pageUrl, type) ?: return null
                ab.record(k, type, pageUrl)
                if (k == Kind.TRACKER) pageTrackers++ else pageAds++
                return refuse()
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) { this@BrowserHolder.progress = p }

            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                if (!isUserGesture && ab.ruleFor(host)?.allowPopups != true) {
                    if (ab.blockPopupOutright(pageUrl, false)) { ab.recordPopup(); pagePopups++ }
                    return false
                }
                // Dengan sentuhan: tujuan diperiksa dulu; yang lolos dibuka di tab ini (belum ada UI multi-tab).
                val temp = WebView(view.context)
                temp.settings.javaScriptEnabled = false
                var done = false
                fun decide(t: String) {
                    if (done || t.isBlank() || t.startsWith("about:")) return
                    done = true
                    if (ab.blockPopupTarget(t, pageUrl)) { ab.recordPopup(); pagePopups++ } else view.loadUrl(t)
                    temp.post { temp.destroy() }
                }
                temp.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean { decide(r.url.toString()); return true }
                    override fun onPageStarted(v: WebView, u: String, f: Bitmap?) { decide(u) }
                }
                (resultMsg.obj as WebView.WebViewTransport).webView = temp
                resultMsg.sendToTarget()
                return true
            }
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
fun BrowserScreen(b: BrowserHolder, onOpenAdBlock: () -> Unit, onDownload: (AddPrefill) -> Unit) {
    var input by remember(b.url) { mutableStateOf(b.url) }
    var showMedia by remember { mutableStateOf(false) }
    var showShield by remember { mutableStateOf(false) }
    val ab = remember { (b.webView.context.applicationContext as TurboLoadApp).container.adblock }
    val abPrefs by ab.prefs.collectAsStateWithLifecycle()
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
            BadgedBox(badge = { if (b.pageAds + b.pageTrackers > 0) Badge { Text("${b.pageAds + b.pageTrackers}") } }) {
                IconButton({ showShield = true }) {
                    Icon(Icons.Rounded.Shield, "AdBlock", tint = if (abPrefs.enabled && ab.activeFor(b.host)) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            BadgedBox(badge = { if (b.media.isNotEmpty()) Badge { Text("${b.media.size}") } }) {
                IconButton({ showMedia = true }) { Icon(Icons.Rounded.VideoLibrary, "Media terdeteksi") }
            }
        }
        if (b.progress in 1..99) LinearProgressIndicator(progress = { b.progress / 100f }, Modifier.fillMaxWidth())
        AndroidView(factory = { b.webView }, modifier = Modifier.fillMaxSize())
    }

    if (showShield) ModalBottomSheet(onDismissRequest = { showShield = false }) {
        ShieldSheet(b, ab, onOpenSettings = { showShield = false; onOpenAdBlock() }, onClose = { showShield = false })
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
