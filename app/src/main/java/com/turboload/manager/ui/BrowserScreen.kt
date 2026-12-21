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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.content.ClipboardManager
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.turboload.manager.R
import com.turboload.manager.domain.looksLikeDownload
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.turboload.manager.TurboLoadApp
import com.turboload.manager.adblock.Kind
import com.turboload.manager.adblock.T
import com.turboload.manager.adblock.hostOf
import java.io.ByteArrayInputStream

private val MEDIA_EXT = setOf("mp4", "mkv", "webm", "mp3", "m4a", "aac", "ogg", "flac", "wav", "3gp")

/** WebView yang hidup selama activity, agar halaman tidak hilang saat pindah tab. AdBlock hanya berlaku di WebView ini. */
class BrowserHolder @SuppressLint("SetJavaScriptEnabled") constructor(private val ctx: Context, onDownload: (AddPrefill) -> Unit) {
    private val ab = (ctx.applicationContext as TurboLoadApp).container.adblock
    var url by mutableStateOf("")
    var usedClip by mutableStateOf("") // URL clipboard yang sudah dibuka; tidak ditawarkan lagi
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

    private fun warning(): WebResourceResponse = com.turboload.manager.i18n.Lang.ctx(ctx).let { lc -> WebResourceResponse(
        "text/html", "utf-8",
        ("<html><head><meta name='viewport' content='width=device-width'></head><body style='font-family:sans-serif;background:#0A1128;color:#E8ECFF;padding:24px'>" +
            "<h2>${lc.getString(R.string.bmedia_blocked_title)}</h2><p>${lc.getString(R.string.bmedia_blocked_msg)}</p>" +
            "<p style='color:#A9B4DB;word-break:break-all'>${TextUtils.htmlEncode(host)}</p></body></html>").byteInputStream(),
    ) }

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

private fun readClipText(ctx: Context): String? = runCatching {
    val clip = ctx.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }
    clip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
}.getOrNull()

/** URL http(s) valid dari clipboard, atau null. Dipanggil hanya saat ada interaksi pengguna/jendela fokus; isinya tidak disimpan. */
private fun readClipUrl(ctx: Context): String? = readClipText(ctx)?.takeIf {
    (it.startsWith("http://") || it.startsWith("https://")) && it.none(Char::isWhitespace) && it.length < 4096 && Uri.parse(it).host != null
}

