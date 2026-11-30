package dev.tvlimiter.domain

/** What TubeGuard says about a request to finish a show. */
enum class FinishShowStatus { PENDING, APPROVED, DENIED, EXPIRED }

/** What sending a request to finish a show came to. */
sealed interface FinishShowSent {
    data class Sent(val requestId: String) : FinishShowSent
    data object Unreachable : FinishShowSent
    data object Refused : FinishShowSent

    /** This TV has asked too many times lately. */
    data object TooMany : FinishShowSent
}

/** What checking on a request to finish a show came to. */
sealed interface FinishShowFetch {
    data class Got(val status: FinishShowStatus, val minutes: Int?) : FinishShowFetch

    /** TubeGuard has no such request for this TV. */
    data object Gone : FinishShowFetch
    data object Unreachable : FinishShowFetch
}

/** What the block screen shows for the ask to finish the show: the show and the minutes it has left. */
data class FinishShowOffer(val runKey: String, val packageName: String, val title: String?, val minutes: Int)

enum class AskState {
    /** Being sent to TubeGuard. */
    ASKING,

    /** A parent has been asked and has not answered. */
    WAITING,
    APPROVED,
    DENIED,

    /** No answer in time, so the answer is no. The child may ask again. */
    EXPIRED,

    /** The request could not be sent. The child may try again. */
    FAILED,
}

/**
 * The one ask to finish a show that this TV has open, kept in memory and keyed to the run of the clock it was made
 * for. It survives the block screen closing, so a child who goes home and comes back to the same app in the same run
 * finds it waiting. An approval is used once: [applyApproval] gives the minutes the first time and nothing after.
 */
class FinishShowAsk {
    data class Pending(
        val key: String,
        val packageName: String,
        val title: String?,
        val minutes: Int,
        val requestId: String?,
        val state: AskState,
    )

    private var current: Pending? = null

    /** The ask made for run [key], or null when there is none. */
    @Synchronized fun forKey(key: String): Pending? = current?.takeIf { it.key == key }

    /**
     * Starts asking for [offer]. Returns false when an ask for the same run is already being sent, is waiting, or was
     * approved and not used yet. A denied, expired or failed ask for the run may be started again, and an ask for
     * another run is dropped.
     */
    @Synchronized fun begin(offer: FinishShowOffer): Boolean {
        val open = current
        if (open != null && open.key == offer.runKey && open.state in BUSY) return false
        current = Pending(offer.runKey, offer.packageName, offer.title, offer.minutes, requestId = null, state = AskState.ASKING)
        return true
    }

    /** TubeGuard took the request. Ignored unless an ask for [key] is being sent. */
    @Synchronized fun sent(key: String, requestId: String) {
        val open = current ?: return
        if (open.key != key || open.state != AskState.ASKING) return
        current = open.copy(requestId = requestId, state = AskState.WAITING)
    }

    /** The request could not be sent. Ignored unless an ask for [key] is being sent. */
    @Synchronized fun failed(key: String) {
        val open = current ?: return
        if (open.key != key || open.state != AskState.ASKING) return
        current = open.copy(state = AskState.FAILED)
    }

    /** TubeGuard's word on request [requestId]. An answer for any other request, or one already settled, is ignored. */
    @Synchronized fun status(requestId: String, status: FinishShowStatus) {
        val open = current ?: return
        if (open.requestId != requestId || open.state != AskState.WAITING) return
        val next = when (status) {
            FinishShowStatus.PENDING -> return
            FinishShowStatus.APPROVED -> AskState.APPROVED
            FinishShowStatus.DENIED -> AskState.DENIED
            FinishShowStatus.EXPIRED -> AskState.EXPIRED
        }
        current = open.copy(state = next)
    }

    /**
     * The minutes a parent allowed for run [key], the first time this is called after an approval. After that, and
     * for any other run or state, null. The ask is cleared, so a replayed answer cannot give time twice.
     */
    @Synchronized fun applyApproval(key: String): Int? {
        val open = current ?: return null
        if (open.key != key || open.state != AskState.APPROVED) return null
        current = null
        return open.minutes
    }

    /** Forgets the ask. For tests that share the one instance. */
    @Synchronized fun clear() {
        current = null
    }

    companion object {
        /** The most minutes a request may ask for. TubeGuard refuses more. */
        const val MAX_MINUTES = 240

        private val BUSY = setOf(AskState.ASKING, AskState.WAITING, AskState.APPROVED)

        /** The one ask, shared by the block screen across its being closed and opened. */
        val shared = FinishShowAsk()
    }
}
