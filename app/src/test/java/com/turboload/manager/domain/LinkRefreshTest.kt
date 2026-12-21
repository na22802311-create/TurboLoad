package com.turboload.manager.domain

import com.turboload.manager.data.DownloadEntity
import com.turboload.manager.data.LinkInfo
import com.turboload.manager.R
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkRefreshTest {
    // Unduhan lama yang gagal HTTP 403 di 91%: link kedaluwarsa, token berbeda, file sama.
    private val old = DownloadEntity(
        id = 1, url = "https://cdn1.files-host.com/engine/download/01/16483/abc.mp4?t=OLD",
        fileName = "Video_480p.mp4", totalBytes = 727_400_000, downloadedBytes = 661_000_000,
        resumable = true, probed = true, etag = "\"e1\"", headers = "Referer: https://allison.example/watch/16483",
    )

    private fun info(size: Long = 727_400_000, ranges: Boolean = true, etag: String? = "\"e1\"", name: String = "Video_480p.mp4") =
        LinkInfo(name, size, "video/mp4", ranges, etag)

    private fun cand(url: String = "https://cdn9.files-host.com/engine/download/01/16483/abc.mp4?t=NEW", page: String = "https://allison.example/watch/16483") =
        old.copy(url = url, headers = "Referer: $page")

    @Test fun readsSourcePageFromReferer() {
        assertEquals("https://allison.example/watch/16483", old.pageUrl)
        assertNull(old.copy(headers = "Accept: */*").pageUrl)
        assertNull(old.copy(headers = "").pageUrl)
    }

    @Test fun sameFileWithNewTokenMatches() {
        assertNull(linkMismatch(old, cand(), info()))
    }

    @Test fun differentSizeIsRejectedEvenWithSameName() {
        assertEquals(R.string.rl_err_size, linkMismatch(old, cand(), info(size = 500_000_000))!!.res)
    }

    @Test fun serverWithoutRangeIsRejectedWhenOldOneResumed() {
        assertEquals(R.string.rl_err_range, linkMismatch(old, cand(), info(ranges = false))!!.res)
    }

    @Test fun differentEtagIsRejected() {
        assertEquals(R.string.rl_err_etag, linkMismatch(old, cand(), info(etag = "\"zzz\""))!!.res)
    }

    @Test fun withoutEtagNeedsTwoSignalsAndNameAloneIsNotEnough() {
        val noEtag = old.copy(etag = null)
        val stranger = cand(url = "https://other.net/zzz.mp4", page = "https://elsewhere.org/")
        assertNotNull(linkMismatch(noEtag, stranger, info(etag = null)))
        assertNull(linkMismatch(noEtag, cand(), info(etag = null)))
    }
}
