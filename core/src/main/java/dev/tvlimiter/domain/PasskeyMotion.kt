package dev.tvlimiter.domain

import kotlin.math.PI
import kotlin.math.sin

/**
 * Timing for the passkey circles. While a passkey is checked, a wave runs along them: each circle
 * swells and settles a little after the one before it. When the passkey is right, the circles
 * lift and fade one after another before the screen moves on.
 */
object PasskeyMotion {
    /** One pass of the wave along all the circles, pause included. */
    const val WAVE_MS = 1_000L

    /** How long one circle takes to swell and settle. */
    const val SWELL_MS = 360L

    /** How far behind its left neighbour each circle swells. */
    const val WAVE_STEP_MS = 90L

    /** How much bigger a circle is at the top of its swell. */
    const val SWELL = 0.18f

    /** How long one circle takes to lift and fade, and how far behind its left neighbour it starts. */
    const val UNLOCK_MS = 220L
    const val UNLOCK_STEP_MS = 40L

    /** The size of circle [index] (0 is the leftmost) at [elapsedMs] into the wave, where 1 is its normal size. */
    fun waveScale(index: Int, elapsedMs: Long): Float {
        val since = elapsedMs - index * WAVE_STEP_MS
        if (since < 0) return 1f
        val t = since % WAVE_MS
        if (t >= SWELL_MS) return 1f
        return 1f + SWELL * sin(PI * t / SWELL_MS).toFloat()
    }

    /** When circle [index] starts to lift after a right passkey. */
    fun unlockDelayMs(index: Int): Long = index * UNLOCK_STEP_MS

    /** From a right passkey until the last of [count] circles is gone. */
    fun unlockMs(count: Int): Long = unlockDelayMs(count - 1) + UNLOCK_MS
}
