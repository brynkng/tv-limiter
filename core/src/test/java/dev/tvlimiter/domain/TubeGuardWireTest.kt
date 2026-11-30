package dev.tvlimiter.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TubeGuardWireTest {
    private fun obj(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private val report = QueuedReport("A title", "A channel", 213, startElapsedMs = 10_000, startWallMs = 5_000_000, bootCount = 7)

    @Test
    fun `a report body has exactly the fields the backend reads`() {
        val body = obj(TubeGuardWire.reportBody(report, Moment(70_000, 5_060_000), currentBootCount = 7))
        assertEquals(setOf("title", "channel", "app", "ageMs", "bootCount", "currentBootCount", "durationSec"), body.keys)
        assertEquals("youtube", body["app"]!!.jsonPrimitive.content)
        assertEquals("A title", body["title"]!!.jsonPrimitive.content)
        assertEquals(213, body["durationSec"]!!.jsonPrimitive.int)
        assertEquals(7, body["bootCount"]!!.jsonPrimitive.int)
    }

    @Test
    fun `a report carries what was played as pairs of seconds, and none when the session gave no position`() {
        val withSpans = obj(TubeGuardWire.reportBody(report.copy(spans = listOf(Span(120, 126), Span(300, 310))), Moment(70_000, 5_060_000), currentBootCount = 7))
        assertEquals("[[120,126],[300,310]]", withSpans["spans"].toString())
        assertFalse(obj(TubeGuardWire.reportBody(report, Moment(70_000, 5_060_000), currentBootCount = 7)).containsKey("spans"))
    }

    @Test
    fun `a report and a spans update carry the current position in whole seconds, and leave it out when there is none`() {
        val body = obj(TubeGuardWire.reportBody(report.copy(spans = listOf(Span(0, 6)), position = 6), Moment(70_000, 5_060_000), currentBootCount = 7))
        assertEquals(6, body["position"]!!.jsonPrimitive.int)
        assertFalse(obj(TubeGuardWire.reportBody(report.copy(spans = listOf(Span(0, 6))), Moment(70_000, 5_060_000), currentBootCount = 7)).containsKey("position"))
        // A Short reports no spans and so no position.
        assertFalse(obj(TubeGuardWire.reportBody(report.copy(position = 6), Moment(70_000, 5_060_000), currentBootCount = 7)).containsKey("position"))
        assertEquals("""{"spans":[[0,70]],"position":70}""", TubeGuardWire.spansBody(listOf(Span(0, 70)), 70))
        assertEquals("""{"spans":[[0,70]]}""", TubeGuardWire.spansBody(listOf(Span(0, 70))))
    }

    @Test
    fun `a spans update carries every span, goes to the watch's own path, and is keyed like its report`() {
        assertEquals("""{"spans":[[0,70],[900,940]]}""", TubeGuardWire.spansBody(listOf(Span(0, 70), Span(900, 940))))
        assertEquals("/api/device/watches/abc%2F1/spans", TubeGuardWire.spansPath("abc/1"))
        assertEquals(report.key, TubeGuardWire.watchKey(7, 10_000))
    }

    @Test
    fun `a queued watch keeps its spans`() {
        val watch = Watch("A title", "A channel", 213, Moment(10_000, 5_000_000), spans = listOf(Span(5, 12)))
        assertEquals(listOf(Span(5, 12)), TubeGuardWire.queued(watch, bootCount = 7).spans)
        assertEquals(12, TubeGuardWire.queued(watch.copy(positionSec = 12), bootCount = 7).position)
    }

    @Test
    fun `a report carries the linked child's id, and none when the profile has no link`() {
        val linked = obj(TubeGuardWire.reportBody(report.copy(childId = "c1"), Moment(70_000, 5_060_000), currentBootCount = 7))
        assertEquals("c1", linked["childId"]!!.jsonPrimitive.content)
        val unlinked = obj(TubeGuardWire.reportBody(report, Moment(70_000, 5_060_000), currentBootCount = 7))
        assertFalse(unlinked.containsKey("childId"))
    }

    @Test
    fun `a queued watch keeps the child it was linked to`() {
        val watch = Watch("A title", "A channel", 60, Moment(1, 2), profileId = "p1")
        assertEquals("c9", TubeGuardWire.queued(watch, 3, "c9").childId)
        assertEquals(null, TubeGuardWire.queued(watch, 3).childId)
    }

    @Test
    fun `a check-in reply lists the children, and one that doesn't leaves them alone`() {
        assertEquals(
            listOf(TubeGuardChild("c1", "Ana"), TubeGuardChild("c2", "Ben")),
            TubeGuardWire.children("""{"serverTime":1,"children":[{"id":"c1","name":"Ana"},{"id":"c2","name":"Ben"}]}"""),
        )
        assertEquals(null, TubeGuardWire.children("""{"serverTime":1}"""))
        assertEquals(null, TubeGuardWire.children("not json"))
    }

    @Test
    fun `within one boot the age comes from the elapsed clock and ignores the wall clock`() {
        // The wall clock was set back a year; the elapsed clock still says one minute.
        val body = obj(TubeGuardWire.reportBody(report, Moment(70_000, 5_000_000 - 31_536_000_000), currentBootCount = 7))
        assertEquals(60_000, body["ageMs"]!!.jsonPrimitive.content.toLong())
    }

    @Test
    fun `after a reboot the report keeps its old boot count and a wall clock age`() {
        // Elapsed time started over at the reboot, so its reading is meaningless for this report.
        val body = obj(TubeGuardWire.reportBody(report, Moment(3_000, 5_000_000 + 3_600_000), currentBootCount = 8))
        assertEquals(3_600_000, body["ageMs"]!!.jsonPrimitive.content.toLong())
        assertEquals(7, body["bootCount"]!!.jsonPrimitive.int)
        assertEquals(8, body["currentBootCount"]!!.jsonPrimitive.int)
    }

    @Test
    fun `an age is never negative`() {
        val body = obj(TubeGuardWire.reportBody(report, Moment(1_000, 1_000), currentBootCount = 8))
        assertEquals(0, body["ageMs"]!!.jsonPrimitive.int)
    }

    @Test
    fun `a report with no length leaves the length out`() {
        val body = obj(TubeGuardWire.reportBody(report.copy(durationSec = null), Moment(70_000, 0), 7))
        assertFalse("durationSec" in body)
    }

    @Test
    fun `a report has no profile, video id or device clock`() {
        val body = TubeGuardWire.reportBody(report, Moment(70_000, 0), 7)
        listOf("profile", "videoId", "deviceClock", "child").forEach { assertFalse(it, body.contains(it)) }
    }

    @Test
    fun `a long title and channel are cut to the backend's limits`() {
        val body = obj(TubeGuardWire.reportBody(report.copy(title = "t".repeat(900), channel = "c".repeat(400)), Moment(1, 1), 7))
        assertEquals(TubeGuardWire.MAX_TITLE, body["title"]!!.jsonPrimitive.content.length)
        assertEquals(TubeGuardWire.MAX_CHANNEL, body["channel"]!!.jsonPrimitive.content.length)
    }

    @Test
    fun `a watch without a channel is sent with a placeholder, since the backend needs one`() {
        val queued = TubeGuardWire.queued(Watch("T", "", null, Moment(1, 2)), bootCount = 3)
        assertEquals(TubeGuardWire.UNKNOWN_CHANNEL, queued.channel)
        assertEquals(3, queued.bootCount)
    }

    @Test
    fun `a correction body names the watch it replaces, and a plain one does not`() {
        val body = obj(TubeGuardWire.reportBody(report, Moment(70_000, 5_060_000), 7, replaces = "w1"))
        assertEquals("w1", body["replaces"]!!.jsonPrimitive.content)
        assertFalse(obj(TubeGuardWire.reportBody(report, Moment(70_000, 5_060_000), 7)).containsKey("replaces"))
    }

    @Test
    fun `a corrected watch is queued as a correction with the same key`() {
        val watch = Watch("T", "C", 900, Moment(10_000, 2), correction = true)
        val queued = TubeGuardWire.queued(watch, bootCount = 3)
        assertTrue(queued.correction)
        assertEquals(TubeGuardWire.queued(watch.copy(correction = false), 3).key, queued.key)
    }

    @Test
    fun `the watch id is read from the reply, and a reply without one gives none`() {
        assertEquals("w1", TubeGuardWire.watchEventId("""{"watchEventId":"w1","watchTime":5}"""))
        assertEquals(null, TubeGuardWire.watchEventId("{}"))
        assertEquals(null, TubeGuardWire.watchEventId("not json"))
    }

    @Test
    fun `the check in body carries only what the contract needs`() {
        val beat = obj(TubeGuardWire.heartbeatBody(listenerEnabled = false, appVersion = "1.2.0"))
        assertEquals(setOf("listenerEnabled", "appVersion"), beat.keys)
        assertEquals("false", beat["listenerEnabled"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a pairing success names the children and keeps the token`() {
        val result = TubeGuardWire.tokenResult(
            200,
            """{"deviceId":"d1","deviceToken":"secret","children":[{"id":"c1","name":"Ana"},{"id":"c2","name":"Ben"}]}""",
        )
        assertEquals(TokenResult.Paired(PairResult.Paired("d1", "secret", listOf(TubeGuardChild("c1", "Ana"), TubeGuardChild("c2", "Ben")))), result)
        assertFalse("the token must not show in logs", result.toString().contains("secret"))
    }

    @Test
    fun `status codes map to what happens to a report`() {
        assertEquals(UploadOutcome.Sent, UploadOutcome.of(201))
        assertEquals(UploadOutcome.Disconnected, UploadOutcome.of(401))
        assertEquals(UploadOutcome.Retry, UploadOutcome.of(429))
        assertEquals(UploadOutcome.Retry, UploadOutcome.of(500))
        assertEquals(UploadOutcome.Retry, UploadOutcome.of(503))
        assertEquals(UploadOutcome.Rejected, UploadOutcome.of(400))
        assertEquals(UploadOutcome.Rejected, UploadOutcome.of(422))
    }

    @Test
    fun `only YouTube apps are followed`() {
        assertTrue(YouTubePackages.isYouTube("com.google.android.youtube.tv"))
        assertTrue(YouTubePackages.isYouTube("com.google.android.youtube"))
        assertTrue(YouTubePackages.isYouTube("com.amazon.firetv.youtube"))
        assertFalse(YouTubePackages.isYouTube("com.netflix.ninja"))
        assertFalse(YouTubePackages.isYouTube("com.android.chrome"))
    }

    @Test
    fun `a link prints without its token`() {
        val link = TubeGuardLink(LinkStatus.CONNECTED, "d1", "secret", listOf("Ana"))
        assertFalse(link.toString().contains("secret"))
    }

    private val shortReport = QueuedReport("", "", 37, startElapsedMs = 10_000, startWallMs = 5_000_000, bootCount = 7, short = true, image = "QUJD", shortKey = "k1")

    @Test
    fun `a Short's report has its length and picture and no title or channel`() {
        val body = obj(TubeGuardWire.reportBody(shortReport, Moment(70_000, 5_060_000), currentBootCount = 7))
        assertEquals(setOf("kind", "image", "app", "ageMs", "bootCount", "currentBootCount", "durationSec"), body.keys)
        assertEquals("short", body["kind"]!!.jsonPrimitive.content)
        assertEquals("QUJD", body["image"]!!.jsonPrimitive.content)
        assertEquals(37, body["durationSec"]!!.jsonPrimitive.int)
    }

    @Test
    fun `a queued Short keeps its picture, and the hash that tells it from the next one is never sent`() {
        val watch = Watch("", "", 37, Moment(1, 2), short = ShortArt("k1", "QUJD"))
        val queued = TubeGuardWire.queued(watch, 3, "c9")
        assertTrue(queued.short)
        assertEquals("", queued.channel)
        assertEquals("QUJD", queued.image)
        assertEquals("k1", queued.shortKey)
        assertFalse(TubeGuardWire.reportBody(queued, Moment(5, 6), 3).contains("k1"))
        assertEquals(VideoKey.ofShort(37, "k1"), VideoKey.of(queued))
    }

    @Test
    fun `the Shorts setting is read per child and for the whole TV from pair and check-in replies`() {
        val reply = """{"serverTime":1,"shorts":"block","children":[{"id":"c1","name":"Ana","shorts":"block"},{"id":"c2","name":"Ben","shorts":"allow"}]}"""
        assertEquals(listOf(TubeGuardChild("c1", "Ana", true), TubeGuardChild("c2", "Ben", false)), TubeGuardWire.children(reply))
        assertEquals(true, TubeGuardWire.shortsBlocked(reply))
        assertEquals(false, TubeGuardWire.shortsBlocked("""{"shorts":"allow"}"""))
        assertEquals(null, TubeGuardWire.shortsBlocked("""{"serverTime":1}"""))
        val paired = (TubeGuardWire.tokenResult(200, """{"deviceId":"d","deviceToken":"t","shorts":"block","children":[{"id":"c1","name":"Ana","shorts":"block"}]}""") as TokenResult.Paired).paired
        assertEquals(true, paired.shortsBlocked)
        assertTrue(paired.children.single().shortsBlocked)
    }

    @Test
    fun `a usage body carries the date and, per profile, its child or none, YouTube seconds and ad seconds`() {
        val linked = DayUsage(
            date = "2026-11-28",
            secondsByPackage = mapOf("com.google.android.youtube.tv" to 600, "com.netflix.ninja" to 900),
            tvSeconds = 1500,
            adSeconds = 45,
        )
        val shared = DayUsage(date = "2026-11-28", secondsByPackage = mapOf("com.amazon.firetv.youtube" to 120), tvSeconds = 120)
        val body = obj(TubeGuardWire.usageBody("2026-11-28", listOf(TubeGuardWire.usageRow(linked, "c1"), TubeGuardWire.usageRow(shared, null))))
        assertEquals(setOf("date", "profiles"), body.keys)
        assertEquals("2026-11-28", body["date"]!!.jsonPrimitive.content)
        assertEquals(
            """[{"childId":"c1","youtubeSec":600,"adSec":45},{"childId":null,"youtubeSec":120,"adSec":0}]""",
            body["profiles"].toString(),
        )
        assertEquals("/api/device/usage", TubeGuardWire.USAGE)
    }

    @Test
    fun `the finish the show request has the fields the backend reads and cuts long text`() {
        val body = obj(TubeGuardWire.finishShowBody(25, "  Episode 4  ", "YouTube", "c1"))
        assertEquals(setOf("minutes", "title", "appName", "childId"), body.keys)
        assertEquals(25, body["minutes"]!!.jsonPrimitive.int)
        assertEquals("Episode 4", body["title"]!!.jsonPrimitive.content)
        assertEquals("YouTube", body["appName"]!!.jsonPrimitive.content)
        assertEquals("c1", body["childId"]!!.jsonPrimitive.content)

        val bare = obj(TubeGuardWire.finishShowBody(1, "", "YouTube", null))
        assertEquals(setOf("minutes", "title", "appName"), bare.keys)
        val long = obj(TubeGuardWire.finishShowBody(1, "t".repeat(500), "a".repeat(500), null))
        assertEquals(200, long["title"]!!.jsonPrimitive.content.length)
        assertEquals(80, long["appName"]!!.jsonPrimitive.content.length)
    }

    @Test
    fun `the finish the show paths are the ones the backend serves`() {
        assertEquals("/api/device/finish-show-requests", TubeGuardWire.FINISH_SHOW_REQUESTS)
        assertEquals("/api/device/finish-show-requests/abc", TubeGuardWire.finishShowPath("abc"))
        assertEquals("/api/device/finish-show-requests/a%2Fb", TubeGuardWire.finishShowPath("a/b"))
    }

    @Test
    fun `the reply to a new request gives its id`() {
        assertEquals("r-1", TubeGuardWire.finishShowRequestId("""{"requestId":"r-1","status":"pending","minutes":25,"expiresAt":123}"""))
        assertNull(TubeGuardWire.finishShowRequestId("""{"status":"pending"}"""))
        assertNull(TubeGuardWire.finishShowRequestId("""{"requestId":""}"""))
        assertNull(TubeGuardWire.finishShowRequestId("not json"))
    }

    @Test
    fun `a status reply is read for every status, and unknown ones are not guessed`() {
        fun reply(status: String) = TubeGuardWire.finishShowReply("""{"requestId":"r","status":"$status","minutes":25}""")
        assertEquals(FinishShowFetch.Got(FinishShowStatus.PENDING, 25), reply("pending"))
        assertEquals(FinishShowFetch.Got(FinishShowStatus.APPROVED, 25), reply("approved"))
        assertEquals(FinishShowFetch.Got(FinishShowStatus.DENIED, 25), reply("denied"))
        assertEquals(FinishShowFetch.Got(FinishShowStatus.EXPIRED, 25), reply("expired"))
        assertNull(reply("maybe"))
        assertNull(TubeGuardWire.finishShowReply("""{"requestId":"r"}"""))
        assertNull(TubeGuardWire.finishShowReply("oops"))
        assertEquals(FinishShowFetch.Got(FinishShowStatus.APPROVED, null), TubeGuardWire.finishShowReply("""{"status":"approved"}"""))
    }
}
