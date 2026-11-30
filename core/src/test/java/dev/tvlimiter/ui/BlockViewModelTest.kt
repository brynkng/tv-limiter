package dev.tvlimiter.ui

import dev.tvlimiter.domain.BedtimeSpan
import dev.tvlimiter.domain.DayUsage
import dev.tvlimiter.domain.FinishShowAsk
import dev.tvlimiter.domain.FinishShowFetch
import dev.tvlimiter.domain.FinishShowOffer
import dev.tvlimiter.domain.FinishShowSent
import dev.tvlimiter.domain.FinishShowStatus
import dev.tvlimiter.domain.GrantChoice
import dev.tvlimiter.domain.InMemoryPinStore
import dev.tvlimiter.domain.Limit
import dev.tvlimiter.domain.PinCheck
import dev.tvlimiter.domain.PinGuard
import dev.tvlimiter.domain.PinHasher
import dev.tvlimiter.domain.UsageLedger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockViewModelTest {
    private val youtube = "com.google.android.youtube.tv"
    private val day = LocalDate.parse("2026-11-10")
    private val appLimit = Limit.newAppLimit(youtube)
    private val tvLimit = Limit.defaultWholeTv().copy(enabled = true)
    private val guard = PinGuard(InMemoryPinStore(), PinHasher(iterations = 1_000)) { 0L }.apply { setPin("2468") }
    private var usage = DayUsage(date = day.toString())
    private val grants = mutableListOf<Pair<String, GrantChoice>>()
    private var parentModeStarted = false
    private var bedtime: BedtimeSpan? = null
    private val stayOns = mutableListOf<GrantChoice>()

    private fun model(limits: List<Limit> = listOf(tvLimit, appLimit)) = BlockViewModel(
        blockedPackage = youtube,
        limits = { limits },
        usage = { usage },
        weekday = { DayOfWeek.TUESDAY },
        recordGrant = { id, choice ->
            grants += id to choice
            usage = UsageLedger.grant(usage, id, choice, day)
        },
        guard = guard,
        appLabel = { "YouTube" },
        startParentMode = { parentModeStarted = true },
        bedtime = { bedtime },
        stayOn = { choice ->
            stayOns += choice
            bedtime = null
        },
    )

    private val tonight = BedtimeSpan(LocalDateTime.parse("2026-11-10T20:00"), LocalDateTime.parse("2026-11-11T07:00"))

    private fun use(minutesOnYoutube: Long, otherMinutes: Long = 0) {
        usage = UsageLedger.charge(usage, youtube, minutesOnYoutube * 60, day)
        usage = UsageLedger.charge(usage, "other", otherMinutes * 60, day)
    }

    @Test
    fun `the headline names the app or TV time`() {
        use(60)
        assertEquals("YouTube is done for today", model().headline)
        usage = DayUsage(date = day.toString())
        use(10, 170)
        assertEquals("TV time is done for today", model().headline)
    }

    @Test
    fun `a correct PIN opens the grant menu and a wrong one stays on the pad`() {
        use(60)
        val model = model()
        model.requestPin()
        assertEquals(PinCheck.Wrong(4), model.submitPin("1111"))
        assertEquals(BlockStep.PIN, model.step)
        assertEquals(PinCheck.Ok, model.submitPin("2468"))
        assertEquals(BlockStep.GRANT, model.step)
    }

    @Test
    fun `plus 15 is recorded for the fired limit only and lets the app back in`() {
        use(60)
        val model = model()
        model.requestPin()
        model.submitPin("2468")
        model.grant(GrantChoice.PLUS_15)
        assertEquals(listOf(appLimit.id to GrantChoice.PLUS_15), grants)
        assertEquals(BlockStep.DONE, model.step)
    }

    @Test
    fun `rest of day records an unlimited grant for that limit`() {
        use(60)
        val model = model()
        model.requestPin()
        model.submitPin("2468")
        model.grant(GrantChoice.REST_OF_DAY)
        assertTrue(appLimit.id in usage.restOfDayLimitIds)
        assertEquals(BlockStep.DONE, model.step)
    }

    @Test
    fun `when both limits ran out together the second grant needs no second PIN`() {
        use(60, 120)
        val model = model()
        assertEquals("YouTube is done for today", model.headline)
        model.requestPin()
        model.submitPin("2468")
        model.grant(GrantChoice.PLUS_30)
        assertEquals(BlockStep.GRANT, model.step)
        assertEquals("TV time is done for today", model.headline)
        model.grant(GrantChoice.PLUS_30)
        assertEquals(listOf(appLimit.id to GrantChoice.PLUS_30, tvLimit.id to GrantChoice.PLUS_30), grants)
        assertEquals(BlockStep.DONE, model.step)
    }

    @Test
    fun `while locked out the pad refuses entry with a countdown message`() {
        use(60)
        val model = model()
        model.requestPin()
        repeat(5) { model.submitPin("0000") }
        val check = model.submitPin("2468")
        assertTrue(check is PinCheck.LockedOut)
        assertEquals("Try again in 60s", pinFeedback(check))
        assertEquals("Wrong passkey, 1 try left", pinFeedback(PinCheck.Wrong(1)))
        assertEquals(BlockStep.PIN, model.step)
    }

    @Test
    fun `grants are ignored until the PIN is entered`() {
        use(60)
        val model = model()
        model.grant(GrantChoice.REST_OF_DAY)
        assertTrue(grants.isEmpty())
        assertEquals(BlockStep.CHOOSE, model.step)
    }

    @Test
    fun `nothing ran out means there is nothing to block`() {
        use(10)
        assertEquals(BlockStep.DONE, model().step)
    }

    @Test
    fun `parent mode needs the passkey, then lets the app resume without a grant`() {
        use(minutesOnYoutube = 60)
        val m = model()
        m.parentMode()
        assertEquals(false, parentModeStarted)

        m.requestPin()
        m.submitPin("2468")
        m.parentMode()

        assertTrue(parentModeStarted)
        assertEquals(BlockStep.DONE, m.step)
        assertEquals(emptyList<Pair<String, GrantChoice>>(), grants)
    }

    @Test
    fun `bedtime blocks even with time left and says when the TV turns back on`() {
        use(10)
        bedtime = tonight
        val m = model()
        assertEquals(BlockStep.CHOOSE, m.step)
        assertEquals("It's bedtime", m.headline)
        assertEquals("The TV turns back on at 7:00 AM.", m.bedtimeEnds)
    }

    @Test
    fun `bedtime comes first, and staying on moves on to a limit that also ran out`() {
        use(60)
        bedtime = tonight
        val m = model()
        assertTrue(m.isBedtime)
        m.requestPin()
        m.submitPin("2468")
        m.grant(GrantChoice.PLUS_30)

        assertEquals(listOf(GrantChoice.PLUS_30), stayOns)
        assertEquals(emptyList<Pair<String, GrantChoice>>(), grants)
        assertEquals(BlockStep.GRANT, m.step)
        assertEquals("YouTube is done for today", m.headline)
    }

    @Test
    fun `staying on with time left lets the app resume`() {
        use(10)
        bedtime = tonight
        val m = model()
        m.requestPin()
        m.submitPin("2468")
        m.grant(GrantChoice.REST_OF_DAY)
        assertEquals(BlockStep.DONE, m.step)
    }

    // Asking to finish the show -------------------------------------------------------------------------

    private val offer = FinishShowOffer("p:run", youtube, "Episode 4", 25)
    private var signedIn = true
    private val extensions = mutableListOf<Pair<FinishShowOffer, Int>>()
    private var ask = FinishShowAsk()

    private fun askingModel(offered: FinishShowOffer? = offer) = BlockViewModel(
        blockedPackage = youtube,
        limits = { listOf(tvLimit, appLimit) },
        usage = { usage },
        weekday = { DayOfWeek.TUESDAY },
        recordGrant = { id, choice -> usage = UsageLedger.grant(usage, id, choice, day) },
        guard = guard,
        appLabel = { "YouTube" },
        bedtime = { bedtime },
        finishShowOffer = { _, _ -> offered },
        connected = { signedIn },
        extend = { o, minutes -> extensions += o to minutes },
        ask = ask,
    )

    private fun sent(id: String = "r1") = FinishShowSent.Sent(id)

    @Test
    fun `the ask is offered with the minutes left`() {
        use(60)
        val m = askingModel()
        assertTrue(m.canAskToFinish)
        assertEquals("Ask to finish the show (25 min left)", m.askToFinishLabel)
        assertNull(m.askStatus)
    }

    @Test
    fun `no offer, no ask`() {
        use(60)
        assertFalse(askingModel(offered = null).canAskToFinish)
        assertFalse(model().canAskToFinish)
        assertNull(model().askToFinish())
    }

    @Test
    fun `a TV that is not signed in to TubeGuard has no ask`() {
        use(60)
        signedIn = false
        val m = askingModel()
        assertFalse(m.canAskToFinish)
        assertNull(m.askToFinish())
    }

    @Test
    fun `asking sends the offer once, then waits and polls`() {
        use(60)
        val m = askingModel()
        assertEquals(offer, m.askToFinish())
        assertEquals("Asking a parent...", m.askStatus)
        assertFalse(m.canAskToFinish)
        assertNull(m.askToFinish())
        m.askResult(sent("r1"))
        assertEquals("Asked a parent. Waiting for an answer.", m.askStatus)
        assertTrue(m.polling)
        assertEquals("r1", m.pollingRequestId)
        m.pollResult("r1", FinishShowFetch.Got(FinishShowStatus.PENDING, 25))
        assertTrue(m.polling)
        assertTrue(extensions.isEmpty())
    }

    @Test
    fun `a yes extends the show and lets the app resume`() {
        use(60)
        val m = askingModel()
        m.askToFinish()
        m.askResult(sent())
        m.pollResult("r1", FinishShowFetch.Got(FinishShowStatus.APPROVED, 25))
        assertEquals(BlockStep.DONE, m.step)
        assertEquals(listOf(offer to 25), extensions)
        // A replay of the same answer gives no more time.
        m.pollResult("r1", FinishShowFetch.Got(FinishShowStatus.APPROVED, 25))
        assertEquals(1, extensions.size)
    }

    @Test
    fun `a no says so and takes the ask away`() {
        use(60)
        val m = askingModel()
        m.askToFinish()
        m.askResult(sent())
        m.pollResult("r1", FinishShowFetch.Got(FinishShowStatus.DENIED, 25))
        assertEquals("A parent said no.", m.askStatus)
        assertFalse(m.canAskToFinish)
        assertFalse(m.polling)
        assertEquals(BlockStep.CHOOSE, m.step)
        assertNull(m.askToFinish())
    }

    @Test
    fun `no answer in time brings the button back`() {
        use(60)
        val m = askingModel()
        m.askToFinish()
        m.askResult(sent())
        m.pollResult("r1", FinishShowFetch.Got(FinishShowStatus.EXPIRED, 25))
        assertEquals("No answer. You can ask again.", m.askStatus)
        assertTrue(m.canAskToFinish)
        // Asking again works, and the new request id is the one that counts.
        assertEquals(offer, m.askToFinish())
        m.askResult(sent("r2"))
        m.pollResult("r1", FinishShowFetch.Got(FinishShowStatus.APPROVED, 25))
        assertEquals(BlockStep.CHOOSE, m.step)
        m.pollResult("r2", FinishShowFetch.Got(FinishShowStatus.APPROVED, 25))
        assertEquals(BlockStep.DONE, m.step)
    }

    @Test
    fun `a request TubeGuard has lost counts as no answer`() {
        use(60)
        val m = askingModel()
        m.askToFinish()
        m.askResult(sent())
        m.pollResult("r1", FinishShowFetch.Gone)
        assertTrue(m.canAskToFinish)
        assertEquals("No answer. You can ask again.", m.askStatus)
    }

    @Test
    fun `an unreachable TubeGuard while waiting keeps waiting`() {
        use(60)
        val m = askingModel()
        m.askToFinish()
        m.askResult(sent())
        m.pollResult("r1", FinishShowFetch.Unreachable)
        assertTrue(m.polling)
        assertEquals("Asked a parent. Waiting for an answer.", m.askStatus)
    }

    @Test
    fun `a failed send says why and lets the child try again`() {
        use(60)
        val cases = listOf(
            FinishShowSent.Unreachable to "Couldn't reach the parents' app. Try again.",
            FinishShowSent.Refused to "A parent can't be asked about this one.",
            FinishShowSent.TooMany to "You have asked a lot already. Try again later.",
        )
        for ((result, words) in cases) {
            ask = FinishShowAsk()
            val m = askingModel()
            m.askToFinish()
            m.askResult(result)
            assertEquals(words, m.notice)
            assertTrue(m.canAskToFinish)
            assertFalse(m.polling)
        }
    }

    @Test
    fun `coming back to the same run finds the ask waiting and uses an answer that came meanwhile`() {
        use(60)
        val first = askingModel()
        first.askToFinish()
        first.askResult(sent())
        // The child went home. The screen is made again for the same run.
        val again = askingModel()
        assertEquals("Asked a parent. Waiting for an answer.", again.askStatus)
        assertFalse(again.canAskToFinish)
        assertTrue(again.polling)
        again.pollResult("r1", FinishShowFetch.Got(FinishShowStatus.APPROVED, 25))
        assertEquals(BlockStep.DONE, again.step)
        assertEquals(1, extensions.size)
    }

    @Test
    fun `an approval that is already in when the screen opens lets the app resume at once`() {
        use(60)
        val first = askingModel()
        first.askToFinish()
        first.askResult(sent())
        ask.status("r1", FinishShowStatus.APPROVED)
        val again = askingModel()
        assertEquals(BlockStep.DONE, again.step)
        assertEquals(1, extensions.size)
    }

    @Test
    fun `an ask for another run is not shown here`() {
        use(60)
        val first = askingModel()
        first.askToFinish()
        first.askResult(sent())
        val other = askingModel(offered = offer.copy(runKey = "p:later"))
        assertNull(other.askStatus)
        assertTrue(other.canAskToFinish)
    }

    @Test
    fun `the ask is hidden while the passkey is asked for, and the answer waits for the choose step`() {
        use(60)
        val m = askingModel()
        m.askToFinish()
        m.askResult(sent())
        m.requestPin()
        assertFalse(m.canAskToFinish)
        assertFalse(m.polling)
        ask.status("r1", FinishShowStatus.APPROVED)
        m.cancelPin()
        assertEquals(BlockStep.DONE, m.step)
        assertEquals(1, extensions.size)
    }

    @Test
    fun `the passkey still works while an ask waits`() {
        use(60)
        val m = askingModel()
        m.askToFinish()
        m.askResult(sent())
        m.requestPin()
        m.submitPin("2468")
        assertEquals(BlockStep.GRANT, m.step)
    }
}
