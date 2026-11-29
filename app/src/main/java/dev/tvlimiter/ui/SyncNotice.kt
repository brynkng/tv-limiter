package dev.tvlimiter.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What Settings says about the TubeGuard account's copy of this TV's settings. */
object SyncNotice {
    const val KEPT = "Settings are kept in your TubeGuard account, and changes reach this TV within a few minutes while it is on."

    /** Shown once in Settings after a parent set a new parent passkey in the TubeGuard app. */
    fun passkeyChanged(atMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val day = Instant.ofEpochMilli(atMs).atZone(zone).format(DateTimeFormatter.ofPattern("MMM d", locale))
        return "The parent passkey was changed in the TubeGuard app on $day."
    }

    /** "Last saved today at 3:05 PM", "Last saved yesterday at 9:10 AM", "Last saved Nov 27 at 8:00 PM", or that nothing was saved yet. */
    fun lastSaved(lastSyncedAtMs: Long?, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        if (lastSyncedAtMs == null) return "Not saved to the account yet."
        val at = Instant.ofEpochMilli(lastSyncedAtMs).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val time = at.format(DateTimeFormatter.ofPattern("h:mm a", locale))
        val day = when (at.toLocalDate()) {
            today -> "today"
            today.minusDays(1) -> "yesterday"
            else -> at.format(DateTimeFormatter.ofPattern(if (at.year == today.year) "MMM d" else "MMM d, yyyy", locale))
        }
        return "Last saved $day at $time."
    }
}
