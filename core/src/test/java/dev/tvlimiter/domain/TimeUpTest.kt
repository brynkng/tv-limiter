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

    // Finishing a show: what the cap leaves unfinished, and a parent's extra time.

    private fun playingWith(leftMs: Long?, title: String = "Episode 4") = MediaNow.Playing(title, remainingMs = leftMs)
    private val tenMinutes = 10 * 60_000L

    @Test
    fun `the cap ending a show with time left is kept for the ask`() {
        val grace = ShowEnding()
        grace.decide("k", youtube, 0, 10, playingWith(40 * 60_000L))
        assertNull(grace.unfinished("k"))
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, tenMinutes, 10, playingWith(30 * 60_000L)))
        assertEquals(Unfinished("k", youtube, "Episode 4", 30 * 60_000L), grace.unfinished("k"))
        // Another run of the clock has nothing.
        assertNull(grace.unfinished("other"))
    }

    @Test
    fun `the ask rounds the minutes up, with at least 1 and at most 240`() {
        assertEquals(1, Unfinished("k", youtube, null, 31_000).askMinutes)
        assertEquals(1, Unfinished("k", youtube, null, 60_000).askMinutes)
        assertEquals(2, Unfinished("k", youtube, null, 60_001).askMinutes)
        assertEquals(31, Unfinished("k", youtube, null, 30 * 60_000L + 1).askMinutes)
        assertEquals(240, Unfinished("k", youtube, null, 10 * 60 * 60_000L).askMinutes)
    }

    @Test
    fun `a block after the show's own end keeps nothing`() {
        val grace = ShowEnding()
        grace.decide("k", youtube, 0, 10, playingWith(120_000))
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, 120_000 + ShowEnding.CREDITS_MS, 10, MediaNow.Idle))
        assertNull(grace.unfinished("k"))
        // Still playing in the credits at the end: the last 30 seconds are not worth asking about.
        val other = ShowEnding()
        other.decide("k2", youtube, 0, 10, playingWith(tenMinutes + ShowEnding.CREDITS_MS))
        assertEquals(GraceStep.BLOCK, other.decide("k2", youtube, tenMinutes, 10, playingWith(ShowEnding.CREDITS_MS)))
        assertNull(other.unfinished("k2"))
    }

    @Test
    fun `a new title, leaving the app, and idle keep nothing`() {
        val title = ShowEnding()
        title.decide("k", youtube, 0, 10, playingWith(40 * 60_000L))
        assertEquals(GraceStep.BLOCK, title.decide("k", youtube, 4_000, 10, playingWith(40 * 60_000L, "Episode 5")))
        assertNull(title.unfinished("k"))

        val left = ShowEnding()
        left.decide("k", youtube, 0, 10, playingWith(40 * 60_000L))
        left.onForeground("com.other")
        assertEquals(GraceStep.BLOCK, left.decide("k", youtube, 4_000, 10, playingWith(40 * 60_000L)))
        assertNull(left.unfinished("k"))

        val otherApp = ShowEnding()
        otherApp.decide("k", youtube, 0, 10, playingWith(40 * 60_000L))
        assertEquals(GraceStep.BLOCK, otherApp.decide("k", "com.other", tenMinutes, 10, playingWith(40 * 60_000L)))
        assertNull(otherApp.unfinished("k"))

        val idle = ShowEnding()
        idle.decide("k", youtube, 0, 10, playingWith(40 * 60_000L))
        assertEquals(GraceStep.BLOCK, idle.decide("k", youtube, ShowEnding.STOPPED_MS, 10, MediaNow.Idle))
        assertNull(idle.unfinished("k"))
    }

    @Test
    fun `cap blocks with no view of the show, or no length, keep nothing`() {
        val unknown = ShowEnding()
        unknown.decide("k", youtube, 0, 10, MediaNow.Unknown)
        assertEquals(GraceStep.BLOCK, unknown.decide("k", youtube, tenMinutes, 10, MediaNow.Unknown))
        assertNull(unknown.unfinished("k"))

        val noLength = ShowEnding()
        noLength.decide("k", youtube, 0, 10, playing)
        assertEquals(GraceStep.BLOCK, noLength.decide("k", youtube, tenMinutes, 10, playing))
        assertNull(noLength.unfinished("k"))
    }

    @Test
    fun `a blank title at the block still counts as the same show`() {
        val grace = ShowEnding()
        grace.decide("k", youtube, 0, 10, playingWith(40 * 60_000L))
        grace.decide("k", youtube, 2_000, 10, playingWith(40 * 60_000L))
        grace.decide("k", youtube, tenMinutes, 10, playingWith(30 * 60_000L, ""))
        assertEquals("Episode 4", grace.unfinished("k")?.title)
    }

    @Test
    fun `extending lets the show play for the minutes plus the credits`() {
        val grace = ShowEnding()
        grace.decide("k", youtube, 0, 10, playingWith(40 * 60_000L))
        grace.decide("k", youtube, tenMinutes, 10, playingWith(30 * 60_000L))
        val at = tenMinutes + 5_000
        grace.extend("k", youtube, "Episode 4", 30, at)
        assertEquals(at + 30 * 60_000L + ShowEnding.CREDITS_MS, grace.deadlineMs)
        assertNull(grace.unfinished("k"))
        // The app comes back and the show plays on.
        assertEquals(GraceStep.CONTINUING, grace.decide("k", youtube, at + 2_000, 10, playingWith(29 * 60_000L)))
        // The show ends sooner than the minutes: that is the end, plus the credits.
        grace.decide("k", youtube, at + 4_000, 10, playingWith(60_000))
        assertEquals(at + 4_000 + 60_000 + ShowEnding.CREDITS_MS, grace.deadlineMs)
    }

    @Test
    fun `extended time never lengthens past the minutes when the show reports more left`() {
        val grace = ShowEnding()
        grace.extend("k", youtube, "Episode 4", 5, 0)
        grace.decide("k", youtube, 2_000, 10, playingWith(60 * 60_000L))
        assertEquals(5 * 60_000L + ShowEnding.CREDITS_MS, grace.deadlineMs)
    }

    @Test
    fun `extended time still ends on a new title, leaving the app, and a minute of nothing playing`() {
        fun extended(): ShowEnding = ShowEnding().also { it.extend("k", youtube, "Episode 4", 30, 0) }
        assertEquals(GraceStep.BLOCK, extended().decide("k", youtube, 4_000, 10, playingWith(60_000, "Episode 5")))
        assertEquals(GraceStep.BLOCK, extended().decide("k", "com.other", 4_000, 10, playingWith(60_000)))
        assertEquals(GraceStep.BLOCK, extended().also { it.onForeground("com.other") }.decide("k", youtube, 4_000, 10, MediaNow.Unknown))
        assertEquals(GraceStep.BLOCK, extended().decide("k", youtube, ShowEnding.STOPPED_MS, 10, MediaNow.Idle))
    }

    @Test
    fun `after the extra time ends the run blocks again with no new ask`() {
        val grace = ShowEnding()
        grace.decide("k", youtube, 0, 10, playingWith(60 * 60_000L))
        grace.decide("k", youtube, tenMinutes, 10, playingWith(50 * 60_000L))
        grace.extend("k", youtube, "Episode 4", 5, tenMinutes)
        val end = tenMinutes + 5 * 60_000L + ShowEnding.CREDITS_MS
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, end, 10, playingWith(40 * 60_000L)))
        assertNull(grace.unfinished("k"))
        assertEquals(GraceStep.BLOCK, grace.decide("k", youtube, end + 2_000, 10, playingWith(40 * 60_000L)))
        assertNull(grace.unfinished("k"))
    }

    @Test
    fun `extending with no minutes does nothing, and clear forgets everything`() {
        val grace = ShowEnding()
        grace.extend("k", youtube, null, 0, 0)
        assertNull(grace.deadlineMs)
        grace.decide("j", youtube, 0, 10, playingWith(40 * 60_000L))
        grace.decide("j", youtube, tenMinutes, 10, playingWith(30 * 60_000L))
        grace.clear()
        assertNull(grace.unfinished("j"))
        assertEquals(GraceStep.STARTED, grace.decide("j", youtube, tenMinutes + 1, 10, playing))
    }

    @Test
    fun `the run key names bedtime first, then the limit that ran out`() {
        val night = BedtimeSpan(LocalDateTime.of(2026, 12, 1, 20, 0), LocalDateTime.of(2026, 12, 2, 7, 0))
        val used = usage(3600)
        assertEquals("p:bed:${night.start}:", TimeUp.runKey("p", night, null, appLimit, used))
        assertEquals("p:${TimeUp.limitKey(appLimit, used)}", TimeUp.runKey("p", null, null, appLimit, used))
        assertNull(TimeUp.runKey("p", null, null, null, used))
    }
}
