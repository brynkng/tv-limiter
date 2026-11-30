package dev.tvlimiter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InMemoryRecoveryStore : RecoveryStore {
    var record: RecoveryRecord? = null
    override fun load() = record
    override fun save(record: RecoveryRecord) {
        this.record = record
    }
}

class RecoveryGuardTest {
    private val store = InMemoryRecoveryStore()
    private var now = 10_000L
    private val guard = RecoveryGuard(store, PinHasher(iterations = 1_000), { now })

    @Test
    fun `new codes are arrows of the right length, and only their hashes are kept`() {
        val codes = guard.create()
        assertEquals(RecoveryGuard.COUNT, codes.size)
        assertEquals(RecoveryGuard.COUNT, guard.remaining())
        codes.forEach { code ->
            assertEquals(RecoveryGuard.LENGTH, code.length)
            assertTrue(code.all { it in "UDLR" })
            assertFalse(store.record.toString().contains(code))
        }
    }

    @Test
    fun `each code works once and the others still work`() {
        val codes = guard.create()
        assertEquals(PinCheck.Ok, guard.check(codes[2]))
        assertEquals(RecoveryGuard.COUNT - 1, guard.remaining())
        assertEquals(PinCheck.Wrong(4), guard.check(codes[2]))
        assertEquals(PinCheck.Ok, guard.check(codes[0]))
        assertEquals(RecoveryGuard.COUNT - 2, guard.remaining())
    }

    @Test
    fun `with no codes left nothing is accepted`() {
        assertEquals(PinCheck.NoPin, guard.check("UUUUUUUUUUUU"))
        val codes = guard.create()
        codes.forEach { assertEquals(PinCheck.Ok, guard.check(it)) }
        assertEquals(0, guard.remaining())
        assertEquals(PinCheck.NoPin, guard.check(codes[0]))
    }

    @Test
    fun `making new codes stops the old ones from working`() {
        val old = guard.create()
        val fresh = guard.create()
        assertEquals(PinCheck.Wrong(4), guard.check(old.first { it !in fresh }))
        assertEquals(PinCheck.Ok, guard.check(fresh[0]))
    }

    @Test
    fun `five wrong codes lock entry for a minute, even for a right code`() {
        val codes = guard.create()
        val wrong = "U".repeat(RecoveryGuard.LENGTH).takeIf { it !in codes } ?: "D".repeat(RecoveryGuard.LENGTH)
        repeat(4) { guard.check(wrong) }
        assertEquals(PinCheck.LockedOut(60), guard.check(wrong))
        now += 30_000
        assertEquals(PinCheck.LockedOut(30), guard.check(codes[0]))
        assertEquals(RecoveryGuard.COUNT, guard.remaining())
        now += 30_000
        assertEquals(PinCheck.Ok, guard.check(codes[0]))
    }

    @Test
    fun `a right code clears the wrong tries`() {
        val codes = guard.create()
        val wrong = codes[0].reversed().takeIf { it !in codes } ?: "L".repeat(RecoveryGuard.LENGTH)
        repeat(3) { guard.check(wrong) }
        assertEquals(PinCheck.Ok, guard.check(codes[1]))
        assertEquals(PinCheck.Wrong(4), guard.check(wrong))
    }

    @Test
    fun `a reboot during a lockout starts the minute again`() {
        guard.create()
        repeat(5) { guard.check("R".repeat(RecoveryGuard.LENGTH)) }
        now = 500L
        assertEquals(60, guard.lockoutSecondsLeft())
    }

    @Test
    fun `codes show as arrows in groups of four`() {
        assertEquals("↑↓←→  ↑↑↓↓  ←→←→", RecoveryGuard.display("UDLRUUDDLRLR"))
    }
}