private fun toTarget(input: String): String {
    val t = input.trim()
    return when {
        t.startsWith("http://") || t.startsWith("https://") -> t
        t.contains('.') && !t.contains(' ') -> "https://$t"
        else -> "https://www.google.com/search?q=" + java.net.URLEncoder.encode(t, "UTF-8")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(b: BrowserHolder, onOpenAdBlock: () -> Unit, onDownload: (AddPrefill) -> Unit, onClipDownload: (AddPrefill) -> Unit) {
    val ctx = LocalContext.current
    var showMedia by remember { mutableStateOf(false) }
    var showShield by remember { mutableStateOf(false) }
    val ab = remember { (b.webView.context.applicationContext as TurboLoadApp).container.adblock }
    val abPrefs by ab.prefs.collectAsStateWithLifecycle()
    val urlFocus = remember { FocusRequester() }
    BackHandler(enabled = b.canGoBack) { b.webView.goBack() }

    // Clipboard dibaca saat browser tampil / jendela kembali fokus (Android 10+ hanya mengizinkan saat fokus). Tidak pernah membuka situs sendiri.
    var clip by remember { mutableStateOf<String?>(null) }
    var dismissed by remember { mutableStateOf("") }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) { if (windowFocused) { delay(200); clip = readClipUrl(ctx) } }
    val offer = clip?.takeIf { it != dismissed && it != b.usedClip && it != b.url }

    Column(Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                BarButton({ b.webView.goBack() }, b.canGoBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.browser_back)) }
                BarButton({ b.webView.goForward() }, true) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.browser_forward)) }
                UrlBar(b, urlFocus, Modifier.weight(1f))
                BadgedBox(badge = { if (b.pageAds + b.pageTrackers > 0) Badge { Text("${b.pageAds + b.pageTrackers}") } }) {
                    BarButton({ showShield = true }, true) {
                        Icon(Icons.Rounded.Shield, stringResource(R.string.browser_adblock), tint = if (abPrefs.enabled && ab.activeFor(b.host)) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                BadgedBox(badge = { if (b.media.isNotEmpty()) Badge { Text("${b.media.size}") } }) {
                    BarButton({ showMedia = true }, true) { Icon(Icons.Rounded.VideoLibrary, stringResource(R.string.browser_media)) }
                }
            }
        }
        if (b.progress in 1..99) LinearProgressIndicator(progress = { b.progress / 100f }, Modifier.fillMaxWidth())
        AnimatedVisibility(offer != null) {
            val u = offer ?: return@AnimatedVisibility
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ContentPaste, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.secondary)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(stringResource(R.string.browser_clip_found), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        Text(u, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton({ urlFocus.requestFocus() }) { Text(stringResource(R.string.browser_paste)) }
                    if (looksLikeDownload(u)) TextButton({ onClipDownload(AddPrefill(url = u)); dismissed = u }) { Text(stringResource(R.string.browser_clip_download)) }
                    IconButton({ dismissed = u }) { Icon(Icons.Rounded.Close, stringResource(R.string.dismiss), Modifier.size(18.dp)) }
                }
            }
        }
        AndroidView(factory = { b.webView }, modifier = Modifier.fillMaxSize())
    }

    if (showShield) ModalBottomSheet(onDismissRequest = { showShield = false }) {
        ShieldSheet(b, ab, onOpenSettings = { showShield = false; onOpenAdBlock() }, onClose = { showShield = false })
    }

    if (showMedia) ModalBottomSheet(onDismissRequest = { showMedia = false }) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.bmedia_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.bmedia_notice), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            if (b.media.isEmpty()) Text(stringResource(R.string.bmedia_empty))
            LazyColumn {
                items(b.media.toList()) { m ->
                    ListItem(
                        headlineContent = { Text(m, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            IconButton({
                                showMedia = false
                                onDownload(AddPrefill(url = m, headers = "Referer: ${b.url}", cookie = CookieManager.getInstance().getCookie(m).orEmpty()))
                            }) { Icon(Icons.Rounded.Download, stringResource(R.string.bmedia_download)) }
                        },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun BarButton(onClick: () -> Unit, enabled: Boolean, icon: @Composable () -> Unit) =
    IconButton(onClick, Modifier.size(38.dp), enabled = enabled) { icon() }

/** Kolom URL: ketuk = mode edit + seluruh teks terpilih (dan URL dari clipboard ditempel bila ada). */
@Composable
private fun UrlBar(b: BrowserHolder, focusRequester: FocusRequester, modifier: Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val cs = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    var tf by remember { mutableStateOf(TextFieldValue(shortUrl(b.url))) }
    LaunchedEffect(b.url) { if (!focused) tf = TextFieldValue(shortUrl(b.url)) }
    val border by animateColorAsState(if (focused) cs.primary else cs.outline.copy(alpha = 0.5f), label = "urlBorder")

    fun selectAll(text: String) {
        tf = TextFieldValue(text, TextRange(0, text.length))
        // Ketukan menaruh kursor sesudah fokus; pilih-semua diulang setelahnya agar tidak tertimpa.
        scope.launch { delay(60); if (tf.text == text) tf = tf.copy(selection = TextRange(0, text.length)) }
    }
    fun submit() {
        val t = tf.text.trim()
        if (t.isEmpty()) return
        if (t == readClipUrl(ctx)) b.usedClip = t
        b.webView.loadUrl(toTarget(t))
        keyboard?.hide(); focusManager.clearFocus()
    }

    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant.copy(alpha = 0.7f))
            .border(1.dp, border, RoundedCornerShape(20.dp)).padding(start = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (tf.text.isEmpty()) Text(stringResource(R.string.browser_url_hint), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1)
            BasicTextField(
                tf, { tf = it }, Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged { s ->
                    if (s.isFocused && !focused) selectAll(readClipUrl(ctx)?.takeIf { it != b.usedClip } ?: b.url)
                    if (!s.isFocused && focused) tf = TextFieldValue(shortUrl(b.url))
                    focused = s.isFocused
                },
                singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface, textDirection = TextDirection.Ltr), // URL selalu kiri-ke-kanan, juga di UI Arab/Urdu
                cursorBrush = SolidColor(cs.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, keyboardType = KeyboardType.Uri),
                keyboardActions = KeyboardActions(onGo = { submit() }),
            )
        }
        if (focused) {
            // Tombol tempel manual, untuk perangkat yang menolak pembacaan clipboard otomatis.
            IconButton({ readClipText(ctx)?.let { selectAll(it) } }, Modifier.size(34.dp)) {
                Icon(Icons.Rounded.ContentPaste, stringResource(R.string.browser_paste), Modifier.size(18.dp))
            }
            if (tf.text.isNotEmpty()) IconButton({ tf = TextFieldValue("") }, Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Close, stringResource(R.string.browser_clear), Modifier.size(18.dp))
            }
        } else IconButton({ b.webView.reload() }, Modifier.size(34.dp)) {
            Icon(Icons.Rounded.Refresh, stringResource(R.string.browser_reload), Modifier.size(20.dp))
        }
    }
}

private fun shortUrl(u: String) = u.removePrefix("https://").removePrefix("http://").removePrefix("www.").removeSuffix("/")
