package com.turboload.manager.adblock

/*
 * Mesin filter murni Kotlin (tanpa API Android) agar bisa diuji unit.
 *
 * Sintaks yang DIDUKUNG (subset Adblock Plus / uBlock):
 *  - ||domain^, |awal, akhir|, wildcard *, pemisah ^, @@ pengecualian
 *  - opsi: third-party / ~third-party, domain=a|~b, tipe (script, image, stylesheet, xmlhttprequest, subdocument,
 *    media, font, other, ...), important, match-case (diabaikan)
 *  - format hosts ("0.0.0.0 domain") dan daftar domain polos
 *  - kosmetik: ##selector, domain##selector, #@#selector
 * TIDAK didukung (baris dilewati dan dihitung): aturan regex /.../, $csp/$redirect/$removeparam/$popup/dst,
 * #?#, #$#, +js(...), :has-text(...), :xpath(...) dan ekstensi uBlock/AdGuard lainnya.
 */

enum class Kind { AD, TRACKER, MALWARE, CUSTOM }

object T {
    const val SCRIPT = 1; const val IMAGE = 2; const val STYLE = 4; const val XHR = 8; const val SUBDOC = 16
    const val MEDIA = 32; const val FONT = 64; const val OTHER = 128; const val DOC = 256; const val ALL = 511
    val names = mapOf(
        "script" to SCRIPT, "image" to IMAGE, "stylesheet" to STYLE, "css" to STYLE, "xmlhttprequest" to XHR, "xhr" to XHR,
        "subdocument" to SUBDOC, "frame" to SUBDOC, "media" to MEDIA, "font" to FONT, "object" to OTHER, "ping" to OTHER,
        "websocket" to OTHER, "other" to OTHER, "beacon" to OTHER, "document" to DOC, "doc" to DOC,
    )
}

class Req(url: String, val pageHost: String?, val type: Int) {
    val url = url.lowercase()
    val host = hostOf(this.url)
    val thirdParty = pageHost != null && registrable(host) != registrable(pageHost)
}

fun hostOf(url: String): String {
    val s = url.indexOf("://")
    if (s < 0) return ""
    var e = url.length
    for (c in "/?#") { val i = url.indexOf(c, s + 3); if (i in 0 until e) e = i }
    return url.substring(s + 3, e).substringAfterLast('@').substringBefore(':').lowercase().trimEnd('.')
}

private val SLD = setOf("co", "com", "net", "org", "gov", "edu", "ac", "or", "go", "web", "my", "ne", "sch")

/** Perkiraan eTLD+1 tanpa Public Suffix List: cukup untuk membedakan pihak pertama/ketiga di kasus umum. */
fun registrable(h: String): String {
    if (h.all { it.isDigit() || it == '.' }) return h
    val p = h.split('.')
    if (p.size <= 2) return h
    return if (p.last().length == 2 && p[p.size - 2] in SLD) p.takeLast(3).joinToString(".") else p.takeLast(2).joinToString(".")
}

fun domainMatch(host: String, d: String) = host == d || host.endsWith(".$d")

private fun suffixes(host: String): Sequence<String> = generateSequence(host.takeIf { it.contains('.') }) { h ->
    h.substringAfter('.', "").takeIf { it.contains('.') }
}

class NetRule(
    val kind: Kind, private val pattern: String, private val hostAnchor: Boolean, private val startAnchor: Boolean,
    private val endAnchor: Boolean, private val third: Boolean?, private val types: Int,
    private val inc: List<String>, private val exc: List<String>,
) {
    private var rx: Regex? = null

    fun matches(r: Req): Boolean {
        if (third != null && third != r.thirdParty) return false
        if (types != 0 && (types and r.type) == 0) return false
        if (inc.isNotEmpty() || exc.isNotEmpty()) {
            val ph = r.pageHost
            if (ph != null && exc.any { domainMatch(ph, it) }) return false
            if (inc.isNotEmpty() && (ph == null || inc.none { domainMatch(ph, it) })) return false
        }
        return (rx ?: compile().also { rx = it }).containsMatchIn(r.url)
    }

    private fun compile(): Regex {
        val sb = StringBuilder(if (hostAnchor) "^[a-z][a-z0-9+.-]*://(?:[^/?#]*\\.)?" else if (startAnchor) "^" else "")
        for (c in pattern) when (c) {
            '*' -> sb.append(".*")
            '^' -> sb.append("(?:[^a-z0-9_.%-]|\$)")
            '.', '+', '?', '(', ')', '[', ']', '{', '}', '|', '\\', '$' -> sb.append('\\').append(c)
            else -> sb.append(c)
        }
        if (endAnchor) sb.append('$')
        return Regex(sb.toString())
    }
}

