package dev.tvlimiter.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** A watch waiting for upload. It keeps both clocks so its age can be worked out after a reboot. */
@Serializable
data class QueuedReport(
    val title: String,
    val channel: String,
    val durationSec: Int?,
    val startElapsedMs: Long,
    val startWallMs: Long,
    /** Settings.Global.BOOT_COUNT when the video was watched. Elapsed time starts again at every boot. */
    val bootCount: Int,
    /** The TubeGuard child linked to the profile that was active when the watch started, or null. */
    val childId: String? = null,
    /** True when this changes the length of a watch already reported, so the backend corrects it instead of adding one. */
    val correction: Boolean = false,
    /** True for a YouTube Short, which has no title or channel: it carries [image], its still picture in base64, instead. */
    val short: Boolean = false,
    val image: String? = null,
    /** The hash of the Short's picture, to tell it from the next one. Never sent. */
    val shortKey: String? = null,
    /** What was played of the video when it was reported, or null when the session gave no position. */
    val spans: List<Span>? = null,
    /** Where the player was, in whole seconds, when the spans were taken. Null when the session gave no position. */
    val position: Int? = null,
) {
    /** Which watch this is, among the ones from this boot. A correction and the report it corrects share it. */
    val key: String get() = "$bootCount:$startElapsedMs"
}

/** A report the backend has taken, remembered for a while so a correction can name it. */
@Serializable
data class SentReport(val key: String, val watchEventId: String)

/** One profile's YouTube time for a day, as the usage message carries it. [childId] is null when the profile has no linked child. */
data class UsageRow(val childId: String?, val youtubeSec: Long, val adSec: Long)

/** A TV TubeGuard has paired: what a parent's approval of a sign-in gives the TV. */
sealed interface PairResult {
    data class Paired(
        val deviceId: String,
        val deviceToken: String,
        val children: List<TubeGuardChild>,
        val shortsBlocked: Boolean = false,
    ) : PairResult {
        override fun toString() = "Paired(children=${children.size})"
    }
}

/** What to do with a report, or a check-in, once the backend has answered. */
enum class UploadOutcome {
    Sent,

    /** The backend will never take this one, so it is dropped rather than blocking the ones behind it. */
    Rejected,

    /** Keep it and try again later. */
    Retry,

    /** The token no longer works: a parent removed this TV. */
    Disconnected,
    ;

    companion object {
        fun of(status: Int): UploadOutcome = when {
            status in 200..299 -> Sent
            status == 401 -> Disconnected
            status == 408 || status == 429 || status >= 500 -> Retry
            status in 400..499 -> Rejected
            else -> Retry
        }
    }
}

/** The requests TV Limiter sends to TubeGuard. They carry what the contract needs and nothing else. */
object TubeGuardWire {
    const val HEARTBEAT = "/api/heartbeat"
    const val REPORTS = "/api/reports"
    const val DISCONNECT = "/api/device/disconnect"

    /** A day's YouTube and ad time per profile (POST). It replaces what the backend had for this TV and date. */
    const val USAGE = "/api/device/usage"
    const val DEVICE_AUTH = "/api/device-auth"
    const val DEVICE_AUTH_TOKEN = "/api/device-auth/token"
    const val SETTINGS_SYNC = "/api/device/settings/sync"

    /** The settings sync body's version. The backend refuses any other. */
    const val SETTINGS_SCHEMA_VERSION = 1
    private const val WATCHES = "/api/device/watches"

    /** A watch's outcome (GET), its approval request (POST) and the passkey's approval (POST). */
    fun watchPath(watchEventId: String) = "$WATCHES/${java.net.URLEncoder.encode(watchEventId, "UTF-8")}"

    /** What was played of a watch so far (POST). */
    fun spansPath(watchEventId: String) = "${watchPath(watchEventId)}/spans"

    /** Names a watch the way [QueuedReport.key] does, so its spans find the id the backend gave its report. */
    fun watchKey(bootCount: Int, startElapsedMs: Long) = "$bootCount:$startElapsedMs"

