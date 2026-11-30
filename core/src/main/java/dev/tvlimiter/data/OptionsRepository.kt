package dev.tvlimiter.data

import android.content.Context
import java.io.File
import kotlinx.serialization.Serializable

/** The parent's choices on the settings screen that apply to every profile. A TV without the file gets the defaults. */
@Serializable
data class OptionsFile(
    val lockTvSettings: Boolean = true,
    /** Whether a notice warns 10, 5 and 1 minutes before a limit or bedtime blocks the app. */
    val warnings: Boolean = true,
    /** Up to how many minutes a child may finish the show that was on when time ran out. 0 is off. */
    val finishShowMinutes: Int = 0,
)

/** The parent's options, in options.json. Read on every tracking tick, so it stays cached. */
class OptionsRepository(private val store: JsonFileStore<OptionsFile>) {
    private val lock = Any()
    private var cached: OptionsFile? = null

    /** Whether the TV's own Settings app asks for the parent passkey. */
    fun lockTvSettings(): Boolean = synchronized(lock) { current().lockTvSettings }

    fun setLockTvSettings(on: Boolean) = synchronized(lock) { save(current().copy(lockTvSettings = on)) }

    fun warnings(): Boolean = synchronized(lock) { current().warnings }

    fun setWarnings(on: Boolean) = synchronized(lock) { save(current().copy(warnings = on)) }

    fun finishShowMinutes(): Int = synchronized(lock) { current().finishShowMinutes }

    fun setFinishShowMinutes(minutes: Int) = synchronized(lock) { save(current().copy(finishShowMinutes = minutes.coerceAtLeast(0))) }

    private fun save(next: OptionsFile) {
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