private class Index {
    val map = HashMap<String, ArrayList<NetRule>>()
    val loose = ArrayList<NetRule>()
    fun add(r: NetRule, token: String?) { if (token == null) loose.add(r) else map.getOrPut(token) { ArrayList() }.add(r) }
    fun find(r: Req, tokens: List<String>): NetRule? {
        for (t in tokens) map[t]?.let { l -> for (x in l) if (x.matches(r)) return x }
        for (x in loose) if (x.matches(r)) return x
        return null
    }
}

class FilterEngine {
    private val blockHosts = HashMap<String, Kind>()
    private val allowHosts = HashSet<String>()
    private val block = Index()
    private val allow = Index()
    private val generic = LinkedHashSet<String>()
    private val genericEx = HashSet<String>()
    private val byDomain = HashMap<String, ArrayList<String>>()
    private val cosEx = HashMap<String, HashSet<String>>()
    var accepted = 0; private set
    var skipped = 0; private set

    /** @return true jika baris dipakai; komentar dan baris kosong tidak dihitung sebagai dilewati. */
    fun add(raw: String, kind: Kind): Boolean {
        val line = raw.trim()
        if (line.isEmpty() || line[0] == '!' || line[0] == '[') return false
        if (line[0] == '#' && !line.startsWith("##") && !line.startsWith("#@#")) return false // komentar hosts
        val ok = if (UNSUPPORTED_COSMETIC.containsMatchIn(line)) false else COSMETIC.matchEntire(line)?.let { cosmetic(it) } ?: network(line, kind)
        if (ok) accepted++ else skipped++
        return ok
    }

    private fun cosmetic(m: MatchResult): Boolean {
        val (doms, op, selRaw) = m.destructured
        val sel = selRaw.trim()
        if (sel.isEmpty() || UNSUPPORTED_SELECTOR.any { sel.contains(it) } || sel.contains('{') || sel.contains('}') || sel.length > 300) return false
        if (sel == "html" || sel == "body" || sel == "*") return false
        val d = doms.split(',').filter { it.isNotBlank() }
        val pos = d.filter { !it.startsWith("~") }
        val neg = d.filter { it.startsWith("~") }.map { it.substring(1) }
        if (op == "#@#") {
            if (pos.isEmpty()) genericEx.add(sel) else pos.forEach { cosEx.getOrPut(it) { HashSet() }.add(sel) }
        } else if (pos.isEmpty()) {
            generic.add(sel); neg.forEach { cosEx.getOrPut(it) { HashSet() }.add(sel) }
        } else pos.forEach { byDomain.getOrPut(it) { ArrayList() }.add(sel) }
        return true
    }

    private fun network(line0: String, kind: Kind): Boolean {
        var l = line0
        var ex = false
        if (l.startsWith("@@")) { ex = true; l = l.substring(2) }
        HOSTS.matchEntire(l)?.let { m ->
            val h = m.groupValues[1].lowercase()
            if (h in HOSTS_SKIP || !h.contains('.')) return false
            blockHosts.putIfAbsent(h, kind); return true
        }
        var optStr = ""
        if (!l.startsWith("/")) { val di = l.lastIndexOf('$'); if (di >= 0) { optStr = l.substring(di + 1); l = l.substring(0, di) } }
        if (l.length > 2 && l.startsWith("/") && l.endsWith("/")) return false // regex
        val o = parseOpts(optStr) ?: return false
        var p = l.lowercase()
        val plain = DOMAIN_ONLY.matches(p)
        var hostA = false; var startA = false; var endA = false
        if (p.startsWith("||")) { hostA = true; p = p.substring(2) } else if (p.startsWith("|")) { startA = true; p = p.substring(1) }
        if (p.endsWith("|")) { endA = true; p = p.dropLast(1) }
        if (p.replace("*", "").replace("^", "").length < 3) return false // terlalu umum
        val hostOnly = (hostA && HOST_BODY.matches(p)) || plain
        if (hostOnly && o.third == null && o.types == 0 && o.inc.isEmpty() && o.exc.isEmpty()) {
            val h = p.trimEnd('^')
            if (ex) allowHosts.add(h) else blockHosts.putIfAbsent(h, kind)
            return true
        }
        val rule = NetRule(kind, p, hostA, startA, endA, o.third, o.types, o.inc, o.exc)
        (if (ex) allow else block).add(rule, token(p, hostA, startA, endA))
        return true
    }

    private class Opts(var third: Boolean? = null, var types: Int = 0, var inc: List<String> = emptyList(), var exc: List<String> = emptyList())

