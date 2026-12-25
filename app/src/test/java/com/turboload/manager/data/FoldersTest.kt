package com.turboload.manager.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FoldersTest {
    @Test fun byExtension() {
        assertEquals("Compressed", Folders.of("a.RAR", null))
        assertEquals("Compressed", Folders.of("a.tar.gz", null))
        assertEquals("Videos", Folders.of("x.mkv", "application/octet-stream"))
        assertEquals("Music", Folders.of("x.opus", null))
        assertEquals("Photos", Folders.of("x.jpeg", null))
        assertEquals("Programs", Folders.of("x.apk", null))
        assertEquals("Subtitles", Folders.of("x.vtt", null))
        assertEquals("Torrents", Folders.of("x.torrent", null))
        assertEquals("Documents", Folders.of("x.epub", null))
    }

    @Test fun fallbacksAndOthers() {
        assertEquals("Videos", Folders.of("noext", "video/mp4"))
        assertEquals("Others", Folders.of("noext", "application/octet-stream"))
        assertEquals("Others", Folders.of("x.xyz", null))
        assertEquals(10, Folders.NAMES.size)
    }

    @Test fun generalIsNeverAutomatic() {
        assertEquals(false, listOf("a.zip", "a.pdf", "a.bin", "a").any { Folders.of(it, null) == "General" })
    }
}
