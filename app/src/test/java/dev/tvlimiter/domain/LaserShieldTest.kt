package dev.tvlimiter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class LaserShieldTest {
    private val radiusX = 168f
    private val radiusY = 34f
    private val bolts = LaserShield(radiusX, radiusY).bolts

    /** Above 1 outside the shield, 1 on it, below 1 inside. */
    private fun outside(x: Float, y: Float) = (x / radiusX) * (x / radiusX) + (y / radiusY) * (y / radiusY)

    @Test
    fun `every bolt meets the shield's edge`() {
        bolts.forEach { assertEquals(1f, outside(it.hitX, it.hitY), 0.001f) }
    }

    @Test
    fun `no bolt is ever inside the shield`() {
        bolts.forEach { bolt ->
            for (distance in listOf(-170f, -80f, -20f, -1f, 1f, 20f, 80f, 120f)) {
                assertTrue("$distance", outside(bolt.x(distance), bolt.y(distance)) > 1f)
            }
        }
    }

    @Test
    fun `a bounce is a mirror, so the angle in equals the angle out and the speed stays the same`() {
        bolts.forEach { bolt ->
            val rawX = bolt.hitX / (radiusX * radiusX)
            val rawY = bolt.hitY / (radiusY * radiusY)
            val length = hypot(rawX, rawY)
            val into = (bolt.inX * rawX + bolt.inY * rawY) / length
            val away = (bolt.outX * rawX + bolt.outY * rawY) / length
            assertTrue(into < 0)
            assertEquals(-into, away, 0.001f)
            assertEquals(1f, hypot(bolt.outX, bolt.outY), 0.001f)
        }
    }

    @Test
    fun `a bolt waits for its turn, flies, and comes back the next round`() {
        val second = bolts[1]
        assertNull(LaserShield.flightMs(second, 0))
        assertEquals(0L, LaserShield.flightMs(second, second.startMs))
        assertNull(LaserShield.flightMs(second, second.startMs + LaserShield.IN_MS + LaserShield.OUT_MS + 1))
        assertEquals(0L, LaserShield.flightMs(second, second.startMs + LaserShield.ROUND_MS))
    }

    @Test
    fun `a quick check is held until the lasers were seen, and a slow one is not held at all`() {
        assertEquals(600L, LaserShield.holdMs(300))
        assertEquals(0L, LaserShield.holdMs(900))
        assertEquals(0L, LaserShield.holdMs(5_000))
    }
}
