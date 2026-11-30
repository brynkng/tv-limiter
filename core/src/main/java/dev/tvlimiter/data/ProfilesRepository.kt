package dev.tvlimiter.data

import android.content.Context
import dev.tvlimiter.domain.AgeRange
import dev.tvlimiter.domain.Limit
import dev.tvlimiter.domain.Profile
import dev.tvlimiter.domain.ProfileLinks
import dev.tvlimiter.domain.TubeGuardChild
import dev.tvlimiter.domain.Profiles
import dev.tvlimiter.domain.ProfilesFile
import dev.tvlimiter.domain.Viewer
import java.io.File

/**
 * The list of profiles, in profiles.json. A TV without the file has only the default
 * profile, whose files are the ones every install before profiles already had.
 */
class ProfilesRepository(private val store: JsonFileStore<ProfilesFile>) {
    private val lock = Any()
    private var cached: ProfilesFile? = null

    fun current(): ProfilesFile = synchronized(lock) { cached ?: store.read().withDefault().also { cached = it } }

    fun profiles(): List<Profile> = current().profiles

    fun find(id: String): Profile? = current().find(id)

    fun upsert(profile: Profile) = synchronized(lock) { save(current().withProfile(profile)) }

    /** Links the only profile to the TV's only TubeGuard child, when that applies. Returns true if it changed. */
    fun autoLink(children: List<TubeGuardChild>): Boolean = synchronized(lock) {
        val linked = ProfileLinks.autoLinked(current().profiles, children) ?: return@synchronized false
        save(current().withProfile(linked))
        true
    }

    /** Gives every profile linked to a listed child that child's name. Returns true if any changed. */
    fun matchChildNames(children: List<TubeGuardChild>): Boolean = synchronized(lock) {
        val renamed = ProfileLinks.withChildNames(current().profiles, children)
        if (renamed.isEmpty()) return@synchronized false
        save(renamed.fold(current()) { file, profile -> file.withProfile(profile) })
        true
    }

    fun remove(id: String) = synchronized(lock) { save(current().without(id)) }

    private fun save(file: ProfilesFile) {
        store.write(file)
        cached = file
    }

    companion object {
        @Volatile private var instance: ProfilesRepository? = null

        fun get(context: Context): ProfilesRepository = instance ?: synchronized(this) {
            instance ?: ProfilesRepository(
                JsonFileStore(File(context.applicationContext.filesDir, "profiles.json"), ProfilesFile.serializer()) {
                    ProfilesFile()
                },
            ).also { instance = it }
        }

        /**
         * Adds a profile whose limits and bedtime start as a copy of the default profile's. [tubeGuardChildId] links it to
         * that TubeGuard child and counts as a parent's choice.
         */
        fun add(context: Context, name: String, ageRange: AgeRange, tubeGuardChildId: String? = null): Profile {
            val repo = get(context)
            val profile = Profiles.newProfile(repo.profiles().map { it.id }.toSet(), name, ageRange, tubeGuardChildId)
            val shared: List<Limit> = LimitsRepository.get(context).all()
            LimitsRepository.get(context, profile.id).replaceAll(shared)
            BedtimeRepository.get(context, profile.id).replace(BedtimeRepository.get(context).bedtime())
            repo.upsert(profile)
            return profile
        }

        /** Deletes a profile with its limits, bedtime, usage, history and passkey. The default profile stays. */
        fun delete(context: Context, id: String) {
            if (id == Profiles.DEFAULT_ID) return
            // Stop counting for this profile first, so the tracking service doesn't write its files again.
            if (Viewer.shared.current == id) Viewer.shared.end()
            get(context).remove(id)
            LimitsRepository.forget(id)
            BedtimeRepository.forget(id)
            UsageRepository.forget(id)
            HistoryRepository.forget(id)
            PinRepository.forget(id)
            Profiles.folder(context.applicationContext.filesDir, id).deleteRecursively()
        }
    }
}
