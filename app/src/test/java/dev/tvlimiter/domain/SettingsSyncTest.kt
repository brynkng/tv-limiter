package dev.tvlimiter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSyncTest {
    private val youtube = "com.google.android.youtube.tv"
    private val netflix = "com.netflix.ninja"

    private val kids = Profile(Profiles.DEFAULT_ID, "Kids", AgeBand.YOUNG)
    private val leo = Profile("leo1", "Leo", AgeBand.OLDER, tubeGuardChildId = "c1", linkChosen = true)

    private fun tv(minutes: Int = 180, enabled: Boolean = false) = Limit(Limit.WHOLE_TV_ID, LimitScope.WholeTv, List(7) { minutes }, enabled)
    private fun app(pkg: String, minutes: Int? = 60) = Limit(Limit.appLimitId(pkg), LimitScope.App(pkg), List(7) { minutes })

    private fun snapshot(vararg profiles: Pair<Profile, List<Limit>>) =
        SettingsSnapshot.capture(profiles.map { it.first }) { id -> profiles.first { it.first.id == id }.second }

    private val start = snapshot(kids to listOf(tv(), app(youtube)), leo to listOf(tv()))

    private fun limitSet(profileId: String, limit: Limit) = SettingsChange.LimitSet(LimitRecord.of(profileId, limit))

    @Test
    fun `the first sync sends every profile and limit`() {
        val changes = SettingsSync.localChanges(null, start)
        assertEquals(5, changes.size)
        assertEquals(setOf("shared", "leo1"), changes.filterIsInstance<SettingsChange.ProfileSet>().map { it.id }.toSet())
        assertEquals(setOf("shared/tv", "shared/app:$youtube", "leo1/tv"), changes.filterIsInstance<SettingsChange.LimitSet>().map { it.id }.toSet())
    }

    @Test
    fun `with nothing changed there is nothing to send`() {
        assertEquals(emptyList<SettingsChange>(), SettingsSync.localChanges(start, start))
    }

    @Test
    fun `a changed limit, a new profile and a removed app limit each show up once`() {
        val ana = Profile("ana2", "Ana", AgeBand.TEEN)
        val now = snapshot(kids to listOf(tv(120)), leo to listOf(tv()), ana to listOf(tv()))
        val changes = SettingsSync.localChanges(start, now)
        assertEquals(
            setOf(
                limitSet("shared", tv(120)),
                SettingsChange.ProfileSet(ProfileRecord.of(ana)),
                limitSet("ana2", tv()),
                SettingsChange.LimitRemoved("shared/app:$youtube"),
            ),
            changes.toSet(),
        )
        assertEquals(4, changes.size)
    }

    @Test
    fun `a removed profile goes with all its limits, the default profile and a kept profile's whole-TV limit never do`() {
        val withoutLeo = snapshot(kids to listOf(tv(), app(youtube)))
        assertEquals(
            setOf(SettingsChange.ProfileRemoved("leo1"), SettingsChange.LimitRemoved("leo1/tv")),
            SettingsSync.localChanges(start, withoutLeo).toSet(),
        )
        // A TV whose files lost these somehow still never asks the account to remove them.
        val odd = SettingsSnapshot(profiles = start.profiles - "shared", limits = start.limits - "leo1/tv")
        assertEquals(emptyList<SettingsChange>(), SettingsSync.localChanges(start, odd))
    }

    @Test
    fun `a record the account would refuse is never captured`() {
        val oddId = Limit("weird", LimitScope.App(youtube), List(7) { 30 })
        val tooLong = Limit(Limit.appLimitId(netflix), LimitScope.App(netflix), List(7) { 2000 })
        val badPackage = Limit(Limit.appLimitId("nodots"), LimitScope.App("nodots"), List(7) { 30 })
        val captured = snapshot(kids to listOf(tv(), oddId, tooLong, badPackage))
        assertEquals(setOf("shared/tv"), captured.limits.keys)
        val blankName = Profile("blank", "  ", AgeBand.YOUNG)
        assertFalse("blank" in snapshot(kids to listOf(tv()), blankName to listOf(tv())).profiles)
    }

    @Test
    fun `a remote change to a record the TV did not touch is applied`() {
        val web = limitSet("shared", app(youtube, 30))
        val plan = SettingsSync.plan(captured = start, current = start, remote = listOf(web))
        assertEquals(listOf<SettingsChange>(web), plan.apply)
    }

    @Test
    fun `a remote change to a record edited on the TV during the sync is skipped and goes out next time`() {
        val web = limitSet("shared", app(youtube, 30))
        val editedMeanwhile = snapshot(kids to listOf(tv(), app(youtube, 45)), leo to listOf(tv()))
        val plan = SettingsSync.plan(captured = start, current = editedMeanwhile, remote = listOf(web))
        assertEquals(emptyList<SettingsChange>(), plan.apply)
        assertEquals(listOf<SettingsChange>(limitSet("shared", app(youtube, 45))), SettingsSync.localChanges(plan.base, editedMeanwhile))
    }

    @Test
    fun `an edit on the TV during the sync to another record is sent next time too`() {
        val web = limitSet("shared", app(youtube, 30))
        val editedMeanwhile = snapshot(kids to listOf(tv(90), app(youtube)), leo to listOf(tv()))
        val plan = SettingsSync.plan(start, editedMeanwhile, listOf(web))
        assertEquals(listOf<SettingsChange>(web), plan.apply)
        val after = editedMeanwhile.with(plan.apply)
        assertEquals(listOf<SettingsChange>(limitSet("shared", tv(90))), SettingsSync.localChanges(plan.base, after))
    }

    @Test
    fun `the new base equals the merged result, so the next diff with no edits is empty`() {
        val ana = Profile("ana2", "Ana", AgeBand.TEEN)
        val remote = listOf(
            limitSet("shared", tv(60, enabled = true)),
            SettingsChange.ProfileSet(ProfileRecord.of(ana)),
            limitSet("ana2", tv()),
            limitSet("ana2", app(netflix)),
            SettingsChange.ProfileRemoved("leo1"),
            SettingsChange.LimitRemoved("leo1/tv"),
        )
        val plan = SettingsSync.plan(start, start, remote)
        val after = start.with(plan.apply)
        assertEquals(plan.base, after)
        assertEquals(emptyList<SettingsChange>(), SettingsSync.localChanges(plan.base, after))
    }

    @Test
    fun `a remote new profile arrives with its limits, profile first`() {
        val ana = Profile("ana2", "Ana", AgeBand.TEEN)
        val remote = listOf(limitSet("ana2", tv()), SettingsChange.ProfileSet(ProfileRecord.of(ana)), limitSet("ana2", app(netflix)))
        val apply = SettingsSync.plan(start, start, remote).apply
        assertEquals(SettingsChange.ProfileSet(ProfileRecord.of(ana)), apply.first())
        assertEquals(setOf("ana2/tv", "ana2/app:$netflix"), apply.drop(1).map { it.id }.toSet())
    }

    @Test
    fun `a remote profile removal removes the profile, last, and its limit removals are left to it`() {
        val remote = listOf(SettingsChange.LimitRemoved("leo1/tv"), SettingsChange.ProfileRemoved("leo1"), limitSet("shared", tv(30)))
        val apply = SettingsSync.plan(start, start, remote).apply
        assertEquals(listOf(limitSet("shared", tv(30)), SettingsChange.ProfileRemoved("leo1")), apply)
    }

    @Test
    fun `a remote removal of the default profile or a kept profile's whole-TV limit is ignored`() {
        val remote = listOf(SettingsChange.ProfileRemoved("shared"), SettingsChange.LimitRemoved("leo1/tv"))
        val plan = SettingsSync.plan(start, start, remote)
        assertEquals(emptyList<SettingsChange>(), plan.apply)
        // The TV puts the whole-TV limit back in the account next time. The default profile was never gone from the base.
        assertEquals(listOf<SettingsChange>(limitSet("leo1", tv())), SettingsSync.localChanges(plan.base, start))
    }

    @Test
    fun `a remote limit for a profile the TV doesn't have, and that doesn't arrive, is skipped`() {
        val apply = SettingsSync.plan(start, start, listOf(limitSet("ghost1", tv()))).apply
        assertEquals(emptyList<SettingsChange>(), apply)
    }

    @Test
    fun `a profile edited on the TV while the account removed it is kept with its limits`() {
        val renamed = leo.copy(name = "Leonard")
        val current = snapshot(kids to listOf(tv(), app(youtube)), renamed to listOf(tv(), app(netflix)))
        val captured = snapshot(kids to listOf(tv(), app(youtube)), leo to listOf(tv(), app(netflix)))
        val remote = listOf(SettingsChange.ProfileRemoved("leo1"), SettingsChange.LimitRemoved("leo1/tv"), SettingsChange.LimitRemoved("leo1/app:$netflix"))
        val plan = SettingsSync.plan(captured, current, remote)
        assertEquals(emptyList<SettingsChange>(), plan.apply)
        // And it goes back to the account whole.
        assertEquals(setOf("leo1", "leo1/tv", "leo1/app:$netflix"), SettingsSync.localChanges(plan.base, current).map { it.id }.toSet())
    }

    @Test
    fun `a remote record the TV can't save is skipped, and the TV's own goes back`() {
        val bad = SettingsChange.LimitSet(LimitRecord("shared", "tv", null, List(7) { 5000 }, true))
        val plan = SettingsSync.plan(start, start, listOf(bad))
        assertEquals(emptyList<SettingsChange>(), plan.apply)
        assertEquals(listOf<SettingsChange>(limitSet("shared", tv())), SettingsSync.localChanges(plan.base, start))
    }

    @Test
    fun `when the same record comes twice the later one wins`() {
        val apply = SettingsSync.plan(start, start, listOf(limitSet("shared", tv(10)), limitSet("shared", tv(20)))).apply
        assertEquals(listOf<SettingsChange>(limitSet("shared", tv(20))), apply)
    }

    @Test
    fun `records turn back into the TV's own profiles and limits`() {
        assertEquals(leo, ProfileRecord.of(leo).toProfile())
        assertEquals(app(youtube, null), LimitRecord.of("shared", app(youtube, null)).toLimit())
        assertEquals(tv(), LimitRecord.of("shared", tv()).toLimit())
        assertTrue(SettingsRules.isLimitRecordId("leo1/app:$youtube"))
        assertFalse(SettingsRules.isLimitRecordId("leo1"))
        assertFalse(SettingsRules.isLimitRecordId("Leo/tv"))
    }
}
