package dev.tvlimiter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PasskeyChangeTest {
    private val salt = "000102030405060708090a0b0c0d0e0f"

    /** The same vector is in TubeGuard's web/test/passkey.test.ts, so the browser and the TV hash a passkey alike. */
    private val vector = "6ab003d751ea24fd7958f31d4f8fbbc8b397ef679db7ebf35de74f82ccb603b3"

    @Test
    fun `a change of the right shape is accepted`() {
        assertNotNull(PasskeyChange.validate("p1", salt, vector, 10_000))
    }

    @Test
    fun `a wrong salt, hash, round count or id is refused`() {
        assertNull(PasskeyChange.validate("p1", "00", vector, 10_000))
        assertNull(PasskeyChange.validate("p1", salt.uppercase().replace('0', 'Z'), vector, 10_000))
        assertNull(PasskeyChange.validate("p1", salt, vector.take(32), 10_000))
        assertNull(PasskeyChange.validate("p1", salt, vector, 50))
        assertNull(PasskeyChange.validate("p1", salt, vector, 1_000_000))
        assertNull(PasskeyChange.validate(null, salt, vector, 10_000))
        assertNull(PasskeyChange.validate("", salt, vector, 10_000))
        assertNull(PasskeyChange.validate("x".repeat(101), salt, vector, 10_000))
    }

    @Test
    fun `the browser's hash of UUDDLR matches PinHasher, so the new passkey unlocks the TV`() {
        val saltBytes = ByteArray(16) { it.toByte() }
        val hex = PinHasher().hash("UUDDLR", saltBytes, 10_000).joinToString("") { "%02x".format(it) }
        assertEquals(vector, hex)
    }

    @Test
    fun `a saved web passkey clears a running lockout, and the same arrows then work`() {
        val store = InMemoryPinStore()
        var now = 10_000L
        val guard = PinGuard(store, PinHasher()) { now }
        guard.setPin("LLLLLL")
        repeat(5) { guard.check("RRRRRR") }
        assertTrue(guard.lockoutSecondsLeft() > 0)

        guard.replaceRecord(PasskeyChange.validate("p1", salt, vector, 10_000)!!.toRecord())
        assertEquals(0, guard.lockoutSecondsLeft())
        assertEquals(PinCheck.Ok, guard.check("UUDDLR"))
        assertTrue(guard.check("LLLLLL") is PinCheck.Wrong)
    }
}