    /** The played spans as the backend reads them: pairs of seconds from the start of the video. */
    fun spansBody(spans: List<Span>, position: Int? = null): String = buildJsonObject {
        put("spans", spansJson(spans))
        position?.let { put("position", it) }
    }.toString()

    private fun spansJson(spans: List<Span>) = JsonArray(spans.map { JsonArray(listOf(JsonPrimitive(it.startSec), JsonPrimitive(it.endSec))) })

    fun requestApprovalPath(watchEventId: String) = "${watchPath(watchEventId)}/request-approval"

    fun approvePath(watchEventId: String) = "${watchPath(watchEventId)}/approve"

    /** A request to finish a show (POST), and one request's answer (GET). */
    const val FINISH_SHOW_REQUESTS = "/api/device/finish-show-requests"

    fun finishShowPath(requestId: String) = "$FINISH_SHOW_REQUESTS/${java.net.URLEncoder.encode(requestId, "UTF-8")}"

    /** The ask to finish a show. [childId] is the linked TubeGuard child, or null. TubeGuard cuts the text to length. */
    fun finishShowBody(minutes: Int, title: String, appName: String, childId: String?): String = buildJsonObject {
        put("minutes", minutes)
        put("title", title.trim().take(MAX_FINISH_TITLE))
        put("appName", appName.trim().take(MAX_FINISH_APP))
        childId?.let { put("childId", it) }
    }.toString()

    /** The id TubeGuard gave a new request to finish a show, or null when the reply doesn't carry one. */
    fun finishShowRequestId(body: String): String? = errorField(body, "requestId")?.takeIf { it.isNotEmpty() }

