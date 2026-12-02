package com.vpsclaude.console.remote.ssh

import kotlin.math.min
import kotlin.math.pow

/** Exponential backoff with a cap and a retry limit. */
data class ReconnectPolicy(
    val initialDelayMs: Long = 1_000,
    val maxDelayMs: Long = 30_000,
    val multiplier: Double = 2.0,
    val maxAttempts: Int = 8,
) {
    /** Delay before attempt number [attempt] (1-based). */
    fun delayFor(attempt: Int): Long {
        require(attempt >= 1)
        val raw = initialDelayMs * multiplier.pow(attempt - 1)
        return min(raw, maxDelayMs.toDouble()).toLong()
    }
}
