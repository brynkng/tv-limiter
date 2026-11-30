package dev.tvlimiter.data

import dev.tvlimiter.domain.PinCheck
import dev.tvlimiter.domain.PinHasher
import dev.tvlimiter.domain.RecoveryGuard
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecoveryRepositoryTest {
    @get:Rule val temp = TemporaryFolder()

    private fun guard(file: File) = RecoveryGuard(
        RecoveryRepository(JsonFileStore(file, RecoveryFile.serializer()) { RecoveryFile() }),
        PinHasher(iterations = 1_000),
        { 0L },
    )

    @Test
    fun `codes and a used code last after a restart`() {
        val file = File(temp.root, "recovery.json")
        val codes = guard(file).create()
        assertEquals(PinCheck.Ok, guard(file).check(codes[0]))
        val again = guard(file)
        assertEquals(RecoveryGuard.COUNT - 1, again.remaining())
        assertEquals(PinCheck.Wrong(4), again.check(codes[0]))
    }

    @Test
    fun `a TV without the file has no codes`() {
        assertEquals(0, guard(File(temp.root, "recovery.json")).remaining())
    }
}
