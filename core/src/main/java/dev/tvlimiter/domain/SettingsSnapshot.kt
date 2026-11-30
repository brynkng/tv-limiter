package dev.tvlimiter.domain

import kotlinx.serialization.Serializable

/**
 * One profile as it is kept in the TubeGuard account. The same fields the backend's ProfileBody has
 * (backend/src/domain/tvSettings.ts), so the file format of profiles.json can change without a backend change.
 */
@Serializable
data class ProfileRecord(
    val id: String,
    val name: String,
    val band: AgeBand,
    val tubeGuardChildId: String? = null,
    val linkChosen: Boolean = false,
    /** Always sent, null when none is picked yet. A backend that never got one from an older build keeps its own. */
    val ageRange: AgeRange? = null,
) {
    fun toProfile() = Profile(id, name, band, tubeGuardChildId, linkChosen, ageRange)

    companion object {
        fun of(profile: Profile) = ProfileRecord(profile.id, profile.name, profile.band, profile.tubeGuardChildId, profile.linkChosen, profile.ageRange)
    }
}

/** One limit as it is kept in the account. [packageName] is null for the whole-TV limit. Mirrors the backend's LimitBody. */
@Serializable
data class LimitRecord(
    val profileId: String,
    val limitId: String,
    val packageName: String?,
    val minutesByDay: List<Int?>,
    val enabled: Boolean,
) {
    /** The record's id in the account: "shared/tv", "abc123/app:com.google.android.youtube.tv". */
    val recordId: String get() = SettingsSnapshot.limitRecordId(profileId, limitId)

    fun toLimit() = Limit(
        id = limitId,
        scope = packageName?.let { LimitScope.App(it) } ?: LimitScope.WholeTv,
        minutesByDay = minutesByDay,
        enabled = enabled,
    )

    companion object {
        fun of(profileId: String, limit: Limit) = LimitRecord(
            profileId = profileId,
            limitId = limit.id,
            packageName = (limit.scope as? LimitScope.App)?.packageName,
            minutesByDay = limit.minutesByDay,
            enabled = limit.enabled,
        )
    }
}

/** An app a parent can start from the TV's home screen, sent so the web app can offer it for a limit. */
@Serializable
data class InstalledApp(val packageName: String, val label: String)

/**
 * The backend's answer to a settings sync: its revision now, what changed in the account since the TV's last sync,
 * and a new parent passkey set in the TubeGuard app that the TV hasn't confirmed yet.
 */
data class SyncReply(val rev: Long, val changes: List<SettingsChange>, val passkey: WebPasskey? = null)

/** A change to one record: saved with a new value, or removed. */
sealed interface SettingsChange {
    val kind: Kind
    val id: String

    enum class Kind(val wire: String) { PROFILE("profile"), LIMIT("limit") }

    data class ProfileSet(val record: ProfileRecord) : SettingsChange {
        override val kind get() = Kind.PROFILE
        override val id get() = record.id
    }

    data class ProfileRemoved(override val id: String) : SettingsChange {
        override val kind get() = Kind.PROFILE
    }

    data class LimitSet(val record: LimitRecord) : SettingsChange {
        override val kind get() = Kind.LIMIT
        override val id get() = record.recordId
    }

    /** [id] is the record id, "profileId/limitId". */
    data class LimitRemoved(override val id: String) : SettingsChange {
        override val kind get() = Kind.LIMIT
        val profileId: String get() = id.substringBefore('/')
        val limitId: String get() = id.substringAfter('/')
    }
}

/**
 * Every profile and limit on the TV, in the shape the account keeps them: profiles by id, limits by
 * "profileId/limitId". Kept in settings-sync.json as the base the TV last agreed on with the account.
 */
@Serializable
data class SettingsSnapshot(
    val profiles: Map<String, ProfileRecord> = emptyMap(),
    val limits: Map<String, LimitRecord> = emptyMap(),
) {
    /** This snapshot with [changes] applied, in order, following the TV's own rules for profiles. */
    fun with(changes: List<SettingsChange>): SettingsSnapshot {
        val p = profiles.toMutableMap()
        val l = limits.toMutableMap()
        for (change in changes) {
            when (change) {
                is SettingsChange.ProfileSet -> p[change.id] = change.record
                // As on the TV: the default profile is never removed, and removing a profile removes its limits.
                is SettingsChange.ProfileRemoved -> if (change.id != Profiles.DEFAULT_ID) {
                    p.remove(change.id)
                    l.keys.removeAll { it.startsWith(change.id + "/") }
                }
                is SettingsChange.LimitSet -> l[change.id] = change.record
                is SettingsChange.LimitRemoved -> l.remove(change.id)
            }
        }
        return SettingsSnapshot(p, l)
    }

    companion object {
        fun limitRecordId(profileId: String, limitId: String) = "$profileId/$limitId"

        /**
         * Captures the TV's settings. [limitsOf] gives one profile's limits. A record the account would refuse
         * is left out, so one odd record can't stop every other one from syncing (see [SettingsRules]).
         */
        fun capture(profiles: List<Profile>, limitsOf: (String) -> List<Limit>): SettingsSnapshot {
            val p = LinkedHashMap<String, ProfileRecord>()
            val l = LinkedHashMap<String, LimitRecord>()
            for (profile in profiles) {
                val record = ProfileRecord.of(profile)
                if (!SettingsRules.isValid(record)) continue
                p[record.id] = record
                for (limit in limitsOf(profile.id)) {
                    val limitRecord = LimitRecord.of(profile.id, limit)
                    if (SettingsRules.isValid(limitRecord)) l[limitRecord.recordId] = limitRecord
                }
            }
            return SettingsSnapshot(p, l)
        }
    }
}

/** The rules the backend checks a record against (backend/src/domain/tvSettings.ts), so the TV sends and applies only what both accept. */
object SettingsRules {
    const val MAX_NAME = 20
    const val MAX_MINUTES = 1440
    private const val MAX_CHILD_ID = 100
    private const val MAX_PACKAGE = 255
    private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")

    fun isPackageName(name: String) = name.length <= MAX_PACKAGE && PACKAGE_NAME.matches(name)

    /** The package a limit id names: null for "tv", the package for "app:<package>". False when the id is neither. */
    private fun limitIdMatches(limitId: String, packageName: String?): Boolean = when {
        limitId == Limit.WHOLE_TV_ID -> packageName == null
        limitId.startsWith("app:") -> packageName != null && limitId == Limit.appLimitId(packageName) && isPackageName(packageName)
        else -> false
    }

    fun isValid(record: ProfileRecord): Boolean =
        Profiles.isValidId(record.id) &&
            record.name.trim().let { it.isNotEmpty() && it.length <= MAX_NAME } &&
            (record.tubeGuardChildId == null || record.tubeGuardChildId.length in 1..MAX_CHILD_ID)

    fun isValid(record: LimitRecord): Boolean =
        Profiles.isValidId(record.profileId) &&
            limitIdMatches(record.limitId, record.packageName) &&
            record.minutesByDay.size == 7 &&
            record.minutesByDay.all { it == null || it in 0..MAX_MINUTES }

    /** Whether a limit record id ("profileId/limitId") is one the account could hold. */
    fun isLimitRecordId(id: String): Boolean {
        val profileId = id.substringBefore('/', missingDelimiterValue = "")
        val limitId = id.substringAfter('/', missingDelimiterValue = "")
        if (!Profiles.isValidId(profileId)) return false
        return limitId == Limit.WHOLE_TV_ID || (limitId.startsWith("app:") && isPackageName(limitId.removePrefix("app:")))
    }
}
