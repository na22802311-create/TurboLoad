package com.turboload.manager.adblock

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.work.*
import com.turboload.manager.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

enum class Level(@StringRes val labelRes: Int) { EASY(R.string.adblock_level_easy), BALANCED(R.string.adblock_level_balanced), STRICT(R.string.adblock_level_strict) }

data class AbPrefs(
    val enabled: Boolean = true, val ads: Boolean = true, val trackers: Boolean = true, val popups: Boolean = true,
    val redirects: Boolean = true, val cosmetic: Boolean = true, val malicious: Boolean = true,
    val autoUpdate: Boolean = true, val level: Level = Level.BALANCED,
)

/** enabled=false: situs dikecualikan. until>sekarang: dijeda sementara. */
data class SiteRule(val enabled: Boolean = true, val cosmetic: Boolean = true, val allowPopups: Boolean = false, val until: Long = 0)

data class AbStats(val ads: Long = 0, val trackers: Long = 0, val malware: Long = 0, val popups: Long = 0, val redirects: Long = 0, val bytes: Long = 0) {
    val requests get() = ads + trackers + malware
}

/**
 * Fasad AdBlock untuk browser internal TurboLoad SAJA. Tidak ada VPN, tidak ada pemintas HTTPS, tidak ada Accessibility Service:
 * semua keputusan diambil di dalam WebView milik aplikasi, dan seluruh filter diproses lokal.
 */
class AdBlock(private val ctx: Context) {
    private val sp = ctx.getSharedPreferences("turboload_adblock", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val userFile = File(ctx.filesDir, "adblock/user.txt")
    val lists = FilterLists(ctx)
    val prefs = MutableStateFlow(loadPrefs())
    val stats = MutableStateFlow(loadStats())
    val sites = MutableStateFlow(loadSites())
    val user = MutableStateFlow(if (userFile.exists()) userFile.readLines().filter { it.isNotBlank() } else emptyList())
    val building = MutableStateFlow(false)
    val protectedSites = MutableStateFlow(0) // situs yang benar-benar ada pemblokirannya, hanya sesi ini (tidak menyimpan riwayat)
    private val seen = ConcurrentHashMap.newKeySet<String>()
    private val scripts = ConcurrentHashMap<String, String>()
    private val gen = AtomicInteger()
    private var sinceFlush = 0
    @Volatile private var engine = FilterEngine()
    @Volatile var ready = false; private set

    // ---------- pengaturan ----------
    private fun loadPrefs() = AbPrefs(
        sp.getBoolean("enabled", true), sp.getBoolean("ads", true), sp.getBoolean("trackers", true), sp.getBoolean("popups", true),
        sp.getBoolean("redirects", true), sp.getBoolean("cosmetic", true), sp.getBoolean("malicious", true),
        sp.getBoolean("autoUpdate", true), runCatching { Level.valueOf(sp.getString("level", "BALANCED")!!) }.getOrDefault(Level.BALANCED),
    )

    fun update(f: (AbPrefs) -> AbPrefs) {
        val old = prefs.value
        val n = f(old)
        prefs.value = n
        sp.edit().putBoolean("enabled", n.enabled).putBoolean("ads", n.ads).putBoolean("trackers", n.trackers).putBoolean("popups", n.popups)
            .putBoolean("redirects", n.redirects).putBoolean("cosmetic", n.cosmetic).putBoolean("malicious", n.malicious)
            .putBoolean("autoUpdate", n.autoUpdate).putString("level", n.level.name).apply()
        scripts.clear()
        if (n.autoUpdate != old.autoUpdate) scheduleUpdates()
    }

    fun setLevel(l: Level) = update {
        when (l) {
            Level.EASY -> it.copy(level = l, ads = true, trackers = false, popups = true, redirects = false, cosmetic = false, malicious = true)
            Level.BALANCED -> it.copy(level = l, ads = true, trackers = true, popups = true, redirects = true, cosmetic = true, malicious = true)
            Level.STRICT -> it.copy(level = l, ads = true, trackers = true, popups = true, redirects = true, cosmetic = true, malicious = true)
        }
    }

    // ---------- situs ----------
    private fun loadSites(): Map<String, SiteRule> = runCatching {
        val j = JSONObject(sp.getString("sites", "{}")!!)
        j.keys().asSequence().associateWith { k -> j.getJSONObject(k).let { SiteRule(it.optBoolean("e", true), it.optBoolean("c", true), it.optBoolean("p"), it.optLong("u")) } }
    }.getOrDefault(emptyMap())

    fun normHost(s: String): String = (if (s.contains("://")) hostOf(s.trim().lowercase()) else s.trim().lowercase().substringBefore('/').substringBefore(':')).removePrefix("www.")

    fun ruleFor(host: String): SiteRule? {
        var h = host
        while (true) {
            sites.value[h]?.let { return it }
            val i = h.indexOf('.')
            if (i < 0) return null
            h = h.substring(i + 1)
        }
    }

    fun activeFor(host: String): Boolean { val r = ruleFor(host) ?: return true; return r.enabled && r.until <= System.currentTimeMillis() }

    fun setSite(host: String, f: (SiteRule) -> SiteRule) {
        val h = normHost(host)
        if (h.isEmpty()) return
        sites.update { m -> (m + (h to f(m[h] ?: ruleFor(h) ?: SiteRule()))).also(::saveSites) }
        scripts.clear()
    }

    fun removeSite(host: String) { sites.update { m -> (m - host).also(::saveSites) }; scripts.clear() }

    private fun saveSites(m: Map<String, SiteRule>) {
        val j = JSONObject()
        m.forEach { (k, v) -> j.put(k, JSONObject().put("e", v.enabled).put("c", v.cosmetic).put("p", v.allowPopups).put("u", v.until)) }
        sp.edit().putString("sites", j.toString()).apply()
    }

    // ---------- aturan pengguna ----------
    private fun saveUser(l: List<String>) { userFile.parentFile?.mkdirs(); userFile.writeText(l.joinToString("\n")); rebuild() }
    fun addRule(line: String) { val t = line.trim(); if (t.isNotEmpty() && !t.contains('\n')) { user.update { (it + t).distinct().also(::saveUser) } } }
    fun removeRule(i: Int) = user.update { l -> l.filterIndexed { x, _ -> x != i }.also(::saveUser) }
    fun editRule(i: Int, line: String) { val t = line.trim(); if (t.isNotEmpty() && !t.contains('\n')) user.update { l -> l.mapIndexed { x, s -> if (x == i) t else s }.also(::saveUser) } }
    fun importRules(text: String): Int {
        val add = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("!") }
        user.update { (it + add).distinct().also(::saveUser) }
        return add.size
    }
    fun exportRules() = user.value.joinToString("\n")

