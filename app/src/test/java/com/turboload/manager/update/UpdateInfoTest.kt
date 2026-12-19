package com.turboload.manager.update

import org.junit.Assert.*
import org.junit.Test

class UpdateInfoTest {
    @Test fun comparesSemver() {
        assertTrue(isNewer("v0.0.2", "0.0.1"))
        assertTrue(isNewer("v0.1.0", "0.0.9"))
        assertTrue(isNewer("v1.0.0", "0.9.9"))
        assertFalse(isNewer("v0.0.1", "0.0.1"))
        assertFalse(isNewer("v0.0.1", "0.0.2"))
        assertFalse(isNewer("build-3", "0.0.1"))
    }

    @Test fun parsesChecksumFile() {
        val h = "a".repeat(64)
        assertEquals(h, parseChecksum("$h  TurboLoad-v0.0.2.apk\n"))
        assertEquals(h, parseChecksum(h.uppercase()))
        assertNull(parseChecksum("not a checksum"))
        assertNull(parseChecksum("a".repeat(63)))
    }
}
