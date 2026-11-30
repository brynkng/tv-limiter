package dev.tvlimiter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvSettingsLockTest {
    private fun covers(lock: TvSettingsLock, isSettings: Boolean = true, optionOn: Boolean = true, hasPasskey: Boolean = true, parentMode: Boolean = false) =
        lock.covers(isSettings, optionOn, hasPasskey, parentMode)

    @Test
    fun `covers the TV's settings until a parent unlocks it`() {
        val lock = TvSettingsLock()
        assertTrue(covers(lock))
        lock.unlock(1_000)
        assertFalse(covers(lock))
    }

    @Test
    fun `never covers another app, or settings when the option is off, no passkey exists or parent mode is on`() {
        val lock = TvSettingsLock()
        assertFalse(covers(lock, isSettings = false))
        assertFalse(covers(lock, optionOn = false))
        // First setup grants permissions in Settings before any passkey exists.
        assertFalse(covers(lock, hasPasskey = false))
        assertFalse(covers(lock, parentMode = true))
    }

    @Test
    fun `stays unlocked through Settings and TV Limiter, and locks when another app comes to the front`() {
        val lock = TvSettingsLock().apply { unlock(1_000) }
        lock.onAppResumed(isSettings = true, isOwnApp = false, atMs = 2_000)
        lock.onAppResumed(isSettings = false, isOwnApp = true, atMs = 3_000)
        assertTrue(lock.unlocked)

        // The home screen, even if Settings is back in front by the next check.
        lock.onAppResumed(isSettings = false, isOwnApp = false, atMs = 4_000)
        lock.onAppResumed(isSettings = true, isOwnApp = false, atMs = 4_500)
        assertFalse(lock.unlocked)
    }

    @Test
    fun `an app that came to the front before the unlock doesn't lock it again`() {
        // The tracking service reads a little of the last window again, so it can see the home screen from before.
        val lock = TvSettingsLock().apply { unlock(1_000) }
        lock.onAppResumed(isSettings = false, isOwnApp = false, atMs = 900)
        assertTrue(lock.unlocked)
    }

    @Test
    fun `locks again when the screen turns off`() {
        val lock = TvSettingsLock().apply { unlock(1_000) }
        lock.lock()
        assertTrue(covers(lock))
    }

    @Test
    fun `settings packages include the one this TV opens and the usual ones`() {
        assertEquals(
            setOf("com.example.settings", "com.android.tv.settings", "com.android.settings"),
            TvSettingsLock.settingsPackages("com.example.settings"),
        )
        // With no answer, or only the system chooser, the usual ones still count.
        assertEquals(setOf("com.android.tv.settings", "com.android.settings"), TvSettingsLock.settingsPackages(null))
        assertEquals(setOf("com.android.tv.settings", "com.android.settings"), TvSettingsLock.settingsPackages("android"))
    }
}
