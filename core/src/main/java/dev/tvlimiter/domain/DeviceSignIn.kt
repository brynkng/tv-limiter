package dev.tvlimiter.domain

/**
 * Signing a TV in with TubeGuard by QR code. The TV asks TubeGuard for a sign-in request ([StartResult]),
 * shows its code, and asks again every few seconds ([TokenResult]) until a parent approves it on their phone.
 * The steps follow RFC 8628 (OAuth device sign-in), so the backend's answers use its names.
 */
object DeviceSignIn {
    /** The letters a code is made of. Never vowels, so a code never spells a word. Same list as the backend. */
    const val CODE_LETTERS = "BCDFGHJKLMNPQRSTVWXZ"
    const val CODE_LENGTH = 8

    /** Added to the wait between polls each time TubeGuard says to slow down, as RFC 8628 asks. */
    const val SLOW_DOWN_STEP_MS = 5_000L

    fun isCode(code: String): Boolean = code.length == CODE_LENGTH && code.all { it in CODE_LETTERS }

    /** "BCDFGHJK" is shown as "BCDF-GHJK", so it is easier to read off the TV and type. */
    fun formatCode(code: String): String =
        if (code.length == CODE_LENGTH) code.substring(0, 4) + "-" + code.substring(4) else code
}

/** A sign-in request TubeGuard made for this TV. [expiresAtMs] is on the clock the screen passed in when it got the answer. */
data class Started(
    val deviceCode: String,
    val userCode: String,
    val uri: String,
    val uriComplete: String,
    val expiresAtMs: Long,
    val intervalMs: Long,
    /** The picture the parent taps on their phone to show it is this TV, and its name. Null from an older backend. */
    val matchEmoji: String? = null,
    val matchName: String? = null,
) : StartResult {
    // The device code is what the TV polls with, so it is never written to a log.
    override fun toString() = "Started(userCode=$userCode, expiresAtMs=$expiresAtMs, intervalMs=$intervalMs)"
}

/** What TubeGuard said when the TV asked to start signing in. */
sealed interface StartResult {
    /** Too many sign-in requests from this TV's network. */
    data object RateLimited : StartResult

    /** The TV could not reach TubeGuard, or it answered with something the TV doesn't understand. */
    data object Unreachable : StartResult
}

/** What TubeGuard said when the TV asked whether a parent approved it yet. */
sealed interface TokenResult {
    /** No parent has answered yet. */
    data object Pending : TokenResult

    /** The TV asked too soon. Wait longer between polls. */
    data object SlowDown : TokenResult

    /** The code ran out (15 minutes), or was already used. The TV needs a new one. */
    data object Expired : TokenResult

    /** A parent said "This isn't my TV". */
    data object Denied : TokenResult

    /** Someone tapped the wrong picture on the phone, so TubeGuard stopped this code. The TV gets a new one. */
    data object NoMatch : TokenResult

    /** A parent approved. The backend answers as /api/pair does, so the TV connects the same way older builds did. */
    data class Paired(val paired: PairResult.Paired) : TokenResult

    data object RateLimited : TokenResult

    /** No answer, or one the TV doesn't understand. Keep trying on the next poll. */
    data object Unreachable : TokenResult
}
