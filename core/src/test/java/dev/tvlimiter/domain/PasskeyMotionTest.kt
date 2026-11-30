package dev.tvlimiter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasskeyMotionTest {
    @Test
    fun `a circle swells to its peak halfway through its turn and is back to normal after`() {
        assertEquals(1f, PasskeyMotion.waveScale(0, 0), 0.001f)
        assertEquals(1f + PasskeyMotion.SWELL, PasskeyMotion.waveScale(0, PasskeyMotion.SWELL_MS / 2), 0.001f)
        assertEquals(1f, PasskeyMotion.waveScale(0, PasskeyMotion.SWELL_MS), 0.001f)
        assertEquals(1f, PasskeyMotion.waveScale(0, PasskeyMotion.WAVE_MS - 1), 0.001f)
    }

    @Test
    fun `each circle swells a step after the one to its left`() {
        val peak = PasskeyMotion.SWELL_MS / 2
        for (i in 0 until PasskeyState.LENGTH) {
            assertEquals(1f + PasskeyMotion.SWELL, PasskeyMotion.waveScale(i, peak + i * PasskeyMotion.WAVE_STEP_MS), 0.001f)
        }
        // Waiting for its first turn, a circle stays its normal size.
        assertEquals(1f, PasskeyMotion.waveScale(3, peak), 0.001f)
    }

    @Test
    fun `the wave repeats every round`() {
        val at = 200L
        assertEquals(PasskeyMotion.waveScale(2, at + 2 * PasskeyMotion.WAVE_STEP_MS), PasskeyMotion.waveScale(2, at + 2 * PasskeyMotion.WAVE_STEP_MS + PasskeyMotion.WAVE_MS), 0.001f)
    }

    @Test
    fun `the last circle's swell ends before the next round starts`() {
        val last = PasskeyState.LENGTH - 1
        assertTrue(last * PasskeyMotion.WAVE_STEP_MS + PasskeyMotion.SWELL_MS <= PasskeyMotion.WAVE_MS)
    }

    @Test
    fun `circles lift away one after another and are all gone in under half a second`() {
        assertEquals(0L, PasskeyMotion.unlockDelayMs(0))
        assertEquals(PasskeyMotion.UNLOCK_STEP_MS, PasskeyMotion.unlockDelayMs(1))
        val total = PasskeyMotion.unlockMs(PasskeyState.LENGTH)
        assertEquals((PasskeyState.LENGTH - 1) * PasskeyMotion.UNLOCK_STEP_MS + PasskeyMotion.UNLOCK_MS, total)
        assertTrue(total < 500)
    }
}
