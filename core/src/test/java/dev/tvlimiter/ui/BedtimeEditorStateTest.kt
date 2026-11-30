package dev.tvlimiter.ui

import dev.tvlimiter.domain.Bedtime
import dev.tvlimiter.domain.BedtimeWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BedtimeEditorStateTest {
    private fun editor(first: BedtimeWindow?) = BedtimeEditorState(listOf(first) + List(6) { Bedtime.DEFAULT_WINDOW })

    @Test
    fun `left and right move bedtime by 15 minutes`() {
        val state = editor(BedtimeWindow(20 * 60, 7 * 60))
        state.right(0)
        assertEquals(20 * 60 + 15, state.windows[0]?.startMinute)
        state.left(0)
        state.left(0)
        assertEquals(19 * 60 + 45, state.windows[0]?.startMinute)
    }

    @Test
    fun `bedtime steps past midnight and stops at 3 AM`() {
        val state = editor(BedtimeWindow(23 * 60 + 45, 7 * 60))
        state.right(0)
        assertEquals(0, state.windows[0]?.startMinute)
        state.left(0)
        assertEquals(23 * 60 + 45, state.windows[0]?.startMinute)
        val late = editor(BedtimeWindow(3 * 60, 7 * 60))
        late.right(0)
        assertEquals(3 * 60, late.windows[0]?.startMinute)
    }

    @Test
    fun `earlier than 4 PM means no bedtime, and either arrow starts it again at 8 PM`() {
        val state = editor(BedtimeWindow(16 * 60, 7 * 60))
        state.left(0)
        assertNull(state.windows[0])
        state.left(0)
        assertEquals(Bedtime.DEFAULT_WINDOW, state.windows[0])
    }

    @Test
    fun `OK switches to wake-up, which runs from 4 AM to noon`() {
        val state = editor(BedtimeWindow(20 * 60, 7 * 60))
        state.switchSide()
        assertEquals(BedtimeEditorState.Side.WAKE_UP, state.side)
        state.right(0)
        assertEquals(BedtimeWindow(20 * 60, 7 * 60 + 15), state.windows[0])
        val early = editor(BedtimeWindow(20 * 60, 4 * 60)).apply { switchSide() }
        early.left(0)
        assertEquals(4 * 60, early.windows[0]?.endMinute)
        val noon = editor(BedtimeWindow(20 * 60, 12 * 60)).apply { switchSide() }
        noon.right(0)
        assertEquals(12 * 60, noon.windows[0]?.endMinute)
    }

    @Test
    fun `wake-up on a night with no bedtime starts it at the usual times`() {
        val state = editor(null).apply { switchSide() }
        state.right(0)
        assertEquals(Bedtime.DEFAULT_WINDOW, state.windows[0])
    }

    @Test
    fun `copies work like the limits table`() {
        val monday = BedtimeWindow(19 * 60, 6 * 60 + 30)
        val state = editor(monday)
        state.copyMondayToWeekdays()
        assertEquals(List(5) { monday } + List(2) { Bedtime.DEFAULT_WINDOW }, state.windows)
        state.copyMondayToAllDays()
        assertEquals(List(7) { monday }, state.windows)
    }

    @Test
    fun `the table describes each time`() {
        assertEquals("8:00 PM", BedtimeEditorState.describeBedtime(Bedtime.DEFAULT_WINDOW))
        assertEquals("7:00 AM", BedtimeEditorState.describeWakeUp(Bedtime.DEFAULT_WINDOW))
        assertEquals("No bedtime", BedtimeEditorState.describeBedtime(null))
    }
}
