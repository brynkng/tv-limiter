package dev.tvlimiter.domain

import java.time.DayOfWeek
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeUpTest {
    private val youtube = "com.google.android.youtube.tv"
    private val appLimit = Limit.newAppLimit(youtube).copy(minutesByDay = List(7) { 60 })
    private val tvLimit = Limit.defaultWholeTv().copy(enabled = true, minutesByDay = List(7) { 120 })
    private val tuesdayAfternoon = LocalDateTime.of(2026, 12, 1, 15, 0)
    private val noBedtime = Bedtime(enabled = false)

    private fun usage(youtubeSeconds: Long, tvSeconds: Long = youtubeSeconds, grants: Map<String, Int> = emptyMap()) =
        DayUsage(date = "2026-12-01", secondsByPackage = mapOf(youtube to youtubeSeconds), tvSeconds = tvSeconds, grantMinutesByLimitId = grants)

    private fun evaluate(usage: DayUsage) = LimitEvaluator.evaluate(listOf(appLimit, tvLimit), usage, DayOfWeek.TUESDAY, youtube)

    @Test
    fun `the limit with the least time left comes next`() {
        val u = usage(youtubeSeconds = 50 * 60, tvSeconds = 100 * 60)
        val next = TimeUp.next(evaluate(u), u, noBedtime, null, tuesdayAfternoon)!!
        assertEquals(600L, next.secondsLeft)
        assertEquals(appLimit, next.limit)
    }

    @Test
    fun `bedtime comes next when it is sooner than any limit`() {
        val bedtime = Bedtime(windowsByDay = List(7) { BedtimeWindow(15 * 60 + 4, 7 * 60) }, enabled = true)
        val u = usage(youtubeSeconds = 0)
        val next = TimeUp.next(evaluate(u), u, bedtime, null, tuesdayAfternoon)!!
        assertTrue(next.isBedtime)
        assertEquals(240L, next.secondsLeft)
    }

    @Test
    fun `during a night the TV stays on, bedtime comes back when that time is up`() {
        val bedtime = Bedtime(windowsByDay = List(7) { BedtimeWindow(14 * 60, 7 * 60) }, enabled = true)
        val u = usage(youtubeSeconds = 0)
        val next = TimeUp.next(evaluate(u), u, bedtime, tuesdayAfternoon.plusMinutes(3), tuesdayAfternoon)!!
        assertTrue(next.isBedtime)
        assertEquals(180L, next.secondsLeft)
    }

    @Test
    fun `nothing comes next once a limit already blocks`() {
        val u = usage(youtubeSeconds = 60 * 60)
        assertNull(TimeUp.next(evaluate(u), u, noBedtime, null, tuesdayAfternoon))
    }

    @Test
    fun `added time gives the limit a new key`() {
        assertNotEquals(TimeUp.limitKey(appLimit, usage(0)), TimeUp.limitKey(appLimit, usage(0, grants = mapOf(appLimit.id to 15))))
    }

    private fun upcoming(seconds: Long, key: String = "k") = Upcoming(key, seconds, isBedtime = false, limit = appLimit)

    @Test
    fun `warns once each at 10, 5 and 1 minutes`() {
        val warnings = Warnings()
        assertNull(warnings.check(upcoming(11 * 60)))
        assertEquals(10L, warnings.check(upcoming(10 * 60)))
        assertNull(warnings.check(upcoming(9 * 60)))
        assertEquals(5L, warnings.check(upcoming(5 * 60)))
        assertNull(warnings.check(upcoming(2 * 60)))
        assertEquals(1L, warnings.check(upcoming(58)))
        assertNull(warnings.check(upcoming(30)))
    }

    @Test
    fun `opening an app with 3 minutes left warns right away, then at 1 minute`() {
        val warnings = Warnings()
        assertEquals(3L, warnings.check(upcoming(170)))
        assertNull(warnings.check(upcoming(130)))
        assertEquals(1L, warnings.check(upcoming(60)))
    }

    @Test
    fun `a new key warns again`() {
        val warnings = Warnings()
        assertEquals(1L, warnings.check(upcoming(60, key = "a")))
        assertEquals(1L, warnings.check(upcoming(60, key = "b")))
    }

    private val playing = MediaNow.Playing("Episode 4", remainingMs = null)

    @Test
    fun `finishing a show is off at 0 minutes`() {
        assertEquals(GraceStep.BLOCK, ShowEnding().decide("k", youtube, 0, 0, playing))
    }

    @Test
    fun `a show can finish up to the cap, once for each run of the clock`() {
        val grace = ShowEnding()
        assertEquals(GraceStep.STARTED, grace.decide("k", youtube, 0, 10, playing))
        assertEquals(GraceStep.CONTINUING, grace.decide("k", youtube, 9 * 60_000L, 10, playing))
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, 10 * 60_000L, 10, playing))
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, 11 * 60_000L, 10, playing))
        // Time added and run out again is a new chance.
        assertEquals(GraceStep.STARTED, grace.decide("k2", youtube, 12 * 60_000L, 10, playing))
    }

    @Test
    fun `a show that ends sooner than the cap locks after it ends and a little for the credits`() {
        val grace = ShowEnding()
        grace.decide("k", youtube, 0, 10, MediaNow.Playing("Episode 4", remainingMs = 120_000))
        assertEquals(120_000 + ShowEnding.CREDITS_MS, grace.deadlineMs)
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, 120_000 + ShowEnding.CREDITS_MS, 10, MediaNow.Idle))
    }

    @Test
    fun `the next episode starting ends it`() {
        val grace = ShowEnding()
        grace.decide("k", youtube, 0, 10, playing)
        assertEquals(GraceStep.CONTINUING, grace.decide("k", youtube, 2_000, 10, MediaNow.Playing("", null)))
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, 4_000, 10, MediaNow.Playing("Episode 5", null)))
    }

    @Test
    fun `a title seen only after it started still counts as the show`() {
        val grace = ShowEnding()
        grace.decide("k", youtube, 0, 10, MediaNow.Unknown)
        assertEquals(GraceStep.CONTINUING, grace.decide("k", youtube, 2_000, 10, playing))
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, 4_000, 10, MediaNow.Playing("Episode 5", null)))
    }

    @Test
    fun `nothing playing for a minute ends it, a short pause does not`() {
        val grace = ShowEnding()
        grace.decide("k", youtube, 0, 10, playing)
        assertEquals(GraceStep.CONTINUING, grace.decide("k", youtube, 30_000, 10, MediaNow.Idle))
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, ShowEnding.STOPPED_MS, 10, MediaNow.Idle))
    }

    @Test
    fun `leaving the app ends it`() {
        val grace = ShowEnding()
        grace.decide("k", youtube, 0, 10, MediaNow.Unknown)
        assertEquals(GraceStep.BLOCK, grace.decide("k", "com.netflix.ninja", 2_000, 10, MediaNow.Unknown))
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, 4_000, 10, MediaNow.Unknown))
    }

    @Test
    fun `going to the home screen ends it, so reopening the app blocks`() {
        val grace = ShowEnding()
        grace.decide("k", youtube, 0, 10, MediaNow.Unknown)
        grace.onForeground(youtube)
        assertEquals(GraceStep.CONTINUING, grace.decide("k", youtube, 2_000, 10, MediaNow.Unknown))
        grace.onForeground("com.google.android.tvlauncher")
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, 4_000, 10, MediaNow.Unknown))
    }

    @Test
    fun `the setting cycles through its choices back to off`() {
        assertEquals(5, ShowEnding.nextChoice(0))
        assertEquals(0, ShowEnding.nextChoice(30))
        assertEquals(0, ShowEnding.nextChoice(7))
    }

    @Test
    fun `the notice says what runs out and when`() {
        assertEquals("5 minutes of YouTube left today", TimeUpWords.warning(5, upcoming(300), "YouTube"))
        assertEquals("1 minute of TV time left today", TimeUpWords.warning(1, Upcoming("k", 60, false, tvLimit), "YouTube"))
        assertEquals("Bedtime in 10 minutes", TimeUpWords.warning(10, Upcoming("k", 600, true, null), "YouTube"))
        assertNull(TimeUpWords.warningDetail(0, seesShow = true))
    }

    @Test
    fun `without seeing what's playing, the words promise only the extra minutes`() {
        assertEquals("When time is up, you get 10 minutes more to finish.", TimeUpWords.warningDetail(10, seesShow = false))
        assertEquals("The TV locks in 10 minutes.", TimeUpWords.graceDetail(10, seesShow = false))
        assertTrue(TimeUpWords.setting(10, seesShow = false).contains("gets 10 more minutes"))
        assertTrue(TimeUpWords.setting(10, seesShow = true).contains("when it ends"))
        assertEquals("The TV locks when it ends, or in 5 minutes at the most.", TimeUpWords.graceDetail(5, seesShow = true))
    }
}