    // ---------- membangun mesin ----------
    fun rebuild() {
        val g = gen.incrementAndGet()
        scope.launch {
            building.value = true
            try {
                val e = FilterEngine()
                val counts = HashMap<String, Int>()
                lists.lists.value.filter { it.enabled }.forEach { m ->
                    val f = lists.file(m.id)
                    if (f.exists()) { val before = e.accepted; f.bufferedReader().useLines { s -> s.forEach { e.add(it, m.kind) } }; counts[m.id] = e.accepted - before }
                }
                user.value.forEach { e.add(it, Kind.CUSTOM) }
                if (g == gen.get()) { engine = e; ready = true; scripts.clear(); lists.setCounts(counts) }
            } finally { if (g == gen.get()) building.value = false }
        }
    }

    fun start() {
        scope.launch {
            rebuild()
            if (lists.updateAll(onlyMissing = true) > 0) rebuild() // unduh otomatis saat pertama kali
        }
        scheduleUpdates()
    }

    fun updateAll(onlyMissing: Boolean = false) { scope.launch { if (lists.updateAll(onlyMissing) > 0) rebuild() } }
    suspend fun updateAllNow() { if (lists.updateAll() > 0) rebuild() }
    fun updateOne(id: String) { scope.launch { if (lists.update(id)) rebuild() } }
    fun importList(uri: Uri, name: String, done: (Boolean) -> Unit) { scope.launch { val ok = lists.import(uri, name); if (ok) rebuild(); withContext(Dispatchers.Main) { done(ok) } } }
    fun addListUrl(name: String, url: String): Boolean { val id = lists.addUrl(name, url) ?: return false; updateOne(id); return true }
    fun setListEnabled(id: String, on: Boolean) { lists.setEnabled(id, on); rebuild() }
    fun removeList(id: String) { lists.remove(id); rebuild() }

