package dev.tvlimiter.ui

import dev.tvlimiter.domain.DeviceSignIn
import dev.tvlimiter.domain.PairResult
import dev.tvlimiter.domain.StartResult
import dev.tvlimiter.domain.Started
import dev.tvlimiter.domain.TokenResult

/**
 * Drives the "Sign in with TubeGuard" screen: getting a code, showing it, asking TubeGuard every few seconds
 * whether a parent approved it, and getting a new code when it runs out. It makes no network calls itself.
 * The screen calls [tick] about once a second while it is showing, runs the step it asks for off the main
 * thread, and hands the answer back to [started] or [polled]. Every time is on the screen's own clock
 * (elapsed time), so changing the TV's clock can't keep a code alive.
 *
 * When [consentNeeded] is true the screen starts on the monitoring disclosure, and nothing is asked of TubeGuard
 * until the parent agrees ([agreed]). There is no default, so a new caller has to decide.
 */
class SignInViewModel(consentNeeded: Boolean, private val maxAutomaticCodes: Int = MAX_AUTOMATIC_CODES) {
    sealed interface Status {
        /** Showing what TubeGuard will receive, with Agree and Not now. No code is asked for yet. */
        data object NeedsConsent : Status

        /** Asking TubeGuard for a code. */
        data object Starting : Status

        /**
         * Showing [code] (as "BCDF-GHJK") and waiting for a parent. [notice] says when TubeGuard can't be reached, or
         * that the last picture didn't match. [matchEmoji] and [matchName] are the picture the parent taps on their
         * phone, null from an older backend.
         */
        data class ShowingCode(
            val code: String,
            val uri: String,
            val uriComplete: String,
            val notice: String? = null,
            val matchEmoji: String? = null,
            val matchName: String? = null,
        ) : Status

        /** A parent approved. The screen saves [paired] with TubeGuard.connected and goes on to notification access. */
        data class Connected(val paired: PairResult.Paired) : Status {
            val children: List<String> get() = paired.children.map { it.name }
        }

        /** A parent said "This isn't my TV". */
        data object Denied : Status {
            const val MESSAGE = "The parent app said no. Choose Sign in to try again."
        }

        /** Codes ran out [MAX_AUTOMATIC_CODES] times in a row with nobody signing in. The screen offers "Get a new code". */
        data object NeedsNewCode : Status

        data class Problem(val message: String) : Status
    }

    /** What the screen should do now. */
    sealed interface Step {
        data object Wait : Step

        /** Ask TubeGuard for a code, then call [started]. */
        data object Start : Step

        /** Ask TubeGuard about [deviceCode], then call [polled] with it. */
        data class Poll(val deviceCode: String) : Step {
            override fun toString() = "Poll"
        }
    }

    var status: Status = if (consentNeeded) Status.NeedsConsent else Status.Starting
        private set

    /** When the next poll is due, or null when the screen isn't waiting to poll. */
    var nextPollAtMs: Long? = null
        private set

    private var request: Started? = null
    private var intervalMs = 0L
    private var startRunning = false
    private var pollRunning = false
    private var automaticCodes = 0
    /** Shown with the next code, for example after a picture didn't match. */
    private var nextNotice: String? = null

    fun tick(nowMs: Long): Step {
        when (status) {
            Status.Starting -> {
                if (startRunning) return Step.Wait
                startRunning = true
                return Step.Start
            }
            is Status.ShowingCode -> {
                val current = request ?: return Step.Wait
                if (nowMs >= current.expiresAtMs) {
                    codeRanOut()
                    return tick(nowMs)
                }
                val due = nextPollAtMs ?: return Step.Wait
                if (pollRunning || nowMs < due) return Step.Wait
                pollRunning = true
                return Step.Poll(current.deviceCode)
            }
            else -> return Step.Wait
        }
    }

