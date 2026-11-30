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

    /** The family's children (GET), and linking one to this TV or creating one (POST). */
    const val DEVICE_CHILDREN = "/api/device/children"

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

    // Linking a child to a new profile ---------------------------------------------------------------------

    /** The ids TubeGuard uses for an age range, which are the ones the TV already saves. */
    private val presetIds: Map<AgeRange, String> = AgeRange.entries.associateWith { Json.encodeToString(AgeRange.serializer(), it).trim('"') }

    fun presetId(range: AgeRange): String = presetIds.getValue(range)

    /** The age range for a preset id, or null for one this TV doesn't know. */
    fun ageRangeOf(preset: String?): AgeRange? = presetIds.entries.firstOrNull { it.value == preset }?.key

    /** Body for linking a child the family already has to this TV. */
    fun attachChildBody(childId: String): String = buildJsonObject { put("childId", childId) }.toString()

    /** Body for creating a child. The age range becomes the child's TubeGuard age setting. */
    fun createChildBody(name: String, preset: AgeRange, timeZone: String): String = buildJsonObject {
        put("name", name.trim().take(MAX_NAME))
        put("preset", presetId(preset))
        put("timeZone", timeZone)
    }.toString()

    /** Every child of the family, or null when the reply isn't a list (a child with no id is skipped). */
    fun familyChildren(body: String): List<FamilyChild>? = try {
        (Json.parseToJsonElement(body).jsonObject["children"] as? JsonArray)?.mapNotNull {
            val child = it as? JsonObject ?: return@mapNotNull null
            val id = child["id"]?.jsonPrimitive?.contentOrNull?.takeIf { v -> v.isNotEmpty() } ?: return@mapNotNull null
            FamilyChild(
                id = id,
                name = child["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                preset = child["preset"]?.jsonPrimitive?.contentOrNull,
                onThisTv = child["onThisTv"]?.jsonPrimitive?.contentOrNull == "true",
            )
        }
    } catch (e: Exception) {
        null
    }

    /** The answer to [familyChildren]'s request, from the HTTP status and body. */
    fun familyChildrenResult(status: Int, body: String): FamilyChildrenResult = when {
        status == 401 -> FamilyChildrenResult.Disconnected
        status in 200..299 -> familyChildren(body)?.let { FamilyChildrenResult.Listed(it) } ?: FamilyChildrenResult.Failed
        else -> FamilyChildrenResult.Failed
    }

    /** The answer to linking or creating a child. A 403 paid_required carries the page where a parent can upgrade. */
    fun addChildResult(status: Int, body: String): AddChildResult = when {
        status == 401 -> AddChildResult.Disconnected
        status in 200..299 -> parseAdded(body) ?: AddChildResult.Failed
        status == 403 && errorCode(body) == "paid_required" -> AddChildResult.PaidRequired(errorField(body, "upgradeUrl")?.takeIf { isWebAddress(it) })
        else -> AddChildResult.Failed
    }

    private fun parseAdded(body: String): AddChildResult.Added? = try {
        val root = Json.parseToJsonElement(body).jsonObject
        val child = root["child"] as? JsonObject
        val id = child?.get("id")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }
        val children = childrenIn(root)
        if (child == null || id == null || children == null) {
            null
        } else {
            AddChildResult.Added(
                FamilyChild(id, child["name"]?.jsonPrimitive?.contentOrNull.orEmpty(), child["preset"]?.jsonPrimitive?.contentOrNull, onThisTv = true),
                children,
            )
        }
    } catch (e: Exception) {
        null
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

/** A child of the family as TubeGuard lists them for a new profile. [preset] is TubeGuard's age setting id, or null if unknown. */
data class FamilyChild(val id: String, val name: String, val preset: String?, val onThisTv: Boolean) {
    /** The age range [preset] stands for, or null when it isn't one this TV knows. */
    val ageRange: AgeRange? get() = TubeGuardWire.ageRangeOf(preset)
}

/** What asking for the family's children came to. */
sealed interface FamilyChildrenResult {
    data class Listed(val children: List<FamilyChild>) : FamilyChildrenResult

    /** The TV couldn't reach TubeGuard. */
    data object Offline : FamilyChildrenResult

    data object Failed : FamilyChildrenResult

    /** The token was refused: a parent removed this TV. */
    data object Disconnected : FamilyChildrenResult
}

/** What linking or creating a child came to. */
sealed interface AddChildResult {
    /** The child is on this TV now. [children] is every child this TV lists. */
    data class Added(val child: FamilyChild, val children: List<TubeGuardChild>) : AddChildResult

    /** A second child needs the paid plan. [upgradeUrl] is where a parent upgrades, or null when TubeGuard sent none. */
    data class PaidRequired(val upgradeUrl: String?) : AddChildResult

    data object Offline : AddChildResult

    data object Failed : AddChildResult

    data object Disconnected : AddChildResult
}

/** What a parent asked for: a child the family has, or a new one. */
sealed interface AddChildRequest {
    fun body(): String

    data class Attach(val childId: String) : AddChildRequest {
        override fun body() = TubeGuardWire.attachChildBody(childId)
    }

    data class Create(val name: String, val preset: AgeRange, val timeZone: String) : AddChildRequest {
        override fun body() = TubeGuardWire.createChildBody(name, preset, timeZone)
    }
}
