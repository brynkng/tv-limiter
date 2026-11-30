package dev.tvlimiter.data

import dev.tvlimiter.domain.Bedtime
import dev.tvlimiter.domain.GrantChoice
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BedtimeRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private class MovableClock(var instant: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = instant
    }

    private val clock = MovableClock(Instant.parse("2026-11-30T21:50:00Z"))
    private val file by lazy { folder.newFile("bedtime.json").also { it.delete() } }

    private fun repo() = BedtimeRepository(JsonFileStore(file, BedtimeFile.serializer()) { BedtimeFile() }, clock)

    @Test
    fun `a new TV has bedtime off`() {
        assertEquals(false, repo().bedtime().enabled)
        assertNull(repo().locking())
    }

    @Test
    fun `staying on is kept across midnight and a restart`() {
        val first = repo()
        first.update(Bedtime(enabled = true))
        assertNotNull(first.locking())

        first.stayOn(GrantChoice.PLUS_15)
        first.stayOn(GrantChoice.PLUS_15)
        assertEquals(LocalDateTime.parse("2026-11-30T22:20"), first.staysOnUntil())

        // The service restarts at 10:10 PM: a fresh copy reads the file and the TV is still on.
        clock.instant = Instant.parse("2026-11-30T22:10:00Z")
        assertNull(repo().locking())

        clock.instant = Instant.parse("2026-11-30T22:20:00Z")
        assertNotNull(repo().locking())
    }

    @Test
    fun `staying on outside bedtime does nothing, and it can be taken back`() {
        val repo = repo()
        repo.update(Bedtime(enabled = true))
        clock.instant = Instant.parse("2026-11-30T12:00:00Z")
        repo.stayOn(GrantChoice.PLUS_60)
        assertNull(repo.staysOnUntil())

        clock.instant = Instant.parse("2026-11-30T23:00:00Z")
        repo.stayOn(GrantChoice.REST_OF_DAY)
        assertNull(repo.locking())
        repo.clearStayOn()
        assertNotNull(repo.locking())
    }
}
