package dev.tvlimiter.ui

import android.animation.ObjectAnimator
import android.animation.TimeAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import dev.tvlimiter.R
import dev.tvlimiter.domain.Arrow
import dev.tvlimiter.domain.PasskeyMotion
import dev.tvlimiter.domain.PasskeyState
import dev.tvlimiter.domain.PinCheck
import java.util.concurrent.Executors

/**
 * Passkey entry. The code is a sequence of arrow presses on the remote, and the screen shows
 * only a row of circles that fill in as presses are entered. Every arrow fills the next circle
 * the same way, so the screen never shows which arrow was pressed. Held keys count once, and
 * number keys and OK are swallowed.
 *
 * Checking a code hashes it, which is slow on a TV, so the check runs on a background thread.
 * Meanwhile all circles stay filled and a wave runs along them, the hint says it is checking, and
 * keys are ignored. A right passkey lifts the circles away before the screen moves on.
 */
class PinPadView(context: Context, size: Int = PasskeyState.LENGTH) : LinearLayout(context) {
    private val state = PasskeyState(size)
    private val hintText = "Press $size arrow buttons on the remote"

    /** A long code gets smaller, closer circles so the row still fits the screen. */
    private val circleDp = if (size > PasskeyState.LENGTH) SMALL_CIRCLE_DP else CIRCLE_DP
    private val circles = context.row()
    private val hint = context.label(hintText, sizeSp = 16f, colorId = R.color.muted)
    private val feedback = context.label("", sizeSp = 16f, colorId = R.color.warn)
    private var lockoutSeconds: () -> Int = { 0 }
    private var onSubmit: (String) -> (() -> Unit) = { {} }
    private var checking = false

    /** What OK does on this pad, or null when OK does nothing. */
    private var onConfirm: (() -> Unit)? = null

    /** After a check, the circles stay full until the screen moves on or shows a wrong code. */
    private var holding = false

    /** True while a wrong code shakes the circles, before they clear. */
    private var wrong = false
    private val wave = TimeAnimator().apply {
        setTimeListener { _, totalMs, _ ->
            for (i in 0 until circles.childCount) {
                val scale = PasskeyMotion.waveScale(i, totalMs)
                circles.getChildAt(i).apply { scaleX = scale; scaleY = scale }
            }
        }
    }
    private val startWave = Runnable { if (ValueAnimator.areAnimatorsEnabled()) wave.start() }

    /** What a right passkey does next, held while the circles lift away. */
    private var afterUnlock: (() -> Unit)? = null
    private val finishUnlock = Runnable { finishUnlock() }

    private val countdown = object : Runnable {
        override fun run() {
            val left = lockoutSeconds()
            if (left > 0) {
                feedback.text = lockoutMessage(left)
                postDelayed(this, 1_000)
            } else {
                feedback.text = ""
            }
            render()
        }
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        isFocusable = true
        isFocusableInTouchMode = true
        // The pad takes keys without showing a focus box; the circles are its only feedback.
        defaultFocusHighlightEnabled = false
        repeat(size) {
            val px = context.dp(circleDp)
            circles.addView(View(context), LayoutParams(px, px).apply { if (it < size - 1) marginEnd = context.dp(circleDp / 2 + 2) })
        }
        // Swelling and lifting circles draw past their row, so the layout never moves.
        clipChildren = false
        circles.clipChildren = false
        addView(circles, LayoutParams(-2, context.dp(circleDp)))
        addView(hint.also { it.margins(context, top = 24) })
        addView(feedback.also { it.margins(context, top = 16) })
        render()
    }

    /**
     * [onSubmit] runs on a background thread with the finished code and returns what to do
     * with the result, which then runs on the main thread.
     */
    fun bind(lockoutSeconds: () -> Int, onSubmit: (String) -> (() -> Unit)) {
        this.lockoutSeconds = lockoutSeconds
        this.onSubmit = onSubmit
        open()
    }

    /** Makes OK run [action], even during a lockout. The passkey screen uses it to offer a recovery code. */
    fun onConfirm(action: () -> Unit) {
        onConfirm = action
    }

    /**
     * Starts a fresh entry, as each time the pad is opened. With a [message], the entry was
     * refused (setup codes that didn't match), so the circles shake first.
     */
    fun open(message: String? = null) {
        requestFocus()
        if (message != null) {
            feedback.text = message
            shakeThenClear()
            return
        }
        state.clear()
        holding = false
        resetCircles()
        feedback.text = ""
        removeCallbacks(countdown)
        if (lockoutSeconds() > 0) post(countdown)
        render()
    }

    /**
     * Shows the outcome of a submitted code. On success the circles stay full while the screen moves on. [words] says
     * a wrong or refused code in this screen's terms.
     */
    fun showResult(check: PinCheck, words: (PinCheck) -> String? = ::pinFeedback) {
        when (check) {
            PinCheck.Ok -> return
            is PinCheck.LockedOut -> {
                removeCallbacks(countdown)
                post(countdown)
            }
            else -> feedback.text = words(check)
        }
        shakeThenClear()
    }

