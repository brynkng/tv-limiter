package dev.tvlimiter.ui

/** Time left or used, rounded up to the minute: "45 min", "2 h", "1 h 30 min". */
fun formatMinutes(seconds: Long): String {
    val minutes = (seconds.coerceAtLeast(0) + 59) / 60
    return when {
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0L -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}
