package dev.tvlimiter.ui

import dev.tvlimiter.domain.BedtimeSchedule
import dev.tvlimiter.domain.BedtimeSpan
import dev.tvlimiter.domain.AskState
import dev.tvlimiter.domain.DayUsage
import dev.tvlimiter.domain.FinishShowAsk
import dev.tvlimiter.domain.FinishShowFetch
import dev.tvlimiter.domain.FinishShowOffer
import dev.tvlimiter.domain.FinishShowSent
import dev.tvlimiter.domain.FinishShowStatus
import dev.tvlimiter.domain.GrantChoice
import dev.tvlimiter.domain.Limit
import dev.tvlimiter.domain.LimitEvaluator
import dev.tvlimiter.domain.PinCheck
import dev.tvlimiter.domain.PinGuard
import java.time.DayOfWeek

enum class BlockStep { CHOOSE, PIN, GRANT, DONE }

/**
 * Drives the block screen: name the limit that ran out, then go home or enter the PIN and
 * pick how much time to add. When two limits ran out together, the owner moves straight on to
 * the second one's grant menu without typing the PIN again. Each grant still goes only to the
 * limit it was picked for. Bedtime comes before any limit, since more time on a limit doesn't help at bedtime;
 * there the parent picks how long the TV stays on instead.
 *
 * When the time cap cut off a show that still had time left, [finishShowOffer] gives it and the child may ask a parent
 * to let it finish, if the TV is [connected] to TubeGuard. The ask is held in [ask], which outlives this screen, and
 * is answered by polling ([pollingRequestId], [pollResult]). A yes calls [extend] and lets the app resume.
 */
