package com.vpsclaude.console.core.common

import android.text.format.DateUtils
import java.text.DecimalFormat
import kotlin.math.log10
import kotlin.math.pow

object Formatting {
    fun relativeTime(epochMillis: Long?, now: Long = System.currentTimeMillis()): String? =
        epochMillis?.let { DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS).toString() }

    fun bytes(size: Long): String {
        if (size <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val group = (log10(size.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        return DecimalFormat("#,##0.#").format(size / 1024.0.pow(group)) + " " + units[group]
    }

    fun uptime(seconds: Long): String {
        val d = seconds / 86_400
        val h = (seconds % 86_400) / 3_600
        val m = (seconds % 3_600) / 60
        return when {
            d > 0 -> "${d}d ${h}h"
            h > 0 -> "${h}h ${m}m"
            else -> "${m}m"
        }
    }
}
