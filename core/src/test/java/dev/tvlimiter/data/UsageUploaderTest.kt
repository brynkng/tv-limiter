package dev.tvlimiter.data

import dev.tvlimiter.domain.Backoff
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageUploaderTest {
    private class FakeTransport(val replies: MutableList<Any> = mutableListOf()) : TubeGuardTransport {
        val sent = mutableListOf<Triple<String, String?, String>>()
        override fun post(path: String, token: String?, body: String): HttpReply {
            sent += Triple(path, token, body)
            val next = if (replies.isEmpty()) HttpReply(200, "{}") else replies.removeAt(0)
            if (next is IOException) throw next
            return next as HttpReply
        }
        override fun get(path: String, token: String?): HttpReply = throw UnsupportedOperationException()
    }

    private var clockMs = 0L

    private fun uploader(transport: TubeGuardTransport, token: String? = "tok") =
        UsageUploader(transport, token = { token }, clockMs = { clockMs }, backoff = Backoff(firstMs = 30_000))

    @Test
    fun `each date's usage goes to the usage path with the device token`() {
        val transport = FakeTransport()
        val uploader = uploader(transport)
        uploader.add("2026-11-27", """{"date":"2026-11-27"}""")
        uploader.add("2026-11-28", """{"date":"2026-11-28"}""")
        assertEquals(FlushResult.Done, uploader.flush())
        assertEquals(
            listOf(
                Triple("/api/device/usage", "tok" as String?, """{"date":"2026-11-27"}"""),
                Triple("/api/device/usage", "tok" as String?, """{"date":"2026-11-28"}"""),
            ),
            transport.sent,
        )
        // Sent once, so nothing more goes out.
        uploader.flush()
        assertEquals(2, transport.sent.size)
    }

    @Test
    fun `a second usage for the same date replaces the queued one`() {
        val transport = FakeTransport()
        val uploader = uploader(transport)
        uploader.add("2026-11-28", "first")
        uploader.add("2026-11-28", "second")
        uploader.flush()
        assertEquals(listOf("second"), transport.sent.map { it.third })
    }

    @Test
    fun `a failed send waits out the backoff and then goes again, and a refused one is dropped`() {
        val transport = FakeTransport(mutableListOf(IOException("offline"), HttpReply(400, "")))
        val uploader = uploader(transport)
        uploader.add("2026-11-28", "body")
        assertEquals(FlushResult.Retry(30_000), uploader.flush())
        // Still waiting: nothing is tried.
        clockMs = 10_000
        assertEquals(FlushResult.Retry(20_000), uploader.flush())
        assertEquals(1, transport.sent.size)
        clockMs = 30_000
        assertEquals(FlushResult.Done, uploader.flush())
        assertEquals(2, transport.sent.size)
        uploader.flush()
        assertEquals(2, transport.sent.size)
    }

    @Test
    fun `a removed TV forgets what was waiting`() {
        val transport = FakeTransport(mutableListOf(HttpReply(401, "")))
        val uploader = uploader(transport)
        uploader.add("2026-11-27", "a")
        uploader.add("2026-11-28", "b")
        assertEquals(FlushResult.Disconnected, uploader.flush())
        uploader.flush()
        assertEquals(1, transport.sent.size)
    }

    @Test
    fun `usage is not sent while the TV is not paired`() {
        val transport = FakeTransport()
        val uploader = uploader(transport, token = null)
        uploader.add("2026-11-28", "body")
        assertEquals(FlushResult.Done, uploader.flush())
        assertTrue(transport.sent.isEmpty())
    }
}
