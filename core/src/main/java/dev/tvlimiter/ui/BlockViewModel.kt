package dev.tvlimiter.ui

import dev.tvlimiter.domain.BedtimeSchedule
import dev.tvlimiter.domain.BedtimeSpan
import dev.tvlimiter.domain.DayUsage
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
) {
    var firing: Limit? = null
        private set

    /** Set instead of [firing] while it is bedtime. */
    var bedtimeFiring: BedtimeSpan? = null
        private set

    val isBedtime: Boolean get() = bedtimeFiring != null
    var step: BlockStep = BlockStep.CHOOSE
        private set

    init {
        refresh()
        if (firing == null && bedtimeFiring == null) step = BlockStep.DONE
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
