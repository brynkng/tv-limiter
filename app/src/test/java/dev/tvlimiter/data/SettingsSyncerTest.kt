package dev.tvlimiter.data

import dev.tvlimiter.domain.AgeBand
import dev.tvlimiter.domain.InstalledApp
import dev.tvlimiter.domain.Limit
import dev.tvlimiter.domain.LimitScope
import dev.tvlimiter.domain.Profile
import dev.tvlimiter.domain.Profiles
import dev.tvlimiter.domain.TubeGuardWire
import java.io.File
import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsSyncerTest {
    @get:Rule val temp = TemporaryFolder()

    private val youtube = "com.google.android.youtube.tv"

    /** The TV's settings in memory, changed the way the repositories would change them. */
    private class FakeSettings : LocalSettings {
        val profiles = linkedMapOf(Profiles.DEFAULT_ID to Profile(Profiles.DEFAULT_ID, "Kids", AgeBand.YOUNG))
        val limits = mutableMapOf(Profiles.DEFAULT_ID to mutableListOf(Limit.defaultWholeTv()))
        var apps = listOf(InstalledApp("com.netflix.ninja", "Netflix"))
        var passkey = true

        override fun profiles() = profiles.values.toList()
        override fun limits(profileId: String) = limits[profileId].orEmpty().toList()
        override fun saveProfile(profile: Profile) {
            profiles[profile.id] = profile
            limits.getOrPut(profile.id) { mutableListOf(Limit.defaultWholeTv()) }
        }
        override fun deleteProfile(profileId: String) {
            profiles.remove(profileId)
            limits.remove(profileId)
        }
        override fun saveLimit(profileId: String, limit: Limit) {
            val list = limits.getOrPut(profileId) { mutableListOf() }
            list.removeAll { it.id == limit.id }
            list += limit
        }
        override fun deleteLimit(profileId: String, limitId: String) {
            limits[profileId]?.removeAll { it.id == limitId }
        }
        override fun passkeySet() = passkey
        override fun apps() = apps
    }

    private class FakeTransport : TubeGuardTransport {
        val bodies = mutableListOf<String>()
        val replies = ArrayDeque<() -> HttpReply>()
        var onSend: () -> Unit = {}

        override fun post(path: String, token: String?, body: String): HttpReply {
            assertEquals(TubeGuardWire.SETTINGS_SYNC, path)
            assertEquals("token", token)
            bodies += body
            onSend()
            return replies.removeFirst()()
        }

        override fun get(path: String, token: String?): HttpReply = throw AssertionError("no GET here")

        fun reply(status: Int, body: String) = replies.addLast { HttpReply(status, body) }
    }

    private val settings = FakeSettings()
    private val transport = FakeTransport()
    private fun state(file: File = File(temp.root, "settings-sync.json")) =
        SettingsSyncRepository(JsonFileStore(file, SettingsSyncFile.serializer()) { SettingsSyncFile() })
    private val stateRepo by lazy { state() }
    private var token: String? = "token"
    private val syncer by lazy { SettingsSyncer(stateRepo, settings, transport, { token }, wallClockMs = { 1_000L }) }

    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject
    private fun sentChanges(i: Int) = (obj(transport.bodies[i])["changes"] as JsonArray).map { it.jsonObject["id"]!!.jsonPrimitive.content }

    private val webLimit = """{"kind":"limit","id":"shared/app:$youtube","body":{"profileId":"shared","limitId":"app:$youtube","packageName":"$youtube","minutesByDay":[30,30,30,30,30,60,60],"enabled":true}}"""

    @Test
    fun `the first sync uploads everything and saves the base and revision`() {
        transport.reply(200, """{"rev":2,"changes":[]}""")
        assertEquals(SyncResult.Synced(2, 0), syncer.sync())
        assertEquals(setOf("shared", "shared/tv"), sentChanges(0).toSet())
        assertEquals("0", obj(transport.bodies[0])["sinceRev"]!!.jsonPrimitive.content)
        val saved = stateRepo.current()
        assertEquals(2L, saved.lastRev)
        assertEquals(setOf("shared"), saved.base!!.profiles.keys)
        assertEquals(1_000L, saved.lastSyncedAtMs)
        // Kept on disk for the next start.
        assertEquals(2L, state().current().lastRev)
    }

    @Test
    fun `a sync with nothing changed sends no changes and carries the last revision`() {
        transport.reply(200, """{"rev":2,"changes":[]}""")
        transport.reply(200, """{"rev":2,"changes":[]}""")
        syncer.sync()
        syncer.sync()
        assertEquals(emptyList<String>(), sentChanges(1))
        assertEquals("2", obj(transport.bodies[1])["sinceRev"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a web limit in the reply is written to the TV`() {
        transport.reply(200, """{"rev":5,"changes":[$webLimit]}""")
        assertEquals(SyncResult.Synced(5, 1), syncer.sync())
        val limit = settings.limits["shared"]!!.single { it.id == "app:$youtube" }
        assertEquals(LimitScope.App(youtube), limit.scope)
        assertEquals(30, limit.minutesByDay[0])
        // It is now what the TV and the account agree on, so it doesn't go back.
        transport.reply(200, """{"rev":5,"changes":[]}""")
        syncer.sync()
        assertEquals(emptyList<String>(), sentChanges(1))
    }

    @Test
    fun `a reply that removes a profile deletes it on the TV`() {
        settings.saveProfile(Profile("leo1", "Leo", AgeBand.OLDER))
        transport.reply(200, """{"rev":1,"changes":[]}""")
        syncer.sync()
        transport.reply(200, """{"rev":3,"changes":[{"kind":"profile","id":"leo1","body":null},{"kind":"limit","id":"leo1/tv","body":null}]}""")
        syncer.sync()
        assertFalse("leo1" in settings.profiles)
        assertNull(settings.limits["leo1"])
    }

    @Test
    fun `a change made on the TV while the sync was out is kept and sent next time`() {
        transport.onSend = {
            settings.saveLimit("shared", Limit(Limit.appLimitId(youtube), LimitScope.App(youtube), List(7) { 45 }))
            transport.onSend = {}
        }
        transport.reply(200, """{"rev":5,"changes":[$webLimit]}""")
        syncer.sync()
        assertEquals(45, settings.limits["shared"]!!.single { it.id == "app:$youtube" }.minutesByDay[0])
        transport.reply(200, """{"rev":6,"changes":[]}""")
        syncer.sync()
        assertEquals(listOf("shared/app:$youtube"), sentChanges(1))
    }

    @Test
    fun `the app list is sent the first time and again only when it changes`() {
        repeat(3) { transport.reply(200, """{"rev":1,"changes":[]}""") }
        syncer.sync()
        syncer.sync()
        settings.apps = settings.apps + InstalledApp(youtube, "YouTube")
        syncer.sync()
        assertTrue(obj(transport.bodies[0]).containsKey("apps"))
        assertFalse(obj(transport.bodies[1]).containsKey("apps"))
        assertEquals(2, (obj(transport.bodies[2])["apps"] as JsonArray).size)
    }

    @Test
    fun `the TV says whether a passkey is set and nothing more`() {
        settings.passkey = false
        transport.reply(200, """{"rev":1,"changes":[]}""")
        syncer.sync()
        assertEquals("false", obj(transport.bodies[0])["passkeySet"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a 401 reports the TV was removed and leaves its settings alone`() {
        transport.reply(401, """{"error":"unauthorized"}""")
        assertEquals(SyncResult.Disconnected, syncer.sync())
        assertEquals(setOf("shared"), settings.profiles.keys)
        assertNull(stateRepo.current().base)
    }

    @Test
    fun `a failed sync leaves the base and revision as they were, and sends the same changes again`() {
        transport.replies.addLast { throw IOException("offline") }
        assertEquals(SyncResult.Failed, syncer.sync())
        transport.reply(500, "")
        assertEquals(SyncResult.Failed, syncer.sync())
        transport.reply(400, """{"error":"invalid_change"}""")
        assertEquals(SyncResult.Failed, syncer.sync())
        transport.reply(200, "not json")
        assertEquals(SyncResult.Failed, syncer.sync())
        assertEquals(SettingsSyncFile(), stateRepo.current())
        assertEquals(sentChanges(0), sentChanges(3))
    }

    @Test
    fun `nothing is sent while the TV is not signed in`() {
        token = null
        assertEquals(SyncResult.NotSignedIn, syncer.sync())
        assertTrue(transport.bodies.isEmpty())
    }

    @Test
    fun `clearing the sync file makes the next sync a fresh upload`() {
        repeat(2) { transport.reply(200, """{"rev":4,"changes":[]}""") }
        syncer.sync()
        stateRepo.clear()
        syncer.sync()
        assertEquals("0", obj(transport.bodies[1])["sinceRev"]!!.jsonPrimitive.content)
        assertEquals(setOf("shared", "shared/tv"), sentChanges(1).toSet())
    }
}
