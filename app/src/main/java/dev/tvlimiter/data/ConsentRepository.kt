package dev.tvlimiter.data

import android.content.Context
import dev.tvlimiter.domain.MonitoringConsent
import java.io.File
import kotlinx.serialization.Serializable

@Serializable
data class ConsentFile(val version: Int? = null, val agreedAtMs: Long? = null)

/**
 * Whether a parent agreed to the TubeGuard monitoring disclosure on this TV, and to which version of it, in
 * consent.json. Signing out forgets it, so the next sign-in asks again.
 */
class ConsentRepository(private val store: JsonFileStore<ConsentFile>) {
    private val lock = Any()
    private var cached: ConsentFile? = null

    fun current(): ConsentFile = synchronized(lock) { cached ?: store.read().also { cached = it } }

    fun needed(): Boolean = MonitoringConsent.needed(current().version)

    /** The parent pressed Agree on the disclosure screen. */
    fun agree(nowMs: Long) = synchronized(lock) {
        val next = ConsentFile(MonitoringConsent.VERSION, nowMs)
        store.write(next)
        cached = next
    }

    fun forget() = synchronized(lock) {
        val next = ConsentFile()
        store.write(next)
        cached = next
    }

    companion object {
        @Volatile private var instance: ConsentRepository? = null

        fun get(context: Context): ConsentRepository = instance ?: synchronized(this) {
            instance ?: ConsentRepository(
                JsonFileStore(File(context.applicationContext.filesDir, "consent.json"), ConsentFile.serializer()) {
                    ConsentFile()
                },
            ).also { instance = it }
        }
    }
}
