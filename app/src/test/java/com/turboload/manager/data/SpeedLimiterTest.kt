package com.turboload.manager.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedLimiterTest {
    @Test fun unlimitedGrantsEverything() {
        val l = SpeedLimiter { 0 }
        assertEquals(65536, l.tryTake(65536))
    }

    @Test fun limitIsSharedAndBounded() {
        val l = SpeedLimiter { 100_000 }
        Thread.sleep(300)
        var got = 0L
        val end = System.nanoTime() + 1_000_000_000L
        while (System.nanoTime() < end) got += l.tryTake(65536) // satu pembatas = satu anggaran, berapa pun koneksinya
        // 1 detik * 100 KB/s + lonjakan awal maksimal 0,25 detik
        assertTrue("got $got", got <= 100_000 + 25_000 + 4096)
        assertTrue("got $got", got >= 80_000)
    }

    @Test fun limitChangeAppliesImmediately() {
        var lim = 1_000L
        val l = SpeedLimiter { lim }
        assertEquals(0, l.tryTake(65536)) // anggaran awal kosong, 1 KB/s belum cukup 1 potong
        lim = 0
        assertEquals(65536, l.tryTake(65536))
    }
}
