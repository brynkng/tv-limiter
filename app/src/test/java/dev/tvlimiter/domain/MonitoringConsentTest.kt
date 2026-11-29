package dev.tvlimiter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MonitoringConsentTest {
    @Test
    fun `a TV that never agreed, or agreed to an older text, is asked`() {
        assertTrue(MonitoringConsent.needed(null))
        assertTrue(MonitoringConsent.needed(MonitoringConsent.VERSION - 1))
        assertTrue(MonitoringConsent.needed(0))
    }

    @Test
    fun `a TV that agreed to the current text is not asked again`() {
        assertFalse(MonitoringConsent.needed(MonitoringConsent.VERSION))
        // A newer version, from a newer build that was rolled back, counts as agreed.
        assertFalse(MonitoringConsent.needed(MonitoringConsent.VERSION + 1))
    }

    @Test
    fun `the disclosure names every kind of data the TV sends`() {
        val all = (MonitoringConsent.SENT + MonitoringConsent.INTRO).joinToString(" ").lowercase()
        listOf("title", "channel", "which parts were played", "still picture", "ads", "limits", "apps", "name and time zone")
            .forEach { assertTrue("missing \"$it\"", it in all) }
        assertTrue("passkey" in MonitoringConsent.NOT_SENT)
        assertTrue("parent mode" in MonitoringConsent.NOT_SENT)
    }

    @Test
    fun `the disclosure uses plain punctuation`() {
        val all = listOf(MonitoringConsent.TITLE, MonitoringConsent.INTRO, MonitoringConsent.NOT_SENT, MonitoringConsent.CHANGE_YOUR_MIND, MonitoredNotice.TEXT) +
            MonitoringConsent.SENT
        all.forEach { assertFalse("em dash in \"$it\"", '\u2014' in it) }
    }

    @Test
    fun `the monitored notice shows exactly while signed in`() {
        assertEquals(MonitoredNotice.TEXT, MonitoredNotice.text(signedIn = true))
        assertNull(MonitoredNotice.text(signedIn = false))
    }
}
