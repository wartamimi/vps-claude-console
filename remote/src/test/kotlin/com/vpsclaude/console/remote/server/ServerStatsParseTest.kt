package com.vpsclaude.console.remote.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ServerStatsParseTest {
    @Test fun `parses proc and df output`() {
        val s = ServerProbe.parseStats(
            """
            0.52 0.40 0.31 1/234 5678
            MemTotal:        2014560 kB
            MemAvailable:    1203456 kB
            /dev/vda1         41152736 10123456  31012345  25% /
            123456.78 234567.89
            """.trimIndent(),
        )
        assertNotNull(s)
        assertEquals(0.52, s!!.load1, 1e-9)
        assertEquals(2014560L * 1024, s.memTotalBytes)
        assertEquals(31012345L * 1024, s.diskAvailableBytes)
        assertEquals(123456L, s.uptimeSeconds)
    }
}
