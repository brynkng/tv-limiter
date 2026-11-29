package dev.tvlimiter.data

import dev.tvlimiter.domain.Backoff
import dev.tvlimiter.domain.TubeGuardWire
import dev.tvlimiter.domain.UploadOutcome
import java.io.IOException

/**
 * Sends each day's YouTube and ad time to TubeGuard. Every message carries the whole day and replaces what the
 * backend had for that date, so only the newest one per date is kept. A failure starts a growing wait, and nothing
 * is sent until it is over. Kept in memory only: the check-in sends today and yesterday again.
 */
class UsageUploader(
    private val transport: TubeGuardTransport,
    private val token: () -> String?,
    /** The elapsed clock, for the wait after a failure. */
    private val clockMs: () -> Long,
    private val backoff: Backoff = Backoff(),
) {
    private val lock = Any()
    private val pending = LinkedHashMap<String, String>()

    /** Keeps [body] as the usage for [date], replacing any still waiting for it. */
    fun add(date: String, body: String) = synchronized(lock) {
        pending.remove(date)
        pending[date] = body
    }

    fun flush(): FlushResult {
        val deviceToken = token() ?: return FlushResult.Done
        val due = synchronized(lock) { pending.entries.map { it.key to it.value } }
        for ((date, body) in due) {
            val nowMs = clockMs()
            val wait = backoff.waitLeftMs(nowMs)
            if (wait > 0) return FlushResult.Retry(wait)
            val outcome = try {
                UploadOutcome.of(transport.post(TubeGuardWire.USAGE, deviceToken, body).status)
            } catch (e: IOException) {
                UploadOutcome.Retry
            }
            when (outcome) {
                // A newer body for the date that arrived while this one was going stays.
                UploadOutcome.Sent, UploadOutcome.Rejected -> {
                    backoff.success()
                    synchronized(lock) { if (pending[date] == body) pending.remove(date) }
                }
                UploadOutcome.Retry -> return FlushResult.Retry(backoff.failure(nowMs))
                UploadOutcome.Disconnected -> {
                    clear()
                    return FlushResult.Disconnected
                }
            }
        }
        return FlushResult.Done
    }

    fun clear() = synchronized(lock) { pending.clear() }
}
