package com.turboload.manager.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class IncomingLinkTest {
    @Test fun findsUrlInSharedText() {
        assertEquals(listOf("https://a.com/f.zip"), findUrls("Download this: https://a.com/f.zip."))
        assertEquals(listOf("http://x.org/a", "https://y.org/b.mp4"), findUrls("http://x.org/a, https://y.org/b.mp4"))
        assertEquals(emptyList<String>(), findUrls("no link here"))
        assertEquals(emptyList<String>(), findUrls(null))
    }

    @Test fun splitsCookieAndUserAgentFromHeaders() {
        val (rest, cookie, ua) = splitHeaders(mapOf("cookie" to "a=1", "User-Agent" to "UA", "Referer" to "https://r.com"))
        assertEquals("Referer: https://r.com", rest)
        assertEquals("a=1", cookie)
        assertEquals("UA", ua)
        assertEquals(Triple("", "", ""), splitHeaders(emptyMap()))
    }
}
