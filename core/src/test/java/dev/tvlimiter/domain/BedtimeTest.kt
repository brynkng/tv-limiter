package dev.tvlimiter.domain

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BedtimeTest {
    // 2026-11-30 is a Monday.
    private fun at(text: String) = LocalDateTime.parse(text)

    private val weeknights = Bedtime(
        windowsByDay = listOf(
            BedtimeWindow(20 * 60, 7 * 60), // Monday
            BedtimeWindow(20 * 60, 7 * 60),
            BedtimeWindow(20 * 60, 7 * 60),
            BedtimeWindow(20 * 60, 7 * 60),
            BedtimeWindow(21 * 60 + 30, 8 * 60), // Friday
            null, // Saturday: no bedtime
            BedtimeWindow(60, 9 * 60), // Sunday: 1:00 AM, after midnight
        ),
        enabled = true,
    )

    @Test
    fun `a night runs from the evening to the next morning`() {
        val span = BedtimeSchedule.span(BedtimeWindow(20 * 60, 7 * 60), LocalDate.parse("2026-11-30"))!!
        assertEquals(at("2026-11-30T20:00"), span.start)
        assertEquals(at("2026-12-01T07:00"), span.end)
    }

    @Test
    fun `a bedtime after midnight falls on the next morning`() {
        val span = BedtimeSchedule.span(BedtimeWindow(60, 9 * 60), LocalDate.parse("2026-12-06"))!!
        assertEquals(at("2026-12-07T01:00"), span.start)
        assertEquals(at("2026-12-07T09:00"), span.end)
    }

    @Test
    fun `it is bedtime from the start up to but not including the end`() {
        assertNull(BedtimeSchedule.current(weeknights, at("2026-11-30T19:59")))
        assertEquals(at("2026-11-30T20:00"), BedtimeSchedule.current(weeknights, at("2026-11-30T20:00"))?.start)
        assertEquals(at("2026-12-01T07:00"), BedtimeSchedule.current(weeknights, at("2026-12-01T06:59"))?.end)
        assertNull(BedtimeSchedule.current(weeknights, at("2026-12-01T07:00")))
    }

    @Test
    fun `last night's bedtime still counts after midnight`() {
        // Friday night's bedtime runs into Saturday, which has none of its own.
        assertEquals(at("2026-12-05T08:00"), BedtimeSchedule.current(weeknights, at("2026-12-05T02:00"))?.end)
        assertNull(BedtimeSchedule.current(weeknights, at("2026-12-05T21:00")))
    }

    @Test
    fun `each weekday uses its own window`() {
        assertNull(BedtimeSchedule.current(weeknights, at("2026-12-04T21:00")))
        assertTrue(BedtimeSchedule.current(weeknights, at("2026-12-04T21:30")) != null)
        // Sunday's bedtime is 1:00 AM, so Sunday at 11 PM is still free.
        assertNull(BedtimeSchedule.current(weeknights, at("2026-12-06T23:00")))
        assertTrue(BedtimeSchedule.current(weeknights, at("2026-12-07T01:30")) != null)
    }

    @Test
    fun `bedtime turned off never locks`() {
        assertNull(BedtimeSchedule.current(weeknights.copy(enabled = false), at("2026-11-30T22:00")))
    }

    @Test
    fun `a window that ends before it starts is ignored`() {
        assertNull(BedtimeSchedule.span(BedtimeWindow(60, 30), LocalDate.parse("2026-11-30")))
    }

    @Test
    fun `staying on lifts bedtime until that moment`() {
        val now = at("2026-11-30T20:10")
        assertNull(BedtimeSchedule.locking(weeknights, at("2026-11-30T20:30"), now))
        assertTrue(BedtimeSchedule.locking(weeknights, at("2026-11-30T20:30"), at("2026-11-30T20:30")) != null)
        assertTrue(BedtimeSchedule.locking(weeknights, null, now) != null)
    }

    @Test
    fun `more time adds on top of time already given and stops at the morning`() {
        val now = at("2026-11-30T20:10")
        val span = BedtimeSchedule.current(weeknights, now)!!
        assertEquals(at("2026-11-30T20:25"), BedtimeSchedule.stayOnUntil(GrantChoice.PLUS_15, span, null, now))
        assertEquals(at("2026-11-30T20:55"), BedtimeSchedule.stayOnUntil(GrantChoice.PLUS_30, span, at("2026-11-30T20:25"), now))
        // Time given earlier that has already run out starts from now.
        assertEquals(at("2026-11-30T21:10"), BedtimeSchedule.stayOnUntil(GrantChoice.PLUS_60, span, at("2026-11-30T20:00"), now))
        assertEquals(span.end, BedtimeSchedule.stayOnUntil(GrantChoice.REST_OF_DAY, span, null, now))
        assertEquals(span.end, BedtimeSchedule.stayOnUntil(GrantChoice.PLUS_60, span, null, at("2026-12-01T06:30")))
    }

    @Test
    fun `the status says when the next bedtime is`() {
        assertEquals("Off", BedtimeSchedule.status(weeknights.copy(enabled = false), null, at("2026-11-30T12:00")).text)
        assertEquals("Tonight 8:00 PM to 7:00 AM", BedtimeSchedule.status(weeknights, null, at("2026-11-30T12:00")).text)
        // Saturday has none, so Sunday's comes next. Its 1:00 AM start still belongs to Sunday night.
        assertEquals("Tomorrow 1:00 AM to 9:00 AM", BedtimeSchedule.status(weeknights, null, at("2026-12-05T12:00")).text)
        assertEquals("Tonight 1:00 AM to 9:00 AM", BedtimeSchedule.status(weeknights, null, at("2026-12-06T23:00")).text)
        assertEquals("Friday 9:30 PM to 8:00 AM", BedtimeSchedule.status(weeknights.copy(windowsByDay = List(4) { null } + weeknights.windowsByDay.drop(4)), null, at("2026-11-30T12:00")).text)
        assertEquals("No bedtime this week", BedtimeSchedule.status(Bedtime(List(7) { null }, enabled = true), null, at("2026-11-30T12:00")).text)
    }

    @Test
    fun `the status says when the TV is locked or staying on`() {
        val locked = BedtimeSchedule.status(weeknights, null, at("2026-11-30T21:00"))
        assertEquals("Locked until 7:00 AM", locked.text)
        assertTrue(locked.locked)
        val stayingOn = BedtimeSchedule.status(weeknights, at("2026-11-30T21:30"), at("2026-11-30T21:00"))
        assertEquals("Staying on until 9:30 PM, then locked until 7:00 AM", stayingOn.text)
        assertFalse(stayingOn.locked)
    }
}
