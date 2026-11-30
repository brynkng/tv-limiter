package dev.tvlimiter.ui

import dev.tvlimiter.domain.PairResult
import dev.tvlimiter.domain.StartResult
import dev.tvlimiter.domain.Started
import dev.tvlimiter.domain.TokenResult
import dev.tvlimiter.domain.TubeGuardChild
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignInViewModelTest {
    private val model = SignInViewModel(consentNeeded = false)
    private var codes = 0

    private fun started(nowMs: Long, intervalMs: Long = 5_000, ttlMs: Long = 900_000): Started {
        codes++
        return Started("device$codes", "BCDFGHJK", "https://app.example/tv", "https://app.example/tv?code=BCDFGHJK", nowMs + ttlMs, intervalMs)
    }

    /** Runs the start step the screen would run, and returns the code it got. */
    private fun start(nowMs: Long, ttlMs: Long = 900_000): Started {
        assertEquals(SignInViewModel.Step.Start, model.tick(nowMs))
        return started(nowMs, ttlMs = ttlMs).also { model.started(it, nowMs) }
    }

    private fun poll(nowMs: Long): String = (model.tick(nowMs) as SignInViewModel.Step.Poll).deviceCode

    private val paired = PairResult.Paired("d1", "t1", listOf(TubeGuardChild("c1", "Ana"), TubeGuardChild("c2", "Ben")))

    @Test
    fun `it starts by asking for a code once, and shows it in two halves`() {
        assertEquals(SignInViewModel.Step.Start, model.tick(0))
        // The answer is still on its way: no second request.
        assertEquals(SignInViewModel.Step.Wait, model.tick(500))
        model.started(started(1_000), 1_000)
        val showing = model.status as SignInViewModel.Status.ShowingCode
        assertEquals("BCDF-GHJK", showing.code)
        assertEquals("https://app.example/tv?code=BCDFGHJK", showing.uriComplete)
        assertNull(showing.notice)
    }

    @Test
    fun `the first poll waits one interval, and polls never overlap`() {
        start(0)
        assertEquals(5_000L, model.nextPollAtMs)
        assertEquals(SignInViewModel.Step.Wait, model.tick(4_999))
        assertEquals("device1", poll(5_000))
        assertEquals(SignInViewModel.Step.Wait, model.tick(20_000))
    }

    @Test
    fun `while no parent has answered it polls again one interval after each answer`() {
        start(0)
        val code = poll(5_000)
        model.polled(code, TokenResult.Pending, 5_300)
        assertEquals(10_300L, model.nextPollAtMs)
        assertEquals(SignInViewModel.Step.Wait, model.tick(10_299))
        assertEquals(code, poll(10_300))
    }

    @Test
    fun `after slow down the next poll is 10 seconds out, and the longer wait stays`() {
        start(0)
        model.polled(poll(5_000), TokenResult.SlowDown, 5_000)
        assertEquals(15_000L, model.nextPollAtMs)
        model.polled(poll(15_000), TokenResult.Pending, 15_000)
        assertEquals(25_000L, model.nextPollAtMs)
    }

    @Test
    fun `an approval moves to connected with the children and stops polling`() {
        start(0)
        model.polled(poll(5_000), TokenResult.Paired(paired), 5_000)
        val connected = model.status as SignInViewModel.Status.Connected
        assertEquals(paired, connected.paired)
        assertEquals(listOf("Ana", "Ben"), connected.children)
        assertEquals("Ana and Ben", SignInViewModel.names(connected.children))
        assertNull(model.nextPollAtMs)
        assertEquals(SignInViewModel.Step.Wait, model.tick(60_000))
    }

    @Test
    fun `a refusal stops polling and says so in plain words`() {
        start(0)
        model.polled(poll(5_000), TokenResult.Denied, 5_000)
        assertEquals(SignInViewModel.Status.Denied, model.status)
        assertEquals("The parent app said no. Choose Sign in to try again.", SignInViewModel.Status.Denied.MESSAGE)
        assertEquals(SignInViewModel.Step.Wait, model.tick(60_000))
        model.tryAgain()
        assertEquals(SignInViewModel.Step.Start, model.tick(61_000))
    }

    @Test
    fun `when TubeGuard can't be reached it keeps the code on screen, says why, and polls again`() {
        start(0)
        model.polled(poll(5_000), TokenResult.Unreachable, 5_000)
        val showing = model.status as SignInViewModel.Status.ShowingCode
        assertEquals(SignInViewModel.UNREACHABLE, showing.notice)
        assertEquals("device1", poll(10_000))
        model.polled("device1", TokenResult.Pending, 10_000)
        assertNull((model.status as SignInViewModel.Status.ShowingCode).notice)
    }

    @Test
    fun `past its expiry a code is replaced 3 times, then it offers a new code`() {
        start(0, ttlMs = 900_000)
        var now = 900_000L
        repeat(3) {
            assertEquals(SignInViewModel.Step.Start, model.tick(now))
            model.started(started(now), now)
            now += 900_000
        }
        assertEquals(SignInViewModel.Step.Wait, model.tick(now))
        assertEquals(SignInViewModel.Status.NeedsNewCode, model.status)
        assertNull(model.nextPollAtMs)
        // "Get a new code" starts over with 3 more automatic codes.
        model.tryAgain()
        assertEquals(SignInViewModel.Step.Start, model.tick(now))
    }

    @Test
    fun `a code TubeGuard says ran out is replaced like one that ran out on the TV`() {
        start(0)
        model.polled(poll(5_000), TokenResult.Expired, 5_000)
        assertEquals(SignInViewModel.Status.Starting, model.status)
        assertEquals(SignInViewModel.Step.Start, model.tick(5_000))
    }

    @Test
    fun `an answer for a code that was already replaced is ignored`() {
        start(0, ttlMs = 10_000)
        val old = poll(5_000)
        // The code runs out while that poll is still on its way, and a new one is shown.
        assertEquals(SignInViewModel.Step.Start, model.tick(10_000))
        model.started(started(10_000), 10_000)
        model.polled(old, TokenResult.Denied, 10_500)
        assertEquals("BCDF-GHJK", (model.status as SignInViewModel.Status.ShowingCode).code)
        assertEquals("device2", poll(15_000))
    }

    @Test
    fun `an answer nobody asked for changes nothing`() {
        start(0)
        model.polled("device1", TokenResult.Paired(paired), 1_000)
        assertEquals(SignInViewModel.Status.ShowingCode::class, model.status::class)
    }

    @Test
    fun `a start that fails says why and waits for the parent to try again`() {
        model.tick(0)
        model.started(StartResult.Unreachable, 0)
        assertEquals(SignInViewModel.Status.Problem(SignInViewModel.UNREACHABLE), model.status)
        assertEquals(SignInViewModel.Step.Wait, model.tick(10_000))
        model.tryAgain()
        model.tick(10_000)
        model.started(StartResult.RateLimited, 10_000)
        assertEquals(SignInViewModel.Status.Problem(SignInViewModel.RATE_LIMITED), model.status)
    }

    @Test
    fun `too many tries while polling stops and says to wait`() {
        start(0)
        model.polled(poll(5_000), TokenResult.RateLimited, 5_000)
        assertEquals(SignInViewModel.Status.Problem(SignInViewModel.RATE_LIMITED), model.status)
        assertNull(model.nextPollAtMs)
    }

    @Test
    fun `try again does nothing while a code is showing or after connecting`() {
        start(0)
        model.tryAgain()
        assertEquals(SignInViewModel.Status.ShowingCode::class, model.status::class)
        model.polled(poll(5_000), TokenResult.Paired(paired), 5_000)
        model.tryAgain()
        assertEquals(SignInViewModel.Status.Connected::class, model.status::class)
    }

    @Test
    fun `a TV that hasn't agreed shows the disclosure and asks TubeGuard nothing`() {
        val waiting = SignInViewModel(consentNeeded = true)
        assertEquals(SignInViewModel.Status.NeedsConsent, waiting.status)
        listOf(0L, 1_000L, 60_000L, 3_600_000L).forEach { assertEquals(SignInViewModel.Step.Wait, waiting.tick(it)) }
        assertEquals(SignInViewModel.Status.NeedsConsent, waiting.status)
    }

    @Test
    fun `nothing gets past the disclosure without Agree`() {
        val waiting = SignInViewModel(consentNeeded = true)
        // Try again is not a way around it.
        waiting.tryAgain()
        assertEquals(SignInViewModel.Step.Wait, waiting.tick(0))
        // Neither is an answer that arrives without a request: a code, or a pairing, is ignored.
        waiting.started(started(0), 0)
        waiting.polled("device1", TokenResult.Paired(paired), 0)
        assertEquals(SignInViewModel.Status.NeedsConsent, waiting.status)
        assertNull(waiting.nextPollAtMs)
    }

    @Test
    fun `after Agree it asks for a code as usual`() {
        val waiting = SignInViewModel(consentNeeded = true)
        waiting.agreed()
        assertEquals(SignInViewModel.Status.Starting, waiting.status)
        assertEquals(SignInViewModel.Step.Start, waiting.tick(0))
        // Agree again later changes nothing.
        waiting.agreed()
        assertEquals(SignInViewModel.Step.Wait, waiting.tick(100))
    }

    @Test
    fun `shows the picture to match next to the code`() {
        assertEquals(SignInViewModel.Step.Start, model.tick(0))
        model.started(started(0).copy(matchEmoji = "\uD83D\uDC36", matchName = "Dog"), 0)
        val showing = model.status as SignInViewModel.Status.ShowingCode
        assertEquals("\uD83D\uDC36", showing.matchEmoji)
        assertEquals("Dog", showing.matchName)
    }

    @Test
    fun `a wrong picture gets a new code by itself and says why`() {
        start(0)
        model.polled(poll(5_000), TokenResult.NoMatch, 5_000)
        assertEquals(SignInViewModel.Status.Starting, model.status)
        start(6_000)
        val showing = model.status as SignInViewModel.Status.ShowingCode
        assertEquals(SignInViewModel.NO_MATCH, showing.notice)
        // The notice stays while the parent tries the new code.
        model.polled(poll(11_000), TokenResult.Pending, 11_000)
        assertEquals(SignInViewModel.NO_MATCH, (model.status as SignInViewModel.Status.ShowingCode).notice)
    }

    @Test
    fun `wrong pictures can't make the TV ask for codes forever`() {
        var now = 0L
        start(now)
        repeat(SignInViewModel.MAX_AUTOMATIC_CODES) {
            now += 5_000
            model.polled(poll(now), TokenResult.NoMatch, now)
            start(now)
        }
        now += 5_000
        model.polled(poll(now), TokenResult.NoMatch, now)
        assertEquals(SignInViewModel.Status.NeedsNewCode, model.status)
    }
}
