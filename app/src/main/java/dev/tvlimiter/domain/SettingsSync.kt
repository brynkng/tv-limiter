package dev.tvlimiter.domain

/**
 * The pure part of keeping a signed-in TV's settings in step with the TubeGuard account.
 *
 * The TV keeps a base: the settings as it last agreed on them with the account. Each sync it compares what it
 * has now with the base ([localChanges]) and sends only the difference. The account stores those (the last
 * change to reach it wins, per record) and sends back what changed there since the TV's last sync. The TV then
 * applies those ([plan]), except where a parent changed the same record on the TV while the sync was running:
 * that edit is kept and goes out with the next sync, so it wins.
 *
 * The TV's own files stay what enforcement reads. Nothing here touches them; the sync runner does that with the
 * changes [plan] returns.
 */
object SettingsSync {
    /**
     * What changed on the TV since [base], or everything when there is no base yet (the first sync after signing
     * in). The default profile and a profile's whole-TV limit are never sent as removed while their profile is still
     * here, since the account refuses that.
     */
    fun localChanges(base: SettingsSnapshot?, current: SettingsSnapshot): List<SettingsChange> {
        val before = base ?: SettingsSnapshot()
        val changes = ArrayList<SettingsChange>()
        for ((id, record) in current.profiles) if (before.profiles[id] != record) changes += SettingsChange.ProfileSet(record)
        for ((id, record) in current.limits) if (before.limits[id] != record) changes += SettingsChange.LimitSet(record)
        for (id in before.profiles.keys) {
            if (id !in current.profiles && id != Profiles.DEFAULT_ID) changes += SettingsChange.ProfileRemoved(id)
        }
        for (id in before.limits.keys) {
            if (id in current.limits) continue
            val removed = SettingsChange.LimitRemoved(id)
            if (removed.limitId == Limit.WHOLE_TV_ID && removed.profileId in current.profiles) continue
            changes += removed
        }
        return changes
    }

    /** What to do after a sync: the changes to make on the TV, in a safe order, and the base to keep. */
    data class Plan(val apply: List<SettingsChange>, val base: SettingsSnapshot)

    /**
     * Merges what the account sent back.
     *
     * - [captured] is the TV's settings when the sync started (what [localChanges] was worked out from, and sent).
     * - [current] is the TV's settings now, after the reply came.
     * - [remote] is what the account sent back.
     *
     * A remote change is applied only where the TV's record still equals what was captured. The new base is what
     * the account now holds, [captured] with [remote] on top, so a record the TV changed during the sync, or a remote
     * change the TV could not use, differs from the base and goes out next time.
     */
    fun plan(captured: SettingsSnapshot, current: SettingsSnapshot, remote: List<SettingsChange>): Plan {
        val base = captured.with(remote)
        val profilesSet = ArrayList<SettingsChange.ProfileSet>()
        val keptProfiles = HashSet<String>()
        val profilesRemoved = ArrayList<SettingsChange.ProfileRemoved>()
        val limits = ArrayList<SettingsChange>()
        // Each record's last remote change wins, as it did on the server.
        val latest = LinkedHashMap<Pair<SettingsChange.Kind, String>, SettingsChange>()
        for (change in remote) {
            latest.remove(change.kind to change.id)
            latest[change.kind to change.id] = change
        }
        for (change in latest.values) {
            if (!usable(change)) continue
            val untouched = when (change.kind) {
                SettingsChange.Kind.PROFILE -> current.profiles[change.id] == captured.profiles[change.id]
                SettingsChange.Kind.LIMIT -> current.limits[change.id] == captured.limits[change.id]
            }
            if (!untouched) {
                if (change is SettingsChange.ProfileRemoved) keptProfiles += change.id
                continue
            }
            when (change) {
                is SettingsChange.ProfileSet -> profilesSet += change
                is SettingsChange.ProfileRemoved -> profilesRemoved += change
                is SettingsChange.LimitSet, is SettingsChange.LimitRemoved -> limits += change
            }
        }
        val removedIds = profilesRemoved.map { it.id }.toSet()
        val profileIdsAfter = current.profiles.keys + profilesSet.map { it.id } - removedIds
        val limitChanges = limits.filter { change ->
            val profileId = when (change) {
                is SettingsChange.LimitSet -> change.record.profileId
                is SettingsChange.LimitRemoved -> change.profileId
                else -> return@filter false
            }
            // A removed profile takes its limits with it, and a limit for a profile the TV doesn't have is skipped.
            if (profileId !in profileIdsAfter) return@filter false
            if (change !is SettingsChange.LimitRemoved) return@filter true
            // A profile always keeps its whole-TV limit. A profile the TV kept, because a parent edited it here while
            // the account removed it, keeps all its limits, and they go back to the account next sync.
            change.limitId != Limit.WHOLE_TV_ID && change.profileId !in keptProfiles
        }
        // Profiles first, so their limits have somewhere to go; removed profiles last.
        return Plan(profilesSet + limitChanges + profilesRemoved, base)
    }

    /** A remote change the TV can save. Anything else is left out, and the TV's own record goes back next sync. */
    private fun usable(change: SettingsChange): Boolean = when (change) {
        is SettingsChange.ProfileSet -> SettingsRules.isValid(change.record)
        is SettingsChange.ProfileRemoved -> Profiles.isValidId(change.id) && change.id != Profiles.DEFAULT_ID
        is SettingsChange.LimitSet -> SettingsRules.isValid(change.record)
        is SettingsChange.LimitRemoved -> SettingsRules.isLimitRecordId(change.id)
    }
}
