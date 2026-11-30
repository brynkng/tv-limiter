package dev.tvlimiter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinishShowAskTest {
    private val offer = FinishShowOffer("run", "com.youtube", "Episode 4", 25)
    private val ask = FinishShowAsk()

    private fun waiting(requestId: String = "r1") {
        assertTrue(ask.begin(offer))
        ask.sent("run", requestId)
    }

    @Test
    fun `nothing is asked until begin`() {
        assertNull(ask.forKey("run"))
        assertNull(ask.applyApproval("run"))
    }

    @Test
    fun `begin, sent and an answer move through the states`() {
        assertTrue(ask.begin(offer))
        assertEquals(AskState.ASKING, ask.forKey("run")?.state)
        ask.sent("run", "r1")
        assertEquals(AskState.WAITING, ask.forKey("run")?.state)
        assertEquals("r1", ask.forKey("run")?.requestId)
        ask.status("r1", FinishShowStatus.PENDING)
        assertEquals(AskState.WAITING, ask.forKey("run")?.state)
        ask.status("r1", FinishShowStatus.APPROVED)
        assertEquals(AskState.APPROVED, ask.forKey("run")?.state)
    }

    @Test
    fun `an approval is used once`() {
        waiting()
        ask.status("r1", FinishShowStatus.APPROVED)
        assertEquals(25, ask.applyApproval("run"))
        assertNull(ask.applyApproval("run"))
        assertNull(ask.forKey("run"))
        // A replayed answer for the used request changes nothing.
        ask.status("r1", FinishShowStatus.APPROVED)
        assertNull(ask.applyApproval("run"))
    }

    @Test
    fun `an approval is only for the run it was asked for, and only after a yes`() {
        waiting()
        assertNull(ask.applyApproval("run"))
        ask.status("r1", FinishShowStatus.APPROVED)
        assertNull(ask.applyApproval("another run"))
        assertEquals(25, ask.applyApproval("run"))
    }

    @Test
    fun `an answer for another request is ignored`() {
        waiting("r1")
        ask.status("old", FinishShowStatus.APPROVED)
        assertEquals(AskState.WAITING, ask.forKey("run")?.state)
        assertNull(ask.applyApproval("run"))
    }

    @Test
    fun `a settled ask does not change again`() {
        waiting()
        ask.status("r1", FinishShowStatus.DENIED)
        ask.status("r1", FinishShowStatus.APPROVED)
        assertEquals(AskState.DENIED, ask.forKey("run")?.state)
        assertNull(ask.applyApproval("run"))
    }

    @Test
    fun `an answer before the request id is known is ignored`() {
        assertTrue(ask.begin(offer))
        ask.status("r1", FinishShowStatus.APPROVED)
        assertEquals(AskState.ASKING, ask.forKey("run")?.state)
    }

    @Test
    fun `an ask in progress cannot be started twice`() {
        assertTrue(ask.begin(offer))
        assertFalse(ask.begin(offer))
        ask.sent("run", "r1")
        assertFalse(ask.begin(offer))
        ask.status("r1", FinishShowStatus.APPROVED)
        assertFalse(ask.begin(offer))
    }

    @Test
    fun `a denied, expired or failed ask may be started again`() {
        waiting()
        ask.status("r1", FinishShowStatus.DENIED)
        assertTrue(ask.begin(offer))
        assertEquals(AskState.ASKING, ask.forKey("run")?.state)
        ask.failed("run")
        assertEquals(AskState.FAILED, ask.forKey("run")?.state)
        assertTrue(ask.begin(offer))
        ask.sent("run", "r2")
        ask.status("r2", FinishShowStatus.EXPIRED)
        assertEquals(AskState.EXPIRED, ask.forKey("run")?.state)
        assertTrue(ask.begin(offer))
        assertNull(ask.forKey("run")?.requestId)
    }

    @Test
    fun `an ask for another run replaces the old one`() {
        waiting()
        assertTrue(ask.begin(offer.copy(runKey = "later")))
        assertNull(ask.forKey("run"))
        assertEquals(AskState.ASKING, ask.forKey("later")?.state)
        // The old request's answer can no longer land.
        ask.sent("later", "r2")
        ask.status("r1", FinishShowStatus.APPROVED)
        assertEquals(AskState.WAITING, ask.forKey("later")?.state)
    }

    @Test
    fun `sent and failed for the wrong run or state are ignored`() {
        assertTrue(ask.begin(offer))
        ask.sent("other", "r9")
        ask.failed("other")
        assertEquals(AskState.ASKING, ask.forKey("run")?.state)
        ask.sent("run", "r1")
        ask.failed("run")
        ask.sent("run", "r2")
        assertEquals("r1", ask.forKey("run")?.requestId)
        assertEquals(AskState.WAITING, ask.forKey("run")?.state)
    }

    @Test
    fun `clear forgets the ask`() {
        waiting()
        ask.clear()
        assertNull(ask.forKey("run"))
    }
}
