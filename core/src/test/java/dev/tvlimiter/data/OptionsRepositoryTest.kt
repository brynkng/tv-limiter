package dev.tvlimiter.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OptionsRepositoryTest {
    @get:Rule val temp = TemporaryFolder()

    private fun repo(file: File) = OptionsRepository(JsonFileStore(file, OptionsFile.serializer()) { OptionsFile() })

    @Test
    fun `the TV's settings are locked by default, and turning it off lasts after a restart`() {
        val file = File(temp.root, "options.json")
        val first = repo(file)
        assertTrue(first.lockTvSettings())
        first.setLockTvSettings(false)
        assertFalse(first.lockTvSettings())
        assertFalse(repo(file).lockTvSettings())
    }

    @Test
    fun `an options file from before the lock existed keeps it on`() {
        val file = File(temp.root, "options.json").apply { writeText("{}") }
        assertTrue(repo(file).lockTvSettings())
    }

    @Test
    fun `warnings start on, finishing a show starts off, and both last after a restart`() {
        val file = File(temp.root, "options.json").apply { writeText("{}") }
        val first = repo(file)
        assertTrue(first.warnings())
        assertEquals(0, first.finishShowMinutes())
        first.setWarnings(false)
        first.setFinishShowMinutes(15)
        assertFalse(repo(file).warnings())
        assertEquals(15, repo(file).finishShowMinutes())
    }
}
