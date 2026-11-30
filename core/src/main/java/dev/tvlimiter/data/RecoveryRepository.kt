package dev.tvlimiter.data

import android.content.Context
import android.os.SystemClock
import dev.tvlimiter.domain.PinHasher
import dev.tvlimiter.domain.RecoveryGuard
import dev.tvlimiter.domain.RecoveryRecord
import dev.tvlimiter.domain.RecoveryStore
import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable

@Serializable
data class RecoveryFile(val record: RecoveryRecord? = null)

/** The hashed recovery codes, in recovery.json. */
class RecoveryRepository(private val store: JsonFileStore<RecoveryFile>) : RecoveryStore {
    private val lock = Any()
    private var cached: RecoveryFile? = null

    override fun load(): RecoveryRecord? = synchronized(lock) {
        (cached ?: store.read().also { cached = it }).record
    }

    override fun save(record: RecoveryRecord) = synchronized(lock) {
        // Cache first so a failed write still counts a wrong code for this run.
        val file = RecoveryFile(record)
        cached = file
        try {
            store.write(file)
        } catch (e: IOException) {
            // Kept in memory; retried on the next save.
        }
    }

    companion object {
        @Volatile private var guard: RecoveryGuard? = null

        fun guard(context: Context): RecoveryGuard = guard ?: synchronized(this) {
            guard ?: RecoveryGuard(
                RecoveryRepository(
                    JsonFileStore(File(context.applicationContext.filesDir, "recovery.json"), RecoveryFile.serializer()) { RecoveryFile() },
                ),
                PinHasher(),
                SystemClock::elapsedRealtime,
            ).also { guard = it }
        }
    }
}
