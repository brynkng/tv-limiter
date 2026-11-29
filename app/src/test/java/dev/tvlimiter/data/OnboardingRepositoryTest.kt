package dev.tvlimiter.data

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OnboardingRepositoryTest {
    @get:Rule val temp = TemporaryFolder()

    private fun repo(file: File) = OnboardingRepository(JsonFileStore(file, OnboardingFile.serializer()) { OnboardingFile() })

    @Test
    fun `the welcome screen is unseen until marked, and stays seen after a restart`() {
        val file = File(temp.root, "welcome.json")
        val first = repo(file)
        assertFalse(first.welcomeSeen())
        first.markWelcomeSeen()
        assertTrue(first.welcomeSeen())
        assertTrue(repo(file).welcomeSeen())
    }
}