    private fun parseOpts(s: String): Opts? {
        val o = Opts()
        var neg = 0
        for (p in s.split(',')) {
            val t = p.trim().lowercase()
            if (t.isEmpty()) continue
            when {
                t == "third-party" || t == "3p" -> o.third = true
                t == "~third-party" || t == "~3p" || t == "first-party" || t == "1p" -> o.third = false
                t.startsWith("domain=") -> {
                    val d = t.substring(7).split('|').filter { it.isNotEmpty() }
                    o.inc = d.filter { !it.startsWith("~") }; o.exc = d.filter { it.startsWith("~") }.map { it.substring(1) }
                }
                t == "important" || t == "match-case" || t == "all" -> {}
                t.startsWith("~") && T.names.containsKey(t.substring(1)) -> neg = neg or T.names.getValue(t.substring(1))
                T.names.containsKey(t) -> o.types = o.types or T.names.getValue(t)
                else -> return null
            }
        }
        if (o.types == 0 && neg != 0) o.types = T.ALL and neg.inv()
        return o
    }

    private fun isTok(c: Char) = c in 'a'..'z' || c in '0'..'9' || c == '%'

    /** Token terpanjang yang pasti utuh di URL (tidak terpotong wildcard/tepi bebas) untuk indeks. */
    private fun token(p: String, hostA: Boolean, startA: Boolean, endA: Boolean): String? {
        var best: String? = null
        var i = 0
        while (i < p.length) {
            if (!isTok(p[i])) { i++; continue }
            var j = i
            while (j < p.length && isTok(p[j])) j++
            val leftOk = if (i == 0) (hostA || startA) else p[i - 1] != '*'
            val rightOk = if (j == p.length) endA else p[j] != '*'
            if (leftOk && rightOk && j - i >= 2 && (best == null || j - i > best.length)) best = p.substring(i, j)
            i = j
        }
        return best
    }

    /** Kind jika permintaan harus diblokir, null jika diizinkan. */
    fun match(r: Req): Kind? {
        if (r.host.isEmpty()) return null
        val toks = TOKEN.findAll(r.url).map { it.value }.filter { it.length >= 2 }.distinct().toList()
        for (h in suffixes(r.host)) if (h in allowHosts) return null
        if (allow.find(r, toks) != null) return null
        for (h in suffixes(r.host)) blockHosts[h]?.let { return it }
        return block.find(r, toks)?.kind
    }

    /** Domain ini ada di daftar berbahaya (kind MALWARE)? Dipakai untuk navigasi halaman utama. */
    fun isMalicious(host: String): Boolean = suffixes(host.lowercase()).any { blockHosts[it] == Kind.MALWARE && it !in allowHosts }

    /** Selektor penyembunyi untuk satu situs: spesifik-domain + generik (dibatasi [genericCap]). */
    fun selectors(pageHost: String, genericCap: Int): List<String> {
        val ph = pageHost.lowercase()
        val exempt = HashSet<String>()
        val out = ArrayList<String>()
        val doms = suffixes(ph).toList().ifEmpty { listOf(ph) }
        doms.forEach { d -> cosEx[d]?.let(exempt::addAll) }
        doms.forEach { d -> byDomain[d]?.forEach { if (it !in exempt) out.add(it) } }
        var n = 0
        for (s in generic) { if (n >= genericCap) break; if (s !in genericEx && s !in exempt) { out.add(s); n++ } }
        return out
    }

    val genericCount get() = generic.size

    companion object {
        private val COSMETIC = Regex("^([a-z0-9.,~*_-]*)(#@#|##)(.+)$", RegexOption.IGNORE_CASE)
        private val UNSUPPORTED_COSMETIC = Regex("#@?[?\$%]+#|\\+js\\(")
        private val UNSUPPORTED_SELECTOR = listOf(":has-text(", ":-abp-", ":xpath(", ":matches-css", ":contains(", ":upward(", ":remove(", ":style(", ":nth-ancestor", ":min-text-length", ":watch-attr", ":others(")
        private val HOSTS = Regex("^(?:0\\.0\\.0\\.0|127\\.0\\.0\\.1|::1?)\\s+(\\S+)(?:\\s+#.*)?$")
        private val HOSTS_SKIP = setOf("localhost", "localhost.localdomain", "local", "broadcasthost", "ip6-localhost", "ip6-loopback", "0.0.0.0")
        private val DOMAIN_ONLY = Regex("^[a-z0-9][a-z0-9-]*(\\.[a-z0-9-]+)*\\.[a-z]{2,}$")
        private val HOST_BODY = Regex("^[a-z0-9.-]+\\^?$")
        private val TOKEN = Regex("[a-z0-9%]+")
    }
}

/** CSS penyembunyi: dikelompokkan per 25 selektor agar satu selektor rusak tidak membatalkan semuanya. */
fun toCss(selectors: List<String>): String =
    selectors.chunked(25).joinToString("\n") { it.joinToString(",") + "{display:none!important}" }
