package dev.tvlimiter.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FirstRunTest {
    @Test
    fun `a fresh TV in a build with TubeGuard shows the welcome screen first`() {
        assertEquals(FirstStep.WELCOME, FirstRun.next(hasPin = false, damaged = false, tubeGuardEnabled = true, welcomeSeen = false))
    }

    @Test
    fun `once the welcome screen was seen, a TV with no passkey goes to choosing one`() {
        assertEquals(FirstStep.PASSKEY_SETUP, FirstRun.next(hasPin = false, damaged = false, tubeGuardEnabled = true, welcomeSeen = true))
    }

    @Test
    fun `a build without a TubeGuard address never shows the welcome screen`() {
        assertEquals(FirstStep.PASSKEY_SETUP, FirstRun.next(hasPin = false, damaged = false, tubeGuardEnabled = false, welcomeSeen = false))
    }

    @Test
    fun `a damaged passkey file goes to the passkey screen, never to setup or welcome`() {
        assertEquals(FirstStep.PASSKEY_GATE, FirstRun.next(hasPin = false, damaged = true, tubeGuardEnabled = true, welcomeSeen = false))
    }

    @Test
    fun `a TV that already has a passkey asks for it, even if it never saw the welcome screen`() {
        assertEquals(FirstStep.PASSKEY_GATE, FirstRun.next(hasPin = true, damaged = false, tubeGuardEnabled = true, welcomeSeen = false))
        assertEquals(FirstStep.PASSKEY_GATE, FirstRun.next(hasPin = true, damaged = false, tubeGuardEnabled = false, welcomeSeen = true))
    }
}
