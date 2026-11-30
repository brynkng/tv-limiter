package dev.tvlimiter.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsSyncWireTest {
    private val profile = ProfileRecord("leo1", "Leo", AgeBand.OLDER, tubeGuardChildId = null, linkChosen = true)
    private val limit = LimitRecord("leo1", "app:com.netflix.ninja", "com.netflix.ninja", listOf(30, null, 30, null, 30, 90, 90), true)

    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `a sync body carries the version, revision, passkey flag and changes, in the backend's shapes`() {
        val body = obj(
            TubeGuardWire.syncBody(
                sinceRev = 7,
                passkeySet = true,
                changes = listOf(SettingsChange.ProfileSet(profile), SettingsChange.LimitSet(limit), SettingsChange.LimitRemoved("shared/app:com.x.y")),
            ),
        )
        assertEquals(setOf("schemaVersion", "sinceRev", "passkeySet", "changes"), body.keys)
        assertEquals("1", body["schemaVersion"]!!.jsonPrimitive.content)
        assertEquals("7", body["sinceRev"]!!.jsonPrimitive.content)
        val changes = body["changes"] as JsonArray
        val p = changes[0].jsonObject
        assertEquals("profile", p["kind"]!!.jsonPrimitive.content)
        assertEquals("leo1", p["id"]!!.jsonPrimitive.content)
        assertEquals(setOf("id", "name", "band", "tubeGuardChildId", "linkChosen", "ageRange"), p["body"]!!.jsonObject.keys)
        // Sent as null when skipped, so the backend knows this build has the field and clears it.
        assertEquals(JsonNull, p["body"]!!.jsonObject["ageRange"])
        assertEquals("OLDER", p["body"]!!.jsonObject["band"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, p["body"]!!.jsonObject["tubeGuardChildId"])
        val l = changes[1].jsonObject
        assertEquals("leo1/app:com.netflix.ninja", l["id"]!!.jsonPrimitive.content)
        assertEquals(setOf("profileId", "limitId", "packageName", "minutesByDay", "enabled"), l["body"]!!.jsonObject.keys)
        assertEquals("[30,null,30,null,30,90,90]", l["body"]!!.jsonObject["minutesByDay"].toString())
        assertEquals(JsonNull, changes[2].jsonObject["body"])
    }

    @Test
    fun `the TV never sends its passkey, only whether one is set`() {
        val text = TubeGuardWire.syncBody(0, passkeySet = false, changes = emptyList())
        assertEquals("""{"schemaVersion":1,"sinceRev":0,"passkeySet":false,"changes":[]}""", text)
    }

    @Test
    fun `the app list goes along only when given, without names the backend would refuse`() {
        val body = obj(
            TubeGuardWire.syncBody(
                0,
                true,
                emptyList(),
                apps = listOf(InstalledApp("com.netflix.ninja", "Netflix"), InstalledApp("nodots", "Broken"), InstalledApp("com.x.y", "x".repeat(150))),
            ),
        )
        val apps = body["apps"] as JsonArray
        assertEquals(listOf("com.netflix.ninja", "com.x.y"), apps.map { it.jsonObject["packageName"]!!.jsonPrimitive.content })
        assertEquals(100, apps[1].jsonObject["label"]!!.jsonPrimitive.content.length)
        assertFalse(obj(TubeGuardWire.syncBody(0, true, emptyList())).containsKey("apps"))
    }

    @Test
    fun `a sync body round trips through the reply reader`() {
        val changes = listOf(
            SettingsChange.ProfileSet(profile),
            SettingsChange.LimitSet(limit),
            SettingsChange.ProfileRemoved("ana2"),
            SettingsChange.LimitRemoved("ana2/tv"),
        )
        val sent = obj(TubeGuardWire.syncBody(3, true, changes))
        val reply = TubeGuardWire.syncReply("""{"rev":9,"changes":${sent["changes"]}}""")!!
        assertEquals(9L, reply.rev)
        assertEquals(changes, reply.changes)
    }

    @Test
    fun `an age range goes out under the backend's names and comes back the same`() {
        val withAge = profile.copy(band = AgeBand.TEEN, ageRange = AgeRange.AGE_13_PLUS)
        val sent = obj(TubeGuardWire.syncBody(0, true, listOf(SettingsChange.ProfileSet(withAge))))
        val body = (sent["changes"] as JsonArray)[0].jsonObject["body"]!!.jsonObject
        assertEquals("13plus", body["ageRange"]!!.jsonPrimitive.content)
        val names = AgeRange.entries.map { Json.encodeToString(AgeRange.serializer(), it) }
        assertEquals(listOf("\"under7\"", "\"7to9\"", "\"10to12\"", "\"13plus\""), names)
        assertEquals(listOf(SettingsChange.ProfileSet(withAge)), TubeGuardWire.syncReply("""{"rev":2,"changes":${sent["changes"]}}""")!!.changes)
    }

    @Test
    fun `a profile from an older backend has no age range, and one the TV doesn't know is left out`() {
        val reply = TubeGuardWire.syncReply(
            """
            {"rev":5,"changes":[
              {"kind":"profile","id":"leo1","body":{"id":"leo1","name":"Leo","band":"OLDER","tubeGuardChildId":null,"linkChosen":true}},
              {"kind":"profile","id":"ana2","body":{"id":"ana2","name":"Ana","band":"YOUNG","tubeGuardChildId":null,"linkChosen":false,"ageRange":"3to5"}}
            ]}
            """.trimIndent(),
        )!!
        assertEquals(listOf<SettingsChange>(SettingsChange.ProfileSet(profile)), reply.changes)
    }

    @Test
    fun `unknown reply fields are ignored, and a change the TV can't read is left out`() {
        val reply = TubeGuardWire.syncReply(
            """
            {"rev":4,"newThing":true,"changes":[
              {"kind":"limit","id":"shared/tv","body":{"profileId":"shared","limitId":"tv","packageName":null,"minutesByDay":[60,60,60,60,60,null,null],"enabled":true,"extra":1}},
              {"kind":"gadget","id":"x","body":null},
              {"kind":"profile","id":"leo1","body":{"id":"other","name":"Leo","band":"OLDER","tubeGuardChildId":null,"linkChosen":false}},
              {"kind":"profile","id":"ana2","body":{"id":"ana2","name":"Ana","band":"BABY","tubeGuardChildId":null,"linkChosen":false}}
            ]}
            """.trimIndent(),
        )!!
        assertEquals(4L, reply.rev)
        assertEquals(
            listOf<SettingsChange>(SettingsChange.LimitSet(LimitRecord("shared", "tv", null, listOf(60, 60, 60, 60, 60, null, null), true))),
            reply.changes,
        )
    }

    @Test
    fun `a reply without a revision or changes can't be used`() {
        assertNull(TubeGuardWire.syncReply("not json"))
        assertNull(TubeGuardWire.syncReply("""{"changes":[]}"""))
        assertNull(TubeGuardWire.syncReply("""{"rev":1}"""))
        assertNull(TubeGuardWire.syncReply("""{"rev":-1,"changes":[]}"""))
    }

    @Test
    fun `a reply's web passkey is read, and one of the wrong shape is left out`() {
        val salt = "000102030405060708090a0b0c0d0e0f"
        val hash = "6ab003d751ea24fd7958f31d4f8fbbc8b397ef679db7ebf35de74f82ccb603b3"
        val good = TubeGuardWire.syncReply("""{"rev":3,"changes":[],"passkey":{"id":"p1","salt":"$salt","hash":"$hash","iterations":10000}}""")!!
        org.junit.Assert.assertEquals(WebPasskey("p1", salt, hash, 10_000), good.passkey)
        val bad = TubeGuardWire.syncReply("""{"rev":3,"changes":[],"passkey":{"id":"p1","salt":"$salt","hash":"$hash","iterations":"lots"}}""")!!
        org.junit.Assert.assertNull(bad.passkey)
        org.junit.Assert.assertNull(TubeGuardWire.syncReply("""{"rev":3,"changes":[]}""")!!.passkey)
    }

    @Test
    fun `the sync body says which web passkey the TV saved, only when it saved one`() {
        val with = kotlinx.serialization.json.Json.parseToJsonElement(TubeGuardWire.syncBody(1, true, emptyList(), null, "p1")).jsonObject
        org.junit.Assert.assertEquals("p1", with["passkeyApplied"]!!.jsonPrimitive.content)
        val without = kotlinx.serialization.json.Json.parseToJsonElement(TubeGuardWire.syncBody(1, true, emptyList())).jsonObject
        org.junit.Assert.assertNull(without["passkeyApplied"])
    }
}
