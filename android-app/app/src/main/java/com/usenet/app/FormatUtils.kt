package com.usenet.app

import java.util.Locale
import kotlin.math.ceil

object FormatUtils {

    fun humanReadable(bytes: Long): String {
        var value = bytes.toDouble()
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        for (unit in units) {
            if (value < 1024.0 || unit == "TB") {
                return String.format(Locale.US, "%.2f %s", value, unit)
            }
            value /= 1024.0
        }
        return String.format(Locale.US, "%.2f B", value)
    }

    /** Rounds UP to 2 decimal places so Remaining never drops faster than actual usage */
    fun humanReadableCeil(bytes: Long): String {
        var value = bytes.toDouble()
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        for (unit in units) {
            if (value < 1024.0 || unit == "TB") {
                val roundedUp = ceil(value * 100.0) / 100.0
                return String.format(Locale.US, "%.2f %s", roundedUp, unit)
            }
            value /= 1024.0
        }
        return String.format(Locale.US, "%.2f B", value)
    }

    fun humanReadableGB(bytes: Long): String {
        val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.4f GB", gb)
    }

    fun humanReadableGBCeil(bytes: Long): String {
        val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val roundedUp = ceil(gb * 100.0) / 100.0
        return String.format(Locale.US, "%.2f GB", roundedUp)
    }

    fun formatEta(seconds: Double): String {
        if (seconds <= 0.0 || seconds.isNaN() || seconds.isInfinite()) {
            return "--"
        }
        val totalSec = ceil(seconds).toLong()
        val hours = totalSec / 3600
        val mins = (totalSec % 3600) / 60
        val secs = totalSec % 60
        return when {
            hours > 0 -> String.format(Locale.US, "%dh %02dm", hours, mins)
            mins > 0 -> String.format(Locale.US, "%dm %02ds", mins, secs)
            else -> String.format(Locale.US, "%ds", secs)
        }
    }
}