    private fun scheduleUpdates() {
        val wm = WorkManager.getInstance(ctx)
        if (!prefs.value.autoUpdate) { wm.cancelUniqueWork("turboload_filter_update"); return }
        wm.enqueueUniquePeriodicWork(
            "turboload_filter_update", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<FilterUpdateWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()).build(),
        )
    }

    // ---------- keputusan pemblokiran (dipanggil dari WebView) ----------
    fun typeOf(path: String, headers: Map<String, String>, main: Boolean): Int {
        if (main) return T.DOC
        return when (path.substringAfterLast('.', "").lowercase()) {
            "js", "mjs" -> T.SCRIPT
            "css" -> T.STYLE
            "png", "jpg", "jpeg", "gif", "webp", "svg", "ico", "bmp", "avif" -> T.IMAGE
            "woff", "woff2", "ttf", "otf", "eot" -> T.FONT
            "mp4", "webm", "mp3", "m4a", "ogg", "m3u8", "wav" -> T.MEDIA
            "html", "htm" -> T.SUBDOC
            else -> {
                val a = headers["Accept"].orEmpty()
                when {
                    headers["X-Requested-With"] == "XMLHttpRequest" -> T.XHR
                    a.contains("text/html") -> T.SUBDOC
                    a.contains("image/") -> T.IMAGE
                    a.contains("text/css") -> T.STYLE
                    else -> T.OTHER
                }
            }
        }
    }

    /** Kind jika sub-resource harus diblokir; null = lewatkan. Permintaan halaman utama tidak pernah diblokir oleh aturan iklan. */
    fun blockKind(url: String, pageUrl: String?, type: Int): Kind? {
        val p = prefs.value
        if (!p.enabled || !ready) return null
        val ph = pageUrl?.let { hostOf(it.lowercase()) }?.takeIf { it.isNotEmpty() }
        if (ph != null && !activeFor(ph)) return null
        val k = engine.match(Req(url, ph, type)) ?: return null
        return when (k) {
            Kind.AD -> if (p.ads) k else null
            Kind.TRACKER -> if (p.trackers) k else null
            Kind.MALWARE -> if (p.malicious) k else null
            Kind.CUSTOM -> k
        }
    }

    /** Halaman utama menuju domain berbahaya (mis. diketik langsung atau lewat tautan). */
    fun isMaliciousPage(url: String): Boolean {
        val p = prefs.value
        return p.enabled && p.malicious && ready && engine.isMalicious(hostOf(url.lowercase()))
    }

    fun record(kind: Kind, type: Int, pageUrl: String?) {
        val bytes = when (type) { T.SCRIPT -> 35_000L; T.IMAGE -> 25_000L; T.STYLE -> 10_000L; T.XHR -> 4_000L; T.SUBDOC -> 60_000L; T.MEDIA -> 300_000L; else -> 8_000L }
        stats.update {
            when (kind) {
                Kind.TRACKER -> it.copy(trackers = it.trackers + 1, bytes = it.bytes + bytes)
                Kind.MALWARE -> it.copy(malware = it.malware + 1, bytes = it.bytes + bytes)
                else -> it.copy(ads = it.ads + 1, bytes = it.bytes + bytes)
            }
        }
        pageUrl?.let { hostOf(it.lowercase()) }?.takeIf { it.isNotEmpty() }?.let { if (seen.add(registrable(it))) protectedSites.value = seen.size }
        if (++sinceFlush >= 25) flush()
    }

    fun recordPopup() = stats.update { it.copy(popups = it.popups + 1) }.also { flush() }
    private fun recordRedirect() = stats.update { it.copy(redirects = it.redirects + 1) }.also { flush() }

    /** true = jangan buka jendela baru sama sekali. */
    fun blockPopupOutright(pageUrl: String?, gesture: Boolean): Boolean {
        val p = prefs.value
        val ph = pageUrl?.let { hostOf(it.lowercase()) }.orEmpty()
        if (!p.enabled || !p.popups || (ph.isNotEmpty() && !activeFor(ph))) return false
        if (ruleFor(ph)?.allowPopups == true) return false
        return !gesture
    }

    /** Untuk pop-up yang dipicu sentuhan pengguna: blokir bila tujuannya iklan/berbahaya (atau lintas-situs pada mode Strict). */
    fun blockPopupTarget(url: String, pageUrl: String?): Boolean {
        val p = prefs.value
        if (!p.enabled || !p.popups || !ready) return false
        val ph = pageUrl?.let { hostOf(it.lowercase()) }.orEmpty()
        if (ph.isNotEmpty() && (!activeFor(ph) || ruleFor(ph)?.allowPopups == true)) return false
        val h = hostOf(url.lowercase())
        return engine.isMalicious(h) || engine.match(Req(url, ph.ifEmpty { null }, T.DOC)) != null ||
            (p.level == Level.STRICT && ph.isNotEmpty() && registrable(h) != registrable(ph))
    }

    /** Navigasi halaman utama otomatis (tanpa sentuhan): iklan/redirect jahat. */
    fun blockNavigation(url: String, pageUrl: String?, gesture: Boolean, isRedirect: Boolean): Boolean {
        val p = prefs.value
        if (!p.enabled || !ready) return false
        val h = hostOf(url.lowercase())
        val ph = pageUrl?.let { hostOf(it.lowercase()) }?.takeIf { it.isNotEmpty() }
        if (ph != null && !activeFor(ph)) return false
        if (p.malicious && engine.isMalicious(h)) { stats.update { it.copy(malware = it.malware + 1) }; flush(); return true }
        if (!p.redirects || gesture) return false
        val bad = engine.match(Req(url, ph, T.DOC)) != null ||
            (p.level == Level.STRICT && !isRedirect && ph != null && registrable(h) != registrable(ph))
        if (bad) recordRedirect()
        return bad
    }

    /** Skema non-web (intent://, market://, ...) tanpa sentuhan = pengalihan menipu. */
    fun blockNonWeb(gesture: Boolean): Boolean {
        val p = prefs.value
        if (!p.enabled || !p.redirects || gesture) return false
        recordRedirect(); return true
    }

    fun blockThirdPartyCookies(pageUrl: String?): Boolean {
        val p = prefs.value
        val ph = pageUrl?.let { hostOf(it.lowercase()) }.orEmpty()
        return p.enabled && p.trackers && (ph.isEmpty() || activeFor(ph))
    }

    // ---------- kosmetik ----------
    private val builtin = listOf(
        "ins.adsbygoogle", ".adsbygoogle", "[id^=\"google_ads_iframe\"]", "[id^=\"div-gpt-ad\"]", "iframe[src*=\"doubleclick.net\"]",
        "iframe[src*=\"googlesyndication.com\"]", "iframe[src*=\"adservice.google.\"]", "a[href*=\"doubleclick.net/\"]",
    )

    fun cosmeticScript(pageUrl: String): String? {
        val p = prefs.value
        if (!p.enabled || !p.cosmetic || !ready) return null
        val host = hostOf(pageUrl.lowercase())
        if (host.isEmpty() || !activeFor(host) || ruleFor(host)?.cosmetic == false) return null
        return scripts.getOrPut(host) {
            val cap = when (p.level) { Level.EASY -> 1500; Level.BALANCED -> 4000; Level.STRICT -> 12000 }
            val css = toCss(builtin + engine.selectors(host, cap))
            val floating = if (p.level == Level.EASY) "" else FLOATING
            "(function(){var C=${JSONObject.quote(css)};function put(){var h=document.head||document.documentElement;if(!h)return false;" +
                "if(!document.getElementById('tl-adblock')){var s=document.createElement('style');s.id='tl-adblock';s.textContent=C;h.appendChild(s);}return true;}" +
                "if(!put())document.addEventListener('DOMContentLoaded',put);$floating})();"
        }
    }

    // ---------- statistik ----------
    private fun loadStats() = AbStats(sp.getLong("s_ads", 0), sp.getLong("s_trk", 0), sp.getLong("s_mal", 0), sp.getLong("s_pop", 0), sp.getLong("s_red", 0), sp.getLong("s_bytes", 0))

    fun flush() {
        sinceFlush = 0
        val s = stats.value
        sp.edit().putLong("s_ads", s.ads).putLong("s_trk", s.trackers).putLong("s_mal", s.malware).putLong("s_pop", s.popups).putLong("s_red", s.redirects).putLong("s_bytes", s.bytes).apply()
    }

    fun resetStats() { stats.value = AbStats(); seen.clear(); protectedSites.value = 0; flush() }

    companion object {
        /** Hanya menyembunyikan elemen melayang/menempel yang namanya jelas iklan; overlay umum (login, cookie) tidak disentuh. */
        private const val FLOATING =
            "var AD=/(^|[-_ ])(ad|ads|advert|advertisement|adslot|sponsor|sponsored|popup-ad|banner-ad)([-_ ]|\$)/i;" +
            "function sweep(){try{var els=document.querySelectorAll('div,aside,section,iframe,ins');for(var i=0;i<els.length&&i<2500;i++){var e=els[i];if(e.__tl)continue;e.__tl=1;" +
            "var n=(e.id||'')+' '+(typeof e.className==='string'?e.className:'');if(!AD.test(n))continue;var p=getComputedStyle(e).position;" +
            "if(p==='fixed'||p==='sticky')e.style.setProperty('display','none','important');}}catch(x){}}" +
            "var t=null;function sched(){if(t)return;t=setTimeout(function(){t=null;sweep();},1000);}" +
            "document.addEventListener('DOMContentLoaded',sweep);window.addEventListener('load',sweep);" +
            "try{new MutationObserver(sched).observe(document.documentElement,{childList:true,subtree:true});}catch(x){}"
    }
}