    /**
     * Lifts the circles away one after another, then runs [then]. Screens call it when the
     * passkey was right, just before moving on. Keys are ignored until [then] has run.
     */
    fun unlock(then: () -> Unit) {
        finishUnlock()
        afterUnlock = then
        holding = true
        render()
        if (!ValueAnimator.areAnimatorsEnabled() || windowVisibility != VISIBLE) {
            finishUnlock()
            return
        }
        val lift = -context.dp(UNLOCK_LIFT_DP).toFloat()
        for (i in 0 until circles.childCount) {
            circles.getChildAt(i).animate()
                .translationY(lift).alpha(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(PasskeyMotion.unlockDelayMs(i))
                .setDuration(PasskeyMotion.UNLOCK_MS)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
        postDelayed(finishUnlock, PasskeyMotion.unlockMs(circles.childCount))
    }

    /** Runs what a right passkey does next, if it is still waiting. */
    private fun finishUnlock() {
        removeCallbacks(finishUnlock)
        val then = afterUnlock ?: return
        afterUnlock = null
        then()
    }

    /** Puts the circles back in place after the wave or an unlock. */
    private fun resetCircles() {
        for (i in 0 until circles.childCount) {
            circles.getChildAt(i).apply {
                animate().cancel()
                translationY = 0f
                alpha = 1f
                scaleX = 1f
                scaleY = 1f
            }
        }
    }

    /** Ends the wave, letting each circle settle back to its normal size. */
    private fun stopWave() {
        removeCallbacks(startWave)
        if (!wave.isStarted) return
        wave.end()
        for (i in 0 until circles.childCount) {
            circles.getChildAt(i).animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(SETTLE_MILLIS).start()
        }
    }

    /** Turns the circles pink and shakes them side to side, then empties them for the next try. */
    private fun shakeThenClear() {
        wrong = true
        holding = false
        state.clear()
        resetCircles()
        render()
        val d = context.dp(1).toFloat()
        ObjectAnimator.ofFloat(circles, TRANSLATION_X, 0f, -14 * d, 14 * d, -10 * d, 10 * d, -5 * d, 5 * d, 0f).apply {
            duration = SHAKE_MILLIS
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    circles.translationX = 0f
                    wrong = false
                    render()
                }
            })
            start()
        }
    }

    /** Back clears a partial entry first. Returns false when there was nothing to clear. */
    fun handleBack(): Boolean {
        if (checking || wrong || afterUnlock != null) return true
        if (state.length == 0) return false
        state.clear()
        render()
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val arrow = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> Arrow.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> Arrow.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> Arrow.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> Arrow.RIGHT
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (event.repeatCount == 0 && !checking && afterUnlock == null) onConfirm?.invoke()
                return true
            }
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> return true
            else -> return super.onKeyDown(keyCode, event)
        }
        if (event.repeatCount > 0 || checking || wrong || afterUnlock != null || lockoutSeconds() > 0) return true
        holding = false
        val code = state.press(arrow)
        if (code != null) submit(code) else render()
        return true
    }

    private fun submit(code: String) {
        checking = true
        feedback.text = ""
        render()
        // A step with nothing to check finishes before the wave would start, so nothing flickers.
        postDelayed(startWave, WAVE_DELAY_MILLIS)
        worker.execute {
            val started = SystemClock.elapsedRealtime()
            val show = onSubmit(code)
            Log.i(TAG, "Passkey check took ${SystemClock.elapsedRealtime() - started} ms")
            main.post {
                // Keep the circles full; the result decides what comes next (an unlock or a shake).
                checking = false
                holding = true
                stopWave()
                render()
                show()
            }
        }
    }

    /** Leaving the screen skips the rest of an unlock. It is posted because moving on can replace the views being told about this. */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) main.post(finishUnlock)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        (parent as? ViewGroup)?.clipChildren = false
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(countdown)
        removeCallbacks(startWave)
        wave.end()
        main.post(finishUnlock)
        super.onDetachedFromWindow()
    }

    private fun render() {
        val locked = lockoutSeconds() > 0
        hint.text = if (checking) "Checking…" else hintText
        val full = checking || holding || wrong
        val color = if (wrong) R.color.warn else R.color.accent
        for (i in 0 until circles.childCount) {
            circles.getChildAt(i).background = context.rounded(
                colorId = if (full || i < state.length) color else R.color.panel,
                radiusDp = circleDp / 2,
                strokeColorId = if (locked && !wrong) R.color.muted else color,
            )
        }
    }

    private companion object {
        const val CIRCLE_DP = 28
        const val SMALL_CIRCLE_DP = 20
        const val WAVE_DELAY_MILLIS = 60L
        const val SETTLE_MILLIS = 120L
        const val UNLOCK_LIFT_DP = 14
        const val SHAKE_MILLIS = 420L
        const val TAG = "PinPadView"
        val main = Handler(Looper.getMainLooper())

        /** One thread for every pad, so two checks never race on the passkey file. */
        val worker = Executors.newSingleThreadExecutor()
    }
}
