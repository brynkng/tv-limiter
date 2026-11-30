package dev.tvlimiter.ui

import android.os.Bundle
import android.widget.LinearLayout
import dev.tvlimiter.R
import dev.tvlimiter.data.RecoveryRepository
import dev.tvlimiter.domain.RecoveryGuard

/**
 * Makes the parent's recovery codes and shows them once. Only their hashes are saved, so leaving this screen is the
 * last chance to copy them down; making new ones later stops the old ones from working.
 */
class RecoveryCodesActivity : GuardedActivity() {
    private lateinit var content: LinearLayout

    /** The codes made on this visit, shown until the parent leaves. */
    private var codes: List<String>? = null

    /** Set when codes exist and the parent pressed once; the next press replaces them. */
    private var confirmReplace = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = scrollScreen()
    }

    override fun onUnlockedResume() = render()

    override fun onStop() {
        super.onStop()
        // Codes are never shown again once the parent leaves, even by coming back from recents.
        if (codes != null) finish()
    }

    private fun render() {
        content.removeAllViews()
        content.addView(label("Recovery codes", sizeSp = 34f, bold = true))
        val shown = codes
        if (shown != null) {
            content.addView(
                label(
                    "Write these down and keep them where your child can't find them. They won't be shown again. " +
                        "If you forget the parent passkey, press OK on the passkey screen and enter one. Each code works once.",
                    sizeSp = 18f,
                    colorId = R.color.muted,
                ).margins(this, top = 8),
            )
            shown.forEachIndexed { i, code ->
                content.addView(label("${i + 1}.   ${RecoveryGuard.display(code)}", sizeSp = 30f, weight = Weight.MEDIUM).margins(this, top = if (i == 0) 28 else 12))
            }
            val done = tvButton("I wrote them down") { finish() }
            content.addView(done.margins(this, top = 32))
            content.post { done.requestFocus() }
            return
        }
        val left = RecoveryRepository.guard(this).remaining()
        val status = when (left) {
            0 -> "You have no recovery codes. Without one, a forgotten passkey means clearing all of TV Limiter's settings."
            1 -> "1 code is left. Each code lets you choose a new parent passkey or open the settings once."
            else -> "$left codes are left. Each code lets you choose a new parent passkey or open the settings once."
        }
        content.addView(label(status, sizeSp = 18f, colorId = if (left == 0) R.color.warn else R.color.muted).margins(this, top = 8))
        if (left > 0) {
            content.addView(label("Making new codes stops the old ones from working.", sizeSp = 18f, colorId = R.color.muted).margins(this, top = 8))
        }
        val text = when {
            left == 0 -> "Make recovery codes"
            confirmReplace -> "Press again to replace them"
            else -> "Make new codes"
        }
        val button = tvButton(text) {
            if (left > 0 && !confirmReplace) {
                confirmReplace = true
                render()
            } else {
                make()
            }
        }
        content.addView(button.margins(this, top = 28))
        content.post { button.requestFocus() }
    }

    private fun make() {
        confirmReplace = false
        val guard = RecoveryRepository.guard(this)
        // Saving hashes each code, which is slow on a TV, so it runs off the main thread.
        Thread {
            val made = guard.create()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                codes = made
                render()
            }
        }.start()
    }
}
