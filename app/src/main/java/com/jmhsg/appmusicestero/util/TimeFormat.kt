package com.jmhsg.appmusicestero.util

import java.util.Locale

object TimeFormat {
    fun formatMs(ms: Long): String {
        if (ms <= 0L) return "0:00"
        val totalSeconds = ms / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
        }
    }

    fun formatRemaining(positionMs: Long, durationMs: Long): String {
        if (durationMs <= 0L) return "--:--"
        val remaining = (durationMs - positionMs).coerceAtLeast(0L)
        return "-${formatMs(remaining)}"
    }
}
