package dev.tvlimiter.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSignInWireTest {
    // The body POST /api/device-auth returns, as backend/src/api/deviceAuth.ts builds it.
    private val startBody = """
        {"deviceCode":"secret-device-code","userCode":"BCDFGHJK",
         "verificationUri":"https://app.example/tv","verificationUriComplete":"https://app.example/tv?code=BCDFGHJK",
         "expiresIn":900,"interval":5}
    """.trimIndent()

    private fun error(code: String) = """{"error":"$code"}"""

    @Test
    fun `a start answer gives the code, both addresses, and an expiry on the screen's clock`() {
        val started = TubeGuardWire.startResult(200, startBody, nowMs = 1_000) as Started
        assertEquals("secret-device-code", started.deviceCode)
        assertEquals("BCDFGHJK", started.userCode)
        assertEquals("https://app.example/tv", started.uri)
        assertEquals("https://app.example/tv?code=BCDFGHJK", started.uriComplete)
        assertEquals(1_000 + 900_000L, started.expiresAtMs)
        assertEquals(5_000L, started.intervalMs)
    }

    @Test
    fun `a start answer never writes the device code into a log line`() {
        val started = TubeGuardWire.startResult(200, startBody, nowMs = 0)
        assertFalse(started.toString().contains("secret-device-code"))
    }

    @Test
    fun `a start answer with no interval waits 5 seconds, and a huge one is capped`() {
        val noInterval = startBody.replace(",\"interval\":5", "")
        assertEquals(5_000L, (TubeGuardWire.startResult(200, noInterval, 0) as Started).intervalMs)
        val huge = startBody.replace("\"interval\":5", "\"interval\":100000")
        assertEquals(60_000L, (TubeGuardWire.startResult(200, huge, 0) as Started).intervalMs)
    }

    @Test
    fun `a start answer the TV can't show safely counts as no answer`() {
        val bad = listOf(
            "not json",
            "{}",
            startBody.replace("\"userCode\":\"BCDFGHJK\"", "\"userCode\":\"ABCDEFGH\""),
            startBody.replace("\"userCode\":\"BCDFGHJK\"", "\"userCode\":\"BCDF\""),
            startBody.replace("https://app.example/tv?code=BCDFGHJK", "javascript:alert(1)"),
            startBody.replace("\"verificationUri\":\"https://app.example/tv\"", "\"verificationUri\":\"intent://x\""),
            startBody.replace("\"expiresIn\":900", "\"expiresIn\":0"),
            startBody.replace("\"deviceCode\":\"secret-device-code\"", "\"deviceCode\":\"\""),
            startBody.replace("\"interval\":5", "\"interval\":0"),
        )
        bad.forEach { assertEquals(it, StartResult.Unreachable, TubeGuardWire.startResult(200, it, 0)) }
    }

    @Test
    fun `a refused start says why`() {
        assertEquals(StartResult.RateLimited, TubeGuardWire.startResult(429, error("rate_limited"), 0))
        assertEquals(StartResult.Unreachable, TubeGuardWire.startResult(503, error("try_again"), 0))
        assertEquals(StartResult.Unreachable, TubeGuardWire.startResult(400, error("invalid_name"), 0))
    }

    @Test
    fun `each poll answer maps to what the TV does next`() {
        assertEquals(TokenResult.Pending, TubeGuardWire.tokenResult(400, error("authorization_pending")))
        assertEquals(TokenResult.SlowDown, TubeGuardWire.tokenResult(400, error("slow_down")))
        assertEquals(TokenResult.Expired, TubeGuardWire.tokenResult(400, error("expired_token")))
        assertEquals(TokenResult.Denied, TubeGuardWire.tokenResult(400, error("access_denied")))
        assertEquals(TokenResult.RateLimited, TubeGuardWire.tokenResult(429, error("rate_limited")))
        assertEquals(TokenResult.Unreachable, TubeGuardWire.tokenResult(400, error("invalid_deviceCode")))
        assertEquals(TokenResult.Unreachable, TubeGuardWire.tokenResult(400, "garbage"))
        assertEquals(TokenResult.Unreachable, TubeGuardWire.tokenResult(500, ""))
    }

    @Test
    fun `an approval carries the pairing, with children and Shorts`() {
        val body = """{"deviceId":"d1","deviceToken":"t1","children":[{"id":"c1","name":"Ana","shorts":"block"},{"id":"c2","name":"Ben"}],"shorts":"block"}"""
        val paired = (TubeGuardWire.tokenResult(200, body) as TokenResult.Paired).paired
        assertEquals("d1", paired.deviceId)
        assertEquals("t1", paired.deviceToken)
        assertEquals(listOf("Ana", "Ben"), paired.children.map { it.name })
        assertTrue(paired.children[0].shortsBlocked)
        assertTrue(paired.shortsBlocked)
    }

    @Test
    fun `an approval without a token counts as no answer, so the TV polls again`() {
        assertEquals(TokenResult.Unreachable, TubeGuardWire.tokenResult(200, """{"deviceId":"d1","children":[]}"""))
    }

    @Test
    fun `the start body has exactly what the backend reads, and the poll body only the device code`() {
        val start = Json.parseToJsonElement(TubeGuardWire.deviceAuthBody("  Living Room TV ", "Europe/Oslo", "1.4")).jsonObject
        assertEquals(setOf("name", "platform", "timeZone", "appVersion", "match"), start.keys)
        assertEquals("true", start["match"]!!.jsonPrimitive.content)
        assertEquals("Living Room TV", start["name"]!!.jsonPrimitive.content)
        assertEquals("tv", start["platform"]!!.jsonPrimitive.content)
        assertEquals("TV", Json.parseToJsonElement(TubeGuardWire.deviceAuthBody(" ", "UTC", "1")).jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(TubeGuardWire.MAX_NAME, Json.parseToJsonElement(TubeGuardWire.deviceAuthBody("x".repeat(300), "UTC", "1")).jsonObject["name"]!!.jsonPrimitive.content.length)
        assertEquals("""{"deviceCode":"abc"}""", TubeGuardWire.deviceAuthTokenBody("abc"))
    }

    @Test
    fun `a start answer brings the picture to match, and an older backend's answer works without one`() {
        val withMatch = startBody.replace("\"interval\":5", "\"interval\":5,\"matchEmoji\":\"\uD83D\uDC36\",\"matchName\":\"Dog\"")
        val started = TubeGuardWire.startResult(200, withMatch, 0) as Started
        assertEquals("\uD83D\uDC36", started.matchEmoji)
        assertEquals("Dog", started.matchName)
        val old = TubeGuardWire.startResult(200, startBody, 0) as Started
        assertEquals(null, old.matchEmoji)
        assertEquals(null, old.matchName)
    }

    @Test
    fun `an odd picture is left out but the code is still shown`() {
        val odd = listOf(
            "\"matchEmoji\":\"${"x".repeat(50)}\",\"matchName\":\"Dog\"",
            "\"matchEmoji\":\"\uD83D\uDC36\",\"matchName\":\"Tap here: https://x\"",
            "\"matchEmoji\":\"\uD83D\uDC36\"",
            "\"matchName\":\"Dog\"",
        )
        odd.forEach {
            val started = TubeGuardWire.startResult(200, startBody.replace("\"interval\":5", "\"interval\":5,$it"), 0) as Started
            assertEquals(it, null, started.matchEmoji)
            assertEquals(it, null, started.matchName)
        }
    }

    @Test
    fun `a wrong picture on the phone is told apart from a parent saying no`() {
        assertEquals(TokenResult.NoMatch, TubeGuardWire.tokenResult(400, """{"error":"access_denied","reason":"no_match"}"""))
        assertEquals(TokenResult.Denied, TubeGuardWire.tokenResult(400, """{"error":"access_denied","reason":"other"}"""))
        assertEquals(TokenResult.Unreachable, TubeGuardWire.tokenResult(400, """{"reason":"no_match"}"""))
    }

    @Test
    fun `codes are shown in two halves and use only the backend's letters`() {
        assertEquals("BCDF-GHJK", DeviceSignIn.formatCode("BCDFGHJK"))
        assertTrue(DeviceSignIn.isCode("ZXWVTSRQ"))
        assertFalse(DeviceSignIn.isCode("BCDFGHJA"))
        assertFalse(DeviceSignIn.isCode("bcdfghjk"))
    }
}