class BlockViewModel(
    private val blockedPackage: String,
    private val limits: () -> List<Limit>,
    private val usage: () -> DayUsage,
    private val weekday: () -> DayOfWeek,
    private val recordGrant: (limitId: String, choice: GrantChoice) -> Unit,
    private val guard: PinGuard,
    private val appLabel: (packageName: String) -> String,
    private val startParentMode: () -> Unit = {},
    /** The bedtime blocking the TV now, or null. */
    private val bedtime: () -> BedtimeSpan? = { null },
    private val stayOn: (choice: GrantChoice) -> Unit = {},
    /** The show the cap cut off for the limit or bedtime that is blocking, or null. Asked once the block is known. */
    private val finishShowOffer: (limit: Limit?, bedtime: BedtimeSpan?) -> FinishShowOffer? = { _, _ -> null },
    /** Whether this TV is signed in to TubeGuard, so a parent can be asked. */
    private val connected: () -> Boolean = { false },
    /** Gives the show [FinishShowOffer.minutes] more, after a parent said yes. */
    private val extend: (offer: FinishShowOffer, minutes: Int) -> Unit = { _, _ -> },
    private val ask: FinishShowAsk = FinishShowAsk(),
) {
    var firing: Limit? = null
        private set

    /** Set instead of [firing] while it is bedtime. */
    var bedtimeFiring: BedtimeSpan? = null
        private set

    val isBedtime: Boolean get() = bedtimeFiring != null
    var step: BlockStep = BlockStep.CHOOSE
        private set

    /** The show that may be asked about, or null. Fixed when the screen opens. */
    private var offer: FinishShowOffer? = null

    /** A short line under the buttons for something that didn't work. */
    var notice: String? = null
        private set

    init {
        refresh()
        if (firing == null && bedtimeFiring == null) {
            step = BlockStep.DONE
        } else {
            offer = finishShowOffer(firing, bedtimeFiring)
            // A parent may have said yes while the child was away from this screen.
            applyApproval()
        }
    }

    private val pending: FinishShowAsk.Pending? get() = offer?.let { ask.forKey(it.runKey) }

    /** Whether "Ask to finish the show" is on offer now. */
    val canAskToFinish: Boolean
        get() {
            val offer = offer ?: return false
            if (step != BlockStep.CHOOSE || !connected()) return false
            val state = pending?.state
            return state == null || state == AskState.EXPIRED || state == AskState.FAILED
        }

    val askToFinishLabel: String get() = offer?.let { "Ask to finish the show (${it.minutes} min left)" } ?: ""

    /** What to say about the ask under the buttons, or null when nothing was asked. */
    val askStatus: String?
        get() = when (pending?.state) {
            AskState.ASKING -> "Asking a parent..."
            AskState.WAITING -> "Asked a parent. Waiting for an answer."
            AskState.DENIED -> "A parent said no."
            AskState.EXPIRED -> "No answer. You can ask again."
            AskState.APPROVED, AskState.FAILED, null -> null
        }

    /** Whether to keep asking TubeGuard for the answer. */
    val polling: Boolean get() = step == BlockStep.CHOOSE && pending?.state == AskState.WAITING

    /** The request to check on while [polling], or null. */
    val pollingRequestId: String? get() = if (polling) pending?.requestId else null

    /**
     * The child pressed the ask button. Returns what to send, or null when it can't be asked now. The caller sends it
     * off the main thread and reports back with [askResult].
     */
    fun askToFinish(): FinishShowOffer? {
        val offer = offer ?: return null
        if (!canAskToFinish || !ask.begin(offer)) return null
        notice = null
        return offer
    }

    fun askResult(result: FinishShowSent) {
        val offer = offer ?: return
        notice = null
        when (result) {
            is FinishShowSent.Sent -> ask.sent(offer.runKey, result.requestId)
            FinishShowSent.Unreachable -> failAsk(offer, "Couldn't reach the parents' app. Try again.")
            FinishShowSent.Refused -> failAsk(offer, "A parent can't be asked about this one.")
            FinishShowSent.TooMany -> failAsk(offer, "You have asked a lot already. Try again later.")
        }
    }

    private fun failAsk(offer: FinishShowOffer, text: String) {
        ask.failed(offer.runKey)
        notice = text
    }

    /** A parent's answer, read from TubeGuard for the request [requestId]. A yes lets the app resume. */
    fun pollResult(requestId: String, fetched: FinishShowFetch) {
        val offer = offer ?: return
        when (fetched) {
            is FinishShowFetch.Got -> ask.status(requestId, fetched.status)
            // TubeGuard no longer knows the request, so nobody can answer it.
            FinishShowFetch.Gone -> ask.status(requestId, FinishShowStatus.EXPIRED)
            FinishShowFetch.Unreachable -> Unit
        }
        if (ask.forKey(offer.runKey)?.state != AskState.WAITING) notice = null
        applyApproval()
    }

    /** Uses an approval once: the show gets its minutes and the app resumes. */
    private fun applyApproval() {
        val offer = offer ?: return
        if (step != BlockStep.CHOOSE) return
        val minutes = ask.applyApproval(offer.runKey) ?: return
        extend(offer, minutes)
        step = BlockStep.DONE
    }

    val headline: String
        get() = when (val limit = firing) {
            null -> if (isBedtime) "It's bedtime" else ""
            else -> if (limit.isWholeTv) "TV time is done for today" else "${appLabel(blockedPackage)} is done for today"
        }

    /** The limit's own name, used on the grant menu. */
    val limitName: String
        get() = firing?.let { if (it.isWholeTv) "TV time" else appLabel(blockedPackage) } ?: ""

    /** "The TV turns back on at 7:00 AM." during bedtime. */
    val bedtimeEnds: String?
        get() = bedtimeFiring?.let { "The TV turns back on at ${BedtimeSchedule.clock(it.end)}." }

    fun requestPin() {
        if (step == BlockStep.CHOOSE) step = BlockStep.PIN
    }

    fun cancelPin() {
        if (step == BlockStep.PIN) step = BlockStep.CHOOSE
        // An answer may have come while the passkey pad was up.
        applyApproval()
    }

    fun submitPin(pin: String): PinCheck = checkPin(pin).also { applyCheck(it) }

    /** The slow part, safe to run off the main thread: it only reads and writes the passkey file. */
    fun checkPin(pin: String): PinCheck = guard.check(pin)

    fun applyCheck(check: PinCheck) {
        if (check == PinCheck.Ok && step == BlockStep.PIN) step = BlockStep.GRANT
    }

    fun grant(choice: GrantChoice) {
        if (step != BlockStep.GRANT) return
        when {
            bedtimeFiring != null -> stayOn(choice)
            else -> recordGrant((firing ?: return).id, choice)
        }
        refresh()
        step = if (firing == null && bedtimeFiring == null) BlockStep.DONE else BlockStep.GRANT
    }

    /** Lifts every limit and bedtime until the TV sleeps, after the passkey, and lets the app resume. */
    fun parentMode() {
        if (step != BlockStep.GRANT) return
        startParentMode()
        step = BlockStep.DONE
    }

    private fun refresh() {
        bedtimeFiring = bedtime()
        firing = if (bedtimeFiring != null) null else LimitEvaluator.evaluate(limits(), usage(), weekday(), blockedPackage).blocking?.limit
    }
}