    fun started(result: StartResult, nowMs: Long) {
        if (status != Status.Starting || !startRunning) return
        startRunning = false
        when (result) {
            is Started -> {
                request = result
                intervalMs = result.intervalMs
                // RFC 8628: wait one interval before the first poll.
                nextPollAtMs = nowMs + intervalMs
                status = Status.ShowingCode(
                    DeviceSignIn.formatCode(result.userCode),
                    result.uri,
                    result.uriComplete,
                    notice = nextNotice,
                    matchEmoji = result.matchEmoji,
                    matchName = result.matchName,
                )
                nextNotice = null
            }
            StartResult.RateLimited -> stop(Status.Problem(RATE_LIMITED))
            StartResult.Unreachable -> stop(Status.Problem(UNREACHABLE))
        }
    }

    /** The answer to a poll for [deviceCode]. An answer for an older code (one that already ran out) is ignored. */
    fun polled(deviceCode: String, result: TokenResult, nowMs: Long) {
        val showing = status as? Status.ShowingCode ?: return
        if (request?.deviceCode != deviceCode || !pollRunning) return
        pollRunning = false
        when (result) {
            // Keeps a "didn't match" notice up while the parent tries the new code.
            TokenResult.Pending -> waitAgain(nowMs, showing.copy(notice = showing.notice?.takeIf { it == NO_MATCH }))
            TokenResult.SlowDown -> {
                intervalMs += DeviceSignIn.SLOW_DOWN_STEP_MS
                waitAgain(nowMs, showing)
            }
            // Keep showing the code: the parent may still be on their phone, and the network may come back.
            TokenResult.Unreachable -> waitAgain(nowMs, showing.copy(notice = UNREACHABLE))
            TokenResult.Expired -> codeRanOut()
            TokenResult.Denied -> stop(Status.Denied)
            // Same as a code running out, so a page tapping wrong pictures can't make the TV ask for codes forever.
            TokenResult.NoMatch -> {
                nextNotice = NO_MATCH
                codeRanOut()
            }
            TokenResult.RateLimited -> stop(Status.Problem(RATE_LIMITED))
            is TokenResult.Paired -> stop(Status.Connected(result.paired))
        }
    }

    /** The parent agreed to the disclosure. The screen saves that, then this asks TubeGuard for a code. */
    fun agreed() {
        if (status == Status.NeedsConsent) status = Status.Starting
    }

    /** "Get a new code" or "Sign in" after a refusal or a problem. Starts again with a fresh count of new codes. */
    fun tryAgain() {
        // Never a way past the disclosure.
        if (status == Status.NeedsConsent) return
        if (status == Status.Starting || status is Status.ShowingCode || status is Status.Connected) return
        automaticCodes = 0
        nextNotice = null
        status = Status.Starting
    }

    private fun waitAgain(nowMs: Long, showing: Status.ShowingCode) {
        nextPollAtMs = nowMs + intervalMs
        status = showing
    }

    private fun codeRanOut() {
        request = null
        nextPollAtMs = null
        pollRunning = false
        if (automaticCodes < maxAutomaticCodes) {
            automaticCodes++
            status = Status.Starting
        } else {
            status = Status.NeedsNewCode
        }
    }

    private fun stop(next: Status) {
        request = null
        nextPollAtMs = null
        pollRunning = false
        status = next
    }

    companion object {
        /** How many times a code that ran out is replaced without asking. */
        const val MAX_AUTOMATIC_CODES = 3

        const val UNREACHABLE = "Can't reach TubeGuard. Check the TV's internet connection."
        const val NO_MATCH = "The picture tapped on the phone didn't match this TV. Here is a new code to try again."
        const val RATE_LIMITED = "Too many tries from this TV's network. Wait 15 minutes, then try again."

        /** "Ana", "Ana and Ben", "Ana, Ben and Cy". */
        fun names(children: List<String>): String = when (children.size) {
            0 -> "your family"
            1 -> children[0]
            else -> children.dropLast(1).joinToString(", ") + " and " + children.last()
        }
    }
}
