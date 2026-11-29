package dev.tvlimiter.data

import android.content.Context
import dev.tvlimiter.domain.InstalledApp
import dev.tvlimiter.domain.Limit
import dev.tvlimiter.domain.PinRecord
import dev.tvlimiter.domain.Profile
import dev.tvlimiter.service.TrackingService
import dev.tvlimiter.ui.AppPickerActivity
import dev.tvlimiter.ui.BlockActivity

/** The TV's settings for the sync, read and written through the same repositories the rest of the app uses. */
class RepositorySettings(context: Context) : LocalSettings {
    private val app = context.applicationContext

    override fun profiles(): List<Profile> = ProfilesRepository.get(app).profiles()

    override fun limits(profileId: String): List<Limit> = LimitsRepository.get(app, profileId).all()

    override fun saveProfile(profile: Profile) = ProfilesRepository.get(app).upsert(profile)

    override fun deleteProfile(profileId: String) = ProfilesRepository.delete(app, profileId)

    override fun saveLimit(profileId: String, limit: Limit) = LimitsRepository.get(app, profileId).upsert(limit)

    override fun deleteLimit(profileId: String, limitId: String) = LimitsRepository.get(app, profileId).delete(limitId)

    override fun passkeySet(): Boolean = PinRepository.guard(app).hasPin()

    override fun replacePasskey(record: PinRecord) = PinRepository.guard(app).replaceRecord(record)

    /** Launchable apps with their names, leaving out TV Limiter and the home screen, which limits never count. */
    override fun apps(): List<InstalledApp> {
        val pm = app.packageManager
        val homes = TrackingService.homePackages(pm)
        return AppPickerActivity.launchablePackages(pm, app.packageName)
            .filter { it !in homes }
            .map { InstalledApp(it, BlockActivity.appLabel(pm, it)) }
    }
}
