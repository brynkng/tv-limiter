package dev.tvlimiter.ui

import dev.tvlimiter.domain.LinkStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSummaryTest {
    @Test
    fun `time up summary says warnings and the show setting`() {
        assertEquals("Warnings on · Finish the show: up to 10 min", SettingsSummary.timeUp(true, 10))
        assertEquals("Warnings off · Finish the show: off", SettingsSummary.timeUp(false, 0))
        assertEquals("Warnings off · Finish the show: up to 5 min", SettingsSummary.timeUp(false, 5))
        assertEquals("Warnings on · Finish the show: off", SettingsSummary.timeUp(true, 0))
    }

    @Test
    fun `one profile invites adding another`() {
        val line = "Add a profile to give each child their own limits."
        assertEquals(line, SettingsSummary.profiles(listOf("Ava")))
        assertEquals(line, SettingsSummary.profiles(emptyList()))
    }

    @Test
    fun `several profiles are counted and named`() {
        assertEquals("2 profiles: Ava and Ben", SettingsSummary.profiles(listOf("Ava", "Ben")))
        assertEquals("3 profiles: Ava, Ben and Cy", SettingsSummary.profiles(listOf("Ava", "Ben", "Cy")))
    }

    @Test
    fun `signed in with notification access is quiet`() {
        val line = SettingsSummary.tubeGuard(LinkStatus.CONNECTED, true, true, listOf("Ava", "Ben"))
        assertEquals(SettingsSummary.Line("Signed in for Ava and Ben"), line)
    }

    @Test
    fun `signed in without notification access warns`() {
        val line = SettingsSummary.tubeGuard(LinkStatus.CONNECTED, true, false, listOf("Ava"))
        assertEquals(SettingsSummary.Line("Signed in, but videos can't be reported", warn = true), line)
    }

    @Test
    fun `a removed TV warns`() {
        val line = SettingsSummary.tubeGuard(LinkStatus.DISCONNECTED, false, true, emptyList())
        assertEquals(SettingsSummary.Line("Signed out. This TV was removed in the parent app.", warn = true), line)
    }

    @Test
    fun `a TV never signed in is quiet`() {
        assertEquals(SettingsSummary.Line("Not signed in"), SettingsSummary.tubeGuard(LinkStatus.NOT_CONNECTED, false, true, emptyList()))
    }
}
