package dev.tvlimiter.domain

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** One laser: it flies along ([inX], [inY]), meets the shield at ([hitX], [hitY]) and leaves along ([outX], [outY]). */
class LaserBolt(
    val hitX: Float,
    val hitY: Float,
    val inX: Float,
    val inY: Float,
    val outX: Float,
    val outY: Float,
    /** When it starts in each round, in milliseconds. */
    val startMs: Long,
) {
    /** Where the bolt is at [distance] along its path: negative before the shield, 0 at it, positive after. */
    fun x(distance: Float): Float = hitX + distance * if (distance < 0) inX else outX

    fun y(distance: Float): Float = hitY + distance * if (distance < 0) inY else outY
}

/**
 * The paths of the lasers that bounce off an oval shield [radiusX] by [radiusY], with its center at 0, 0.
 * They are worked out once, so drawing a frame only moves points along them.
 */
class LaserShield(private val radiusX: Float, private val radiusY: Float) {
    /** Pairs from opposite sides, one after the other, so there is always something moving. */
    val bolts: List<LaserBolt> = listOf(
        bolt(hitDegrees = 205.0, flightDegrees = 12.0, startMs = 0),
        bolt(hitDegrees = -22.0, flightDegrees = 165.0, startMs = 90),
        bolt(hitDegrees = 158.0, flightDegrees = -14.0, startMs = ROUND_MS / 2),
        bolt(hitDegrees = 24.0, flightDegrees = 196.0, startMs = ROUND_MS / 2 + 90),
    )

    private fun bolt(hitDegrees: Double, flightDegrees: Double, startMs: Long): LaserBolt {
        val hit = Math.toRadians(hitDegrees)
        val flight = Math.toRadians(flightDegrees)
        // The direction straight out of the oval at the point that is hit.
        val rawX = (cos(hit) / radiusX).toFloat()
        val rawY = (sin(hit) / radiusY).toFloat()
        val length = hypot(rawX, rawY)
        val normalX = rawX / length
        val normalY = rawY / length
        val inX = cos(flight).toFloat()
        val inY = sin(flight).toFloat()
        // A mirror: the part of the flight that goes into the shield is turned around.
        val into = inX * normalX + inY * normalY
        return LaserBolt(
            hitX = (radiusX * cos(hit)).toFloat(),
            hitY = (radiusY * sin(hit)).toFloat(),
            inX = inX,
            inY = inY,
            outX = inX - 2 * into * normalX,
            outY = inY - 2 * into * normalY,
            startMs = startMs,
        )
    }

    companion object {
        /** All the bolts fly once in each round. */
        const val ROUND_MS = 840L

        /** From a bolt's start until it meets the shield, and from there until it is gone. */
        const val IN_MS = 240L
        const val OUT_MS = 300L

        /** Milliseconds since [bolt] started its current flight, or null while it waits for its turn. */
        fun flightMs(bolt: LaserBolt, elapsedMs: Long): Long? {
            val since = elapsedMs - bolt.startMs
            if (since < 0) return null
            return (since % ROUND_MS).takeIf { it <= IN_MS + OUT_MS }
        }

        /** How much longer to show the loader, so a quick check doesn't cut it off as a flicker. */
        fun holdMs(shownMs: Long): Long = (MIN_SHOWN_MS - shownMs).coerceAtLeast(0)

        private const val MIN_SHOWN_MS = 900L
    }
}
