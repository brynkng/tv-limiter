package dev.tvlimiter.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import dev.tvlimiter.data.PinRepository
import dev.tvlimiter.domain.PinCheck
import dev.tvlimiter.domain.TvSettingsLock

/**
 * Covers the TV's own Settings app until a parent enters the passkey. The right passkey goes back to Settings;
 * Back goes home, never to Settings.
 */
class TvSettingsLockActivity : Activity() {
    private lateinit var pad: PinPadView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val guard = PinRepository.guard(this)
        pad = PinPadView(this)
        pad.bind(lockoutSeconds = guard::lockoutSecondsLeft) { pin ->
            val check = guard.check(pin)
            val show = {
                if (check == PinCheck.Ok) {
                    pad.unlock {
                        // A passkey still being checked when this screen left must not unlock Settings behind it.
                        if (visible) {
                            TvSettingsLock.shared.unlock(System.currentTimeMillis())
                            finish()
                        }
                    }
                } else {
                    pad.showResult(check)
                }
            }
            show
        }
        setContentView(pinScreen("TV settings are locked", pad, note = "Enter the parent passkey to open the TV's settings."))
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onStop() {
        super.onStop()
        visible = false
        // Pressing Home leaves this screen behind; opening Settings again brings it back.
        if (!isChangingConfigurations) finish()
    }

    @Deprecated("Back clears a partial entry, then goes home instead of to Settings")
    override fun onBackPressed() {
        if (pad.handleBack()) return
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        /** Whether this screen is up now; read by the tracking service thread. */
        @Volatile var visible = false
            private set

        fun intent(context: Context): Intent =
            Intent(context, TvSettingsLockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
