package com.turboload.manager.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SniffTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun ext(vararg bytes: Int) = Names.sniffExt(tmp.newFile().apply { writeBytes(ByteArray(bytes.size) { bytes[it].toByte() } + ByteArray(16)) })

    @Test fun recognisesCommonFormats() {
        assertEquals("zip", ext(0x50, 0x4B, 3, 4))
        assertEquals("rar", ext(0x52, 0x61, 0x72, 0x21))
        assertEquals("7z", ext(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C))
        assertEquals("pdf", ext(0x25, 0x50, 0x44, 0x46))
        assertEquals("mp4", ext(0, 0, 0, 0x18, 0x66, 0x74, 0x79, 0x70))
        assertEquals("gz", ext(0x1F, 0x8B, 8, 0))
        assertEquals("jpg", ext(0xFF, 0xD8, 0xFF, 0xE0))
    }

    @Test fun unknownContentGivesNull() {
        assertNull(ext(1, 2, 3, 4, 5))
    }
}