    /** A request's status and minutes, or null when the reply isn't one this TV understands. */
    fun finishShowReply(body: String): FinishShowFetch.Got? = try {
        val root = Json.parseToJsonElement(body).jsonObject
        val status = when (root["status"]?.jsonPrimitive?.contentOrNull) {
            "pending" -> FinishShowStatus.PENDING
            "approved" -> FinishShowStatus.APPROVED
            "denied" -> FinishShowStatus.DENIED
            "expired" -> FinishShowStatus.EXPIRED
            else -> null
        }
        status?.let { FinishShowFetch.Got(it, root["minutes"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()) }
    } catch (e: Exception) {
        null
    }

    private const val MAX_FINISH_TITLE = 200
    private const val MAX_FINISH_APP = 80

    const val MAX_TITLE = 500
    const val MAX_CHANNEL = 200
    const val MAX_NAME = 100

    /** Shown to the parent when YouTube gave a title but no channel, which the backend requires. */
    const val UNKNOWN_CHANNEL = "Unknown channel"

    /** Asks TubeGuard to start signing this TV in: the TV's name and what kind of device it is. */
    fun deviceAuthBody(deviceName: String, timeZone: String, appVersion: String): String = buildJsonObject {
        put("name", deviceName.trim().ifEmpty { "TV" }.take(MAX_NAME))
        put("platform", "tv")
        put("timeZone", timeZone)
        put("appVersion", appVersion)
        // This build shows a picture the parent matches on their phone.
        put("match", true)
    }.toString()

    /** Asks whether a parent approved the sign-in request [deviceCode] belongs to. */
    fun deviceAuthTokenBody(deviceCode: String): String = buildJsonObject {
        put("deviceCode", deviceCode)
    }.toString()

    fun heartbeatBody(listenerEnabled: Boolean, appVersion: String): String = buildJsonObject {
        put("listenerEnabled", listenerEnabled)
        put("appVersion", appVersion)
    }.toString()

    /** One profile's row for [usage]'s day: its time in the YouTube apps and the part of that which played ads. */
    fun usageRow(usage: DayUsage, childId: String?) = UsageRow(
        childId = childId,
        youtubeSec = usage.secondsByPackage.filterKeys { YouTubePackages.isYouTube(it) }.values.sum(),
        adSec = usage.adSeconds,
    )

    /** The day's usage for every profile on the TV, on the TV's own local [date] (YYYY-MM-DD). */
    fun usageBody(date: String, rows: List<UsageRow>): String = buildJsonObject {
        put("date", date)
        put(
            "profiles",
            JsonArray(
                rows.map {
                    buildJsonObject {
                        put("childId", it.childId)
                        put("youtubeSec", it.youtubeSec)
                        put("adSec", it.adSec)
                    }
                },
            ),
        )
    }.toString()

    /**
     * A report's age is how long ago the video started. Within the boot it was watched in, that is
     * measured on the elapsed clock, which a child can't change. After a reboot the elapsed clock has
     * started over, so the age is the wall clock's guess and the backend marks it approximate.
     */
    fun reportBody(report: QueuedReport, now: Moment, currentBootCount: Int, replaces: String? = null): String {
        val sameBoot = report.bootCount == currentBootCount
        val age = if (sameBoot) now.elapsedMs - report.startElapsedMs else now.wallMs - report.startWallMs
        return buildJsonObject {
            if (report.short) {
                // A Short has no title or channel; its length and a small still picture are all that is known of it.
                put("kind", "short")
                report.image?.let { put("image", it) }
            } else {
                put("title", report.title.take(MAX_TITLE))
                put("channel", report.channel.ifBlank { UNKNOWN_CHANNEL }.take(MAX_CHANNEL))
            }
            put("app", "youtube")
            put("ageMs", age.coerceAtLeast(0))
            put("bootCount", report.bootCount)
            put("currentBootCount", currentBootCount)
            report.durationSec?.let { put("durationSec", it) }
            replaces?.let { put("replaces", it) }
            report.childId?.let { put("childId", it) }
            report.spans?.let { put("spans", spansJson(it)) }
            if (report.spans != null) report.position?.let { put("position", it) }
        }.toString()
    }

    /** The id the backend gave a stored watch, or null when the reply doesn't carry one. */
    fun watchEventId(body: String): String? = try {
        Json.parseToJsonElement(body).jsonObject["watchEventId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        null
    }

    fun queued(watch: Watch, bootCount: Int, childId: String? = null) = QueuedReport(
        title = watch.title,
        channel = if (watch.isShort) "" else watch.channel.ifBlank { UNKNOWN_CHANNEL },
        durationSec = watch.durationSec,
        startElapsedMs = watch.start.elapsedMs,
        startWallMs = watch.start.wallMs,
        bootCount = bootCount,
        childId = childId,
        correction = watch.correction,
        short = watch.isShort,
        image = watch.short?.jpegBase64,
        shortKey = watch.short?.key,
        spans = watch.spans,
        position = watch.positionSec,
    )

    /**
     * The answer to [deviceAuthBody]. [nowMs] is the screen's clock when the answer came, so the code's expiry is
     * on that clock. An answer with a code the TV can't show, or an address that isn't a web page, is treated as
     * no answer, so the TV never puts something odd in its QR code.
     */
    fun startResult(status: Int, body: String, nowMs: Long): StartResult = when {
        status == 200 || status == 201 -> parseStarted(body, nowMs) ?: StartResult.Unreachable
        status == 429 -> StartResult.RateLimited
        else -> StartResult.Unreachable
    }

    /** The answer to [deviceAuthTokenBody]. The error names are RFC 8628's, which the backend uses. */
    fun tokenResult(status: Int, body: String): TokenResult = when {
        status == 200 || status == 201 -> parsePaired(body)?.let { TokenResult.Paired(it) } ?: TokenResult.Unreachable
        status == 400 -> when (errorCode(body)) {
            "authorization_pending" -> TokenResult.Pending
            "slow_down" -> TokenResult.SlowDown
            "expired_token" -> TokenResult.Expired
            "access_denied" -> if (errorField(body, "reason") == "no_match") TokenResult.NoMatch else TokenResult.Denied
            else -> TokenResult.Unreachable
        }
        status == 429 -> TokenResult.RateLimited
        else -> TokenResult.Unreachable
    }

    /**
     * One settings sync: what changed on the TV since [sinceRev], whether a parent passkey is set (never the passkey
     * or its hash), the TV's apps when they changed since the last sync ([apps] null leaves them out), and the id of
     * a web passkey change the TV saved ([passkeyApplied]), so the account can drop it.
     */
    fun syncBody(
        sinceRev: Long,
        passkeySet: Boolean,
        changes: List<SettingsChange>,
        apps: List<InstalledApp>? = null,
        passkeyApplied: String? = null,
    ): String =
        buildJsonObject {
            put("schemaVersion", SETTINGS_SCHEMA_VERSION)
            put("sinceRev", sinceRev)
            put("passkeySet", passkeySet)
            passkeyApplied?.let { put("passkeyApplied", it) }
            put("changes", JsonArray(changes.map(::changeJson)))
            apps?.let { list ->
                put("apps", JsonArray(list.filter { SettingsRules.isPackageName(it.packageName) }.map { buildJsonObject { put("packageName", it.packageName); put("label", it.label.take(MAX_APP_LABEL)) } }))
            }
        }.toString()

    private fun changeJson(change: SettingsChange): JsonObject = buildJsonObject {
        put("kind", change.kind.wire)
        put("id", change.id)
        when (change) {
            is SettingsChange.ProfileSet -> put("body", syncJson.encodeToJsonElement(ProfileRecord.serializer(), change.record))
            is SettingsChange.LimitSet -> put("body", syncJson.encodeToJsonElement(LimitRecord.serializer(), change.record))
            is SettingsChange.ProfileRemoved, is SettingsChange.LimitRemoved -> put("body", JsonNull)
        }
    }

    /**
     * The backend's answer to a sync: its revision now and what changed there. Null when the answer can't be read,
     * so the TV keeps its base and sends the same changes next time. A change the TV doesn't understand is left out.
     */
    fun syncReply(body: String): SyncReply? = try {
        val root = Json.parseToJsonElement(body).jsonObject
        val rev = root["rev"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
        val changes = root["changes"] as? JsonArray
        if (rev == null || rev < 0 || changes == null) null else SyncReply(rev, changes.mapNotNull(::parseChange), parsePasskey(root["passkey"]))
    } catch (e: Exception) {
        null
    }

    /** A web passkey change, or null when there is none or it has the wrong shape (then the TV keeps its passkey). */
    private fun parsePasskey(element: JsonElement?): WebPasskey? = try {
        val obj = element as? JsonObject
        if (obj == null) {
            null
        } else {
            fun text(key: String) = (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            PasskeyChange.validate(text("id"), text("salt"), text("hash"), (obj["iterations"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull())
        }
    } catch (e: Exception) {
        null
    }

    private fun parseChange(element: JsonElement): SettingsChange? = try {
        val obj = element.jsonObject
        val id = obj["id"]?.jsonPrimitive?.contentOrNull
        val body = obj["body"]
        val removed = body == null || body is JsonNull
        when {
            id == null -> null
            obj["kind"]?.jsonPrimitive?.contentOrNull == "profile" ->
                if (removed) {
                    SettingsChange.ProfileRemoved(id)
                } else {
                    syncJson.decodeFromJsonElement(ProfileRecord.serializer(), body!!).takeIf { it.id == id }?.let { SettingsChange.ProfileSet(it) }
                }
            obj["kind"]?.jsonPrimitive?.contentOrNull == "limit" ->
                if (removed) {
                    SettingsChange.LimitRemoved(id)
                } else {
                    syncJson.decodeFromJsonElement(LimitRecord.serializer(), body!!).takeIf { it.recordId == id }?.let { SettingsChange.LimitSet(it) }
                }
            else -> null
        }
    } catch (e: Exception) {
        null
    }

    /** Leaves out fields a newer backend adds, and writes nulls, which the backend's shapes carry. */
    private val syncJson = Json {
        ignoreUnknownKeys = true
        explicitNulls = true
        encodeDefaults = true
    }

    private const val MAX_APP_LABEL = 100

    private fun parseStarted(body: String, nowMs: Long): Started? = try {
        val root = Json.parseToJsonElement(body).jsonObject
        fun text(key: String) = root[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }
        fun seconds(key: String) = root[key]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
        val deviceCode = text("deviceCode")
        val userCode = text("userCode")
        val uri = text("verificationUri")
        val uriComplete = text("verificationUriComplete")
        val expiresIn = seconds("expiresIn")
        // RFC 8628 says to wait 5 seconds when the answer gives no interval.
        val interval = seconds("interval") ?: DEFAULT_INTERVAL_S
        // The picture is short text; anything long or without its name is left out, and the parent still
        // gets the code (the web page then shows the pictures, and the parent can't match one).
        val matchEmoji = text("matchEmoji")?.takeIf { it.length <= MAX_MATCH_EMOJI }
        val matchName = text("matchName")?.takeIf { it.length <= MAX_MATCH_NAME && it.all(Char::isLetter) }
        val hasMatch = matchEmoji != null && matchName != null
        if (deviceCode == null || userCode == null || !DeviceSignIn.isCode(userCode) ||
            uri == null || !isWebAddress(uri) || uriComplete == null || !isWebAddress(uriComplete) ||
            expiresIn == null || expiresIn <= 0 || interval <= 0
        ) {
            null
        } else {
            Started(
                deviceCode = deviceCode,
                userCode = userCode,
                uri = uri,
                uriComplete = uriComplete,
                expiresAtMs = nowMs + expiresIn * 1000,
                intervalMs = interval.coerceAtMost(MAX_INTERVAL_S) * 1000,
                matchEmoji = if (hasMatch) matchEmoji else null,
                matchName = if (hasMatch) matchName else null,
            )
        }
    } catch (e: Exception) {
        null
    }

    private fun isWebAddress(uri: String) = uri.startsWith("https://") || uri.startsWith("http://")

    private const val DEFAULT_INTERVAL_S = 5L
    private const val MAX_MATCH_EMOJI = 8
    private const val MAX_MATCH_NAME = 20

    /** A bad answer can't leave the screen waiting forever between polls. */
    private const val MAX_INTERVAL_S = 60L

    private fun errorCode(body: String): String? = errorField(body, "error")

    private fun errorField(body: String, key: String): String? = try {
        Json.parseToJsonElement(body).jsonObject[key]?.jsonPrimitive?.contentOrNull
    } catch (e: Exception) {
        null
    }

    /** The children a check-in reply lists, or null when the reply doesn't list any (an older backend), so the TV keeps what it has. */
    fun children(body: String): List<TubeGuardChild>? = try {
        childrenIn(Json.parseToJsonElement(body).jsonObject)
    } catch (e: Exception) {
        null
    }

    /** The Shorts setting for the whole TV in a reply, true for Block, or null when the reply doesn't carry it (an older backend). */
    fun shortsBlocked(body: String): Boolean? = try {
        Json.parseToJsonElement(body).jsonObject["shorts"]?.jsonPrimitive?.contentOrNull?.let { it == "block" }
    } catch (e: Exception) {
        null
    }

    private fun childrenIn(root: JsonObject): List<TubeGuardChild>? = (root["children"] as? JsonArray)?.mapNotNull {
        val child = it as? JsonObject ?: return@mapNotNull null
        val id = child["id"]?.jsonPrimitive?.contentOrNull?.takeIf { v -> v.isNotEmpty() } ?: return@mapNotNull null
        val name = child["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        TubeGuardChild(id, name, shortsBlocked = child["shorts"]?.jsonPrimitive?.contentOrNull == "block")
    }

    private fun parsePaired(body: String): PairResult.Paired? = try {
        val root = Json.parseToJsonElement(body).jsonObject
        val token = root["deviceToken"]?.jsonPrimitive?.contentOrNull
        val id = root["deviceId"]?.jsonPrimitive?.contentOrNull
        val children = childrenIn(root) ?: emptyList()
        val shorts = root["shorts"]?.jsonPrimitive?.contentOrNull == "block"
        if (token.isNullOrEmpty() || id.isNullOrEmpty()) null else PairResult.Paired(id, token, children, shorts)
    } catch (e: Exception) {
        null
    }

}
