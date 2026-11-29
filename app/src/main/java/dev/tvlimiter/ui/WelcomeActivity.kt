package dev.tvlimiter.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import dev.tvlimiter.R
import dev.tvlimiter.data.OnboardingRepository
import dev.tvlimiter.data.PinRepository

/**
 * The first screen of a fresh TV, in a build with a TubeGuard address: sign in with TubeGuard, or use TV Limiter
 * on its own. Either way the parent then chooses the passkey. Settings opens this in place of passkey setup, so
 * this screen hands passkey setup's result back to Settings.
 */
class WelcomeActivity : TrackedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only a TV with no passkey is welcomed. Anything else would be a way around the passkey.
        if (PinRepository.guard(this).let { it.hasPin() || it.isDamaged() }) return finish()
        show()
    }

    private fun show() {
        val content = column(Gravity.CENTER_HORIZONTAL).apply { setPadding(dp(64), 0, dp(64), 0) }
        content.addView(label("Welcome to TV Limiter", sizeSp = 34f, bold = true).apply { gravity = Gravity.CENTER }.fullWidth(this))
        content.addView(
            label(
                "Sign in with TubeGuard to change limits from your phone and see what your children watch on YouTube. " +
                    "Or use TV Limiter on its own: nothing leaves this TV.",
                sizeSp = 18f,
                colorId = R.color.muted,
            ).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(dp(720), -2).apply { topMargin = dp(16) },
        )
        val buttons = row()
        val signIn = tvButton("Sign in with TubeGuard") {
            @Suppress("DEPRECATION")
            startActivityForResult(TubeGuardActivity.fromWelcome(this), REQUEST_SIGN_IN)
        }
        buttons.addView(signIn.margins(this, end = 16))
        buttons.addView(tvButton("Use without an account") { chosen() })
        content.addView(buttons.margins(this, top = 32))
        setContentView(
            FrameLayout(this).apply {
                setBackgroundColor(color(R.color.bg))
                addView(content, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
            },
        )
        signIn.requestFocus()
    }

    /** A choice is made: the welcome screen won't show again, and the parent chooses the passkey next. */
    private fun chosen() {
        OnboardingRepository.get(this).markWelcomeSeen()
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(this, PinSetupActivity::class.java), REQUEST_PASSKEY)
    }

    @Deprecated("Framework activity result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        when (requestCode) {
            // Signed in: on to the passkey. Back from sign-in leaves the parent here to choose again.
            REQUEST_SIGN_IN -> if (resultCode == RESULT_OK) chosen()
            // Passkey set: Settings opens unlocked. Back from passkey setup leaves the parent here.
            REQUEST_PASSKEY -> if (resultCode == RESULT_OK) {
                setResult(RESULT_OK)
                finish()
            }
            else -> {
                @Suppress("DEPRECATION")
                super.onActivityResult(requestCode, resultCode, data)
            }
        }
    }

    private companion object {
        const val REQUEST_SIGN_IN = 51
        const val REQUEST_PASSKEY = 52
    }
}
