package dev.tvlimiter.data

import android.content.Context
import java.io.File
import kotlinx.serialization.Serializable

@Serializable
data class OnboardingFile(val seen: Boolean = false)

/** What the first run has already shown, in welcome.json, so the welcome screen appears only once. */
class OnboardingRepository(private val store: JsonFileStore<OnboardingFile>) {
    private val lock = Any()
    private var cached: OnboardingFile? = null

    fun welcomeSeen(): Boolean = synchronized(lock) { current().seen }

    /** The parent chose "Sign in with TubeGuard" or "Use without an account". */
    fun markWelcomeSeen() = synchronized(lock) {
        if (current().seen) return@synchronized
        val next = current().copy(seen = true)
        store.write(next)
        cached = next
    }

    private fun current(): OnboardingFile = cached ?: store.read().also { cached = it }

    companion object {
        @Volatile private var instance: OnboardingRepository? = null

        fun get(context: Context): OnboardingRepository = instance ?: synchronized(this) {
            instance ?: OnboardingRepository(
                JsonFileStore(File(context.applicationContext.filesDir, "welcome.json"), OnboardingFile.serializer()) {
                    OnboardingFile()
                },
            ).also { instance = it }
        }
    }
}
