package com.rwstore.app.ui

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object FormatUtils {

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatRelativeIsoDate(isoDate: String): String {
        if (isoDate.isBlank()) return ""
        return runCatching {
            val instant = Instant.parse(isoDate)
            formatRelativeInstant(instant)
        }.getOrDefault(isoDate.take(10))
    }

    fun formatRelativeEpochMs(epochMs: Long): String {
        if (epochMs <= 0L) return "Never"
        return formatRelativeInstant(Instant.ofEpochMilli(epochMs))
    }

    private fun formatRelativeInstant(instant: Instant): String {
        val duration = Duration.between(instant, Instant.now())
        val seconds = duration.seconds
        return when {
            seconds < 60 -> "Just now"
            seconds < 3600 -> "${seconds / 60}m ago"
            seconds < 86_400 -> "${seconds / 3600}h ago"
            seconds < 2_592_000 -> "${seconds / 86_400}d ago"
            else -> DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
                .withZone(ZoneId.systemDefault())
                .format(instant)
        }
    }

    fun formatResetTime(resetEpochSec: Long): String {
        return runCatching {
            DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochSecond(resetEpochSec))
        }.getOrDefault("")
    }
}
