package dev.tvlimiter.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import dev.tvlimiter.R
import dev.tvlimiter.data.RecoveryRepository
import dev.tvlimiter.domain.PinCheck
import dev.tvlimiter.domain.RecoveryGuard

/**
 * Takes a recovery code for a forgotten parent passkey, opened by pressing OK on the passkey screen. A right code is
 * used up, then the parent chooses a new passkey or goes straight into the settings.
 */
class RecoveryActivity : TrackedActivity() {
    private lateinit var pad: PinPadView
    private var accepted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val guard = RecoveryRepository.guard(this)
        pad = PinPadView(this, RecoveryGuard.LENGTH)
        pad.bind(lockoutSeconds = guard::lockoutSecondsLeft) { code ->
            val check = guard.check(code)
            val left = guard.remaining()
            val show = {
                if (check == PinCheck.Ok) pad.unlock { showChoices(left) } else pad.showResult(check, ::recoveryFeedback)
            }
            show
        }
        setContentView(pinScreen("Enter a recovery code", pad, note = "Use one of the codes you wrote down. Each code works once."))
    }

    private fun showChoices(left: Int) {
        accepted = true
        val content = column(Gravity.CENTER_HORIZONTAL).apply {
            setPadding(dp(64), 0, dp(64), 0)
            // A focused button grows past the row, so nothing between it and the screen may clip it.
            clipChildren = false
        }
        content.addView(label("Code accepted", sizeSp = 34f, bold = true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2))
        val used = when (left) {
            0 -> "That was your last code. Make new ones under Recovery codes in the settings."
            1 -> "That code is used up. 1 code is left."
            else -> "That code is used up. $left codes are left."
        }
        content.addView(
            label(used, sizeSp = 18f, colorId = if (left == 0) R.color.warn else R.color.muted).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) },
        )
        val buttons = row().apply {
            gravity = Gravity.CENTER
            clipChildren = false
        }
        val newPasskey = tvButton("Choose a new passkey") {
            @Suppress("DEPRECATION")
            startActivityForResult(PinSetupActivity.resetIntent(this), REQUEST_NEW_PASSKEY)
        }
        buttons.addView(newPasskey.margins(this, end = 12))
        buttons.addView(
            tvButton("Open settings") {
                SettingsUnlock.shared.unlock()
                setResult(RESULT_OK)
                finishIntoSkeleton(Skeleton.LIST)
            },
        )
        content.addView(buttons.margins(this, top = 36))
        setContentView(
            FrameLayout(this).apply {
                setBackgroundColor(color(R.color.bg))
                clipChildren = false
                addView(content, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
            },
        )
        newPasskey.post { newPasskey.requestFocus() }
    }

    @Deprecated("Framework activity result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQUEST_NEW_PASSKEY) {
            @Suppress("DEPRECATION")
            super.onActivityResult(requestCode, resultCode, data)
            return
        }
        // Passkey setup already unlocked the settings. Backing out of it returns to the two choices.
        if (resultCode == RESULT_OK) {
            setResult(RESULT_OK)
            finish()
        }
    }

    @Deprecated("Back clears a partial entry before leaving")
    override fun onBackPressed() {
        if (!accepted && pad.handleBack()) return
        setResult(RESULT_CANCELED)
        finish()
    }

    companion object {
        private const val REQUEST_NEW_PASSKEY = 43

        fun intent(context: Context): Intent = Intent(context, RecoveryActivity::class.java)
    }
}

/** The line under the circles after a wrong recovery code. */
internal fun recoveryFeedback(check: PinCheck): String? = when (check) {
    is PinCheck.Wrong -> if (check.triesLeft == 1) "Wrong code, 1 try left" else "Wrong code, ${check.triesLeft} tries left"
    PinCheck.NoPin -> "There are no recovery codes left"
    else -> pinFeedback(check)
}
