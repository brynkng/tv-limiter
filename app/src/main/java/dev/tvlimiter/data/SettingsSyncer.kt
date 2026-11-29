package dev.tvlimiter.data

import dev.tvlimiter.domain.InstalledApp
import dev.tvlimiter.domain.Limit
import dev.tvlimiter.domain.PinRecord
import dev.tvlimiter.domain.Profile
import dev.tvlimiter.domain.SettingsChange
import dev.tvlimiter.domain.SettingsSnapshot
import dev.tvlimiter.domain.SettingsSync
import dev.tvlimiter.domain.TubeGuardWire
import dev.tvlimiter.domain.UploadOutcome
import java.io.IOException
import java.security.MessageDigest

/** The TV's own settings, as the sync reads and changes them. The real one goes through the repositories. */
interface LocalSettings {
    fun profiles(): List<Profile>

    fun limits(profileId: String): List<Limit>

    /** Adds or updates a profile. A new one gets its limits in the changes that follow it. */
    fun saveProfile(profile: Profile)

    /** Removes a profile with its limits, time used, history and passkey. Never called for the default profile. */
    fun deleteProfile(profileId: String)

    fun saveLimit(profileId: String, limit: Limit)

    /** Never called for a whole-TV limit. */
    fun deleteLimit(profileId: String, limitId: String)

    /** Whether a parent passkey is set. The passkey itself never leaves the TV. */
    fun passkeySet(): Boolean

    /** Saves a parent passkey set in the TubeGuard app, as a fresh record with no lockout. */
    fun replacePasskey(record: PinRecord)

    /** The apps a parent could set a limit for. */
    fun apps(): List<InstalledApp>
}

sealed interface SyncResult {
    /** The account and the TV agree, as of [rev]. [applied] changes came from the account. */
    data class Synced(val rev: Long, val applied: Int) : SyncResult

    /** Not signed in. Nothing was sent. */
    data object NotSignedIn : SyncResult

    /** The account couldn't be reached, or refused or garbled the sync. Try again later; the base is unchanged. */
    data object Failed : SyncResult

    /** The token no longer works: a parent removed this TV. */
    data object Disconnected : SyncResult
}

/**
 * One settings sync with the account. It runs on the TubeGuard worker thread, never on the tracking path, and
 * enforcement never waits on it. A sync that fails leaves the base and revision as they were, so the next one
 * sends the same changes again.
 */
class SettingsSyncer(
    private val state: SettingsSyncRepository,
    private val local: LocalSettings,
    private val transport: TubeGuardTransport,
    private val token: () -> String?,
    private val wallClockMs: () -> Long = System::currentTimeMillis,
) {
    fun sync(): SyncResult {
        val deviceToken = token() ?: return SyncResult.NotSignedIn
        val saved = state.current()
        val captured = capture()
        val changes = SettingsSync.localChanges(saved.base, captured)
        val apps = local.apps().sortedBy { it.packageName }
        val appsKey = appsKey(apps)
        val sendApps = appsKey != saved.appsKey
        val body = TubeGuardWire.syncBody(saved.lastRev, local.passkeySet(), changes, if (sendApps) apps else null, saved.passkeyApplied)
        val reply = try {
            transport.post(TubeGuardWire.SETTINGS_SYNC, deviceToken, body)
        } catch (e: IOException) {
            return SyncResult.Failed
        }
        when (UploadOutcome.of(reply.status)) {
            UploadOutcome.Sent -> Unit
            UploadOutcome.Disconnected -> return SyncResult.Disconnected
            // A refused sync is sent again as it is next time, so a bug shows up rather than half a sync landing.
            UploadOutcome.Rejected, UploadOutcome.Retry -> return SyncResult.Failed
        }
        val answer = TubeGuardWire.syncReply(reply.body) ?: return SyncResult.Failed
        // Read again: a parent may have changed something on the TV while the request was out.
        val plan = SettingsSync.plan(captured, capture(), answer.changes)
        plan.apply.forEach(::applyChange)
        // A new parent passkey from the TubeGuard app. One the TV already saved and told the account about is not
        // saved again, so a reply that crossed with that news can't reset a lockout.
        val passkey = answer.passkey?.takeIf { it.id != saved.passkeyApplied }
        passkey?.let { local.replacePasskey(it.toRecord()) }
        val now = wallClockMs()
        state.save(
            saved.copy(
                lastRev = answer.rev,
                base = plan.base,
                appsKey = if (sendApps) appsKey else saved.appsKey,
                lastSyncedAtMs = now,
                // Told once: kept until a reply no longer carries that change.
                passkeyApplied = passkey?.id ?: saved.passkeyApplied?.takeIf { answer.passkey?.id == it },
                passkeyNoticeAtMs = if (passkey != null) now else state.current().passkeyNoticeAtMs,
            ),
        )
        return SyncResult.Synced(answer.rev, plan.apply.size)
    }

    private fun capture() = SettingsSnapshot.capture(local.profiles(), local::limits)

    private fun applyChange(change: SettingsChange) {
        when (change) {
            is SettingsChange.ProfileSet -> local.saveProfile(change.record.toProfile())
            is SettingsChange.ProfileRemoved -> local.deleteProfile(change.id)
            is SettingsChange.LimitSet -> local.saveLimit(change.record.profileId, change.record.toLimit())
            is SettingsChange.LimitRemoved -> local.deleteLimit(change.profileId, change.limitId)
        }
    }

    companion object {
        /** A short fingerprint of the app list. Only compared on this TV, never sent. */
        fun appsKey(apps: List<InstalledApp>): String {
            val text = apps.sortedBy { it.packageName }.joinToString("\n") { "${it.packageName}\t${it.label}" }
            return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }
}
