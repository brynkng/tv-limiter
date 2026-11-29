package dev.tvlimiter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParentModeTest {
    @Test
    fun `starts off, turns on, and turns off again`() {
        val mode = ParentMode()
        assertFalse(mode.active)
        mode.start()
        assertTrue(mode.active)
        mode.end()
        assertFalse(mode.active)
    }

    @Test
    fun `starting parent mode forgets the child who was watching`() {
        val viewer = Viewer().apply { start("mia") }
        ParentMode(viewer).start()
        assertNull(viewer.current)
    }

    @Test
    fun `turning parent mode off asks who is watching again`() {
        val viewer = Viewer()
        val mode = ParentMode(viewer)
        mode.start()
        // Someone picked a profile while parent mode was on, then the parent turned it off in Settings.
        viewer.start("mia")
        mode.end()

        val profiles = listOf(Profile("mia", "Mia", AgeBand.OLDER), Profile("sam", "Sam", AgeBand.YOUNG))
        assertEquals(Gate.ShowPicker, ViewerGate.decide(viewer.current, mode.active, profiles) { true })
    }
}
