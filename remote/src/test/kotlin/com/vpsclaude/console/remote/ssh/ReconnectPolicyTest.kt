package com.vpsclaude.console.remote.ssh

import org.junit.Assert.assertEquals
import org.junit.Test

class ReconnectPolicyTest {
    @Test fun `delays double up to the cap`() {
        val p = ReconnectPolicy(initialDelayMs = 1_000, maxDelayMs = 30_000, multiplier = 2.0, maxAttempts = 8)
        assertEquals(listOf(1_000L, 2_000, 4_000, 8_000, 16_000, 30_000, 30_000, 30_000), (1..8).map(p::delayFor))
    }
}
