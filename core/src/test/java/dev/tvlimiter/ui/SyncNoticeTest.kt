package dev.tvlimiter.ui

import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncNoticeTest {
    private val zone = ZoneId.of("America/Denver")
    private fun at(text: String) = ZonedDateTime.parse(text).toInstant().toEpochMilli()
    private val now = at("2026-11-29T15:00:00-07:00[America/Denver]")

    private fun saved(text: String) = SyncNotice.lastSaved(at(text), now, zone, Locale.US)

    @Test
    fun `before the first sync it says nothing was saved yet`() {
        assertEquals("Not saved to the account yet.", SyncNotice.lastSaved(null, now, zone, Locale.US))
    }

    @Test
    fun `it says today, yesterday, or the date, with the time`() {
        assertEquals("Last saved today at 2:58 PM.", saved("2026-11-29T14:58:00-07:00[America/Denver]"))
        assertEquals("Last saved yesterday at 9:05 AM.", saved("2026-11-28T09:05:00-07:00[America/Denver]"))
        assertEquals("Last saved Nov 20 at 8:00 PM.", saved("2026-11-20T20:00:00-07:00[America/Denver]"))
        assertEquals("Last saved Dec 30, 2025 at 8:00 PM.", saved("2025-12-30T20:00:00-07:00[America/Denver]"))
    }

    @Test
    fun `the passkey notice names the day it was changed`() {
        assertEquals(
            "The parent passkey was changed in the TubeGuard app on Nov 27.",
            SyncNotice.passkeyChanged(at("2026-11-27T20:00:00-07:00[America/Denver]"), zone, Locale.US),
        )
    }
}
