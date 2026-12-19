package com.turboload.manager.adblock

import org.junit.Assert.*
import org.junit.Test

class FilterEngineTest {
    private fun engine(vararg lines: String, kind: Kind = Kind.AD) = FilterEngine().also { e -> lines.forEach { e.add(it, kind) } }
    private fun req(url: String, page: String? = "news.example.org", type: Int = T.SCRIPT) = Req(url, page, type)

    @Test fun blocksDomainAnchorAndSubdomains() {
        val e = engine("||ads.example.com^")
        assertEquals(Kind.AD, e.match(req("https://ads.example.com/x.js")))
        assertEquals(Kind.AD, e.match(req("https://sub.ads.example.com/x.js")))
        assertNull(e.match(req("https://example.com/x.js")))
        assertNull(e.match(req("https://notads.example.com/x.js")))
    }

    @Test fun exceptionRuleWins() {
        val e = engine("||cdn.example.net^", "@@||cdn.example.net/allowed/")
        assertEquals(Kind.AD, e.match(req("https://cdn.example.net/ad.js")))
        assertNull(e.match(req("https://cdn.example.net/allowed/ok.js")))
    }

    @Test fun pathPatternWithWildcardAndSeparator() {
        val e = engine("/banner/*/ad^", "|https://track.example.com/pixel|")
        assertNotNull(e.match(req("https://x.com/banner/728/ad?id=1")))
        assertNull(e.match(req("https://x.com/banner/728/adx")))
        assertNotNull(e.match(req("https://track.example.com/pixel")))
        assertNull(e.match(req("https://track.example.com/pixel2")))
    }

    @Test fun thirdPartyOptionOnlyBlocksThirdParty() {
        val e = engine("||metrics.example.com^\$third-party")
        assertNotNull(e.match(req("https://metrics.example.com/a.js", page = "news.example.org")))
        assertNull(e.match(req("https://metrics.example.com/a.js", page = "www.example.com")))
    }

    @Test fun domainOptionAndTypes() {
        val e = engine("||x.example.com^\$script,domain=site.com|~safe.site.com")
        assertNotNull(e.match(req("https://x.example.com/a", page = "site.com", type = T.SCRIPT)))
        assertNull(e.match(req("https://x.example.com/a", page = "safe.site.com", type = T.SCRIPT)))
        assertNull(e.match(req("https://x.example.com/a", page = "other.com", type = T.SCRIPT)))
        assertNull(e.match(req("https://x.example.com/a", page = "site.com", type = T.IMAGE)))
    }

    @Test fun hostsFormatAndPlainDomains() {
        val e = FilterEngine()
        assertTrue(e.add("0.0.0.0 bad.example.net", Kind.MALWARE))
        assertFalse(e.add("127.0.0.1 localhost", Kind.AD))
        assertTrue(e.add("tracker.example.io", Kind.TRACKER))
        assertEquals(Kind.MALWARE, e.match(req("http://bad.example.net/x")))
        assertEquals(Kind.TRACKER, e.match(req("https://tracker.example.io/p.gif")))
        assertTrue(e.isMalicious("a.bad.example.net"))
        assertFalse(e.isMalicious("tracker.example.io"))
    }

    @Test fun unsupportedSyntaxIsSkippedAndCounted() {
        val e = FilterEngine()
        assertFalse(e.add("/ads[0-9]+/", Kind.AD))
        assertFalse(e.add("||a.example.com^\$csp=script-src 'none'", Kind.AD))
        assertFalse(e.add("||a.example.com^\$popup", Kind.AD))
        assertFalse(e.add("example.com#?#div:has-text(Ad)", Kind.AD))
        assertFalse(e.add("example.com##div:has-text(Ad)", Kind.AD))
        assertFalse(e.add("! comment", Kind.AD))
        assertEquals(5, e.skipped)
        assertEquals(0, e.accepted)
    }

    @Test fun neverBlocksTooGenericRules() {
        val e = engine("*", "|", "^", "ad")
        assertNull(e.match(req("https://example.com/page")))
    }

    @Test fun cosmeticSelectorsPerDomainAndExceptions() {
        val e = engine("##.ad-banner", "site.com##.promo", "~site.com##.sticky", "#@#.ad-banner", "other.org#@#.promo")
        assertEquals(listOf(".promo"), e.selectors("site.com", 100))
        assertEquals(listOf(".sticky"), e.selectors("blog.other.org", 100))
        assertEquals(listOf<String>(), engine("##body", "##html").selectors("a.com", 10))
    }

    @Test fun genericCapIsRespectedAndCssIsChunked() {
        val e = FilterEngine()
        (1..60).forEach { e.add("##.ad$it", Kind.AD) }
        assertEquals(10, e.selectors("a.com", 10).size)
        assertEquals(3, toCss((1..60).map { ".a$it" }.take(60)).lines().size)
    }

    @Test fun thirdPartyHeuristic() {
        assertEquals("example.co.uk", registrable("www.example.co.uk"))
        assertEquals("example.com", registrable("a.b.example.com"))
        assertFalse(Req("https://cdn.example.com/x", "www.example.com", T.SCRIPT).thirdParty)
        assertTrue(Req("https://ads.other.com/x", "www.example.com", T.SCRIPT).thirdParty)
    }
}
