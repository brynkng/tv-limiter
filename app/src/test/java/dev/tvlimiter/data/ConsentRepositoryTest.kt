package dev.tvlimiter.data

import dev.tvlimiter.domain.MonitoringConsent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ConsentRepositoryTest {
    @get:Rule val temp = TemporaryFolder()

    private fun repo(file: File) = ConsentRepository(JsonFileStore(file, ConsentFile.serializer()) { ConsentFile() })

    @Test
    fun `a fresh TV needs consent, and Agree is kept after a restart`() {
        val file = File(temp.root, "consent.json")
        val first = repo(file)
        assertTrue(first.needed())
        first.agree(nowMs = 1_234)
        assertFalse(first.needed())
        val again = repo(file).current()
        assertEquals(MonitoringConsent.VERSION, again.version)
        assertEquals(1_234L, again.agreedAtMs)
    }

    @Test
    fun `signing out forgets the consent, so the next sign-in asks again`() {
        val file = File(temp.root, "consent.json")
        val first = repo(file)
        first.agree(nowMs = 1)
        first.forget()
        assertTrue(first.needed())
        assertTrue(repo(file).needed())
        assertNull(repo(file).current().agreedAtMs)
    }

    @Test
    fun `a consent file for an older disclosure needs consent again`() {
        val file = File(temp.root, "consent.json")
        file.writeText("""{"version":0,"agreedAtMs":5}""")
        assertTrue(repo(file).needed())
    }
}
