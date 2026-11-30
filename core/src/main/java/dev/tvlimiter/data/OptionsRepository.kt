package dev.tvlimiter.data

import android.content.Context
import java.io.File
import kotlinx.serialization.Serializable

/** The parent's choices on the Advanced part of the settings screen. A TV without the file gets the defaults. */
@Serializable
data class OptionsFile(val lockTvSettings: Boolean = true)

/** The parent's options, in options.json. Read on every tracking tick, so it stays cached. */
class OptionsRepository(private val store: JsonFileStore<OptionsFile>) {
    private val lock = Any()
    private var cached: OptionsFile? = null

    /** Whether the TV's own Settings app asks for the parent passkey. */
    fun lockTvSettings(): Boolean = synchronized(lock) { current().lockTvSettings }

    fun setLockTvSettings(on: Boolean) = synchronized(lock) {
        val next = current().copy(lockTvSettings = on)
        store.write(next)
        cached = next
    }

    private fun current(): OptionsFile = cached ?: store.read().also { cached = it }

    companion object {
        @Volatile private var instance: OptionsRepository? = null

        fun get(context: Context): OptionsRepository = instance ?: synchronized(this) {
            instance ?: OptionsRepository(
                JsonFileStore(File(context.applicationContext.filesDir, "options.json"), OptionsFile.serializer()) { OptionsFile() },
            ).also { instance = it }
        }
    }
}
