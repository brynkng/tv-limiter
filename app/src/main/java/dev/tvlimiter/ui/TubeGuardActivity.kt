package dev.tvlimiter.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import dev.tvlimiter.R
import dev.tvlimiter.data.ConsentRepository
import dev.tvlimiter.data.PinRepository
import dev.tvlimiter.domain.MonitoringConsent
import dev.tvlimiter.domain.TokenResult
import dev.tvlimiter.service.TrackingService
import dev.tvlimiter.service.TubeGuard

/**
 * "Sign in with TubeGuard": a QR code and a short code the parent opens on their phone, where they sign in and
 * approve this TV. The screen asks TubeGuard every few seconds, only while it is on screen, and connects on its
 * own once a parent approves. Behind the passkey like the other settings screens, except when the first-run
 * welcome screen opens it on a TV that has no passkey yet.
 *
 * Before any code is asked for, a TV that hasn't agreed to the current monitoring disclosure shows it, with
 * Agree and Not now, as Google Play asks of monitoring apps.
 */
class TubeGuardActivity : GuardedActivity() {
    private lateinit var model: SignInViewModel
    private val main = Handler(Looper.getMainLooper())
    private var resumed = false
    private var shown: SignInViewModel.Status? = null
    private var fromWelcome = false

    private val ticker = object : Runnable {
        override fun run() {
            if (!resumed) return
            step()
            main.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = SignInViewModel(consentNeeded = ConsentRepository.get(this).needed())
        if (!TubeGuard.enabled) return finish()
        fromWelcome = intent.getBooleanExtra(EXTRA_FROM_WELCOME, false)
    }

    /** From the welcome screen, a TV with no passkey yet signs in first. Anywhere else, or once a passkey exists, it asks for it. */
    override fun needsUnlock(): Boolean =
        !fromWelcome || PinRepository.guard(this).let { it.hasPin() || it.isDamaged() }

    override fun onUnlockedResume() {
        resumed = true
        render()
        main.removeCallbacks(ticker)
        main.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        // No polling while the screen is away. Coming back picks up where it left off, or gets a new code.
        resumed = false
        main.removeCallbacks(ticker)
    }

    private fun step() {
        val app = applicationContext
        when (val next = model.tick(SystemClock.elapsedRealtime())) {
            SignInViewModel.Step.Wait -> Unit
            SignInViewModel.Step.Start -> TubeGuard.screenWorker.execute {
                val result = TubeGuard.startSignIn(app, SystemClock.elapsedRealtime())
                main.post {
                    if (isDestroyed) return@post
                    model.started(result, SystemClock.elapsedRealtime())
                    render()
                }
            }
            is SignInViewModel.Step.Poll -> TubeGuard.screenWorker.execute {
                val result = TubeGuard.pollSignIn(next.deviceCode)
                // Saved here, before the screen hears about it, so a screen closed meanwhile still leaves the TV signed in.
                if (result is TokenResult.Paired) TubeGuard.connected(app, result.paired)
                main.post {
                    if (isDestroyed) return@post
                    model.polled(next.deviceCode, result, SystemClock.elapsedRealtime())
                    render()
                }
            }
        }
        render()
    }

    /** Rebuilds the screen only when what it shows changed, so the QR code isn't redrawn every second. */
    private fun render() {
        val status = model.status
        if (status == shown) return
        shown = status
        when (status) {
            SignInViewModel.Status.NeedsConsent -> showConsent()
            SignInViewModel.Status.Starting -> showMessage("Getting a code…", null)
            is SignInViewModel.Status.ShowingCode -> showCode(status)
            is SignInViewModel.Status.Connected -> showConnected(status)
            SignInViewModel.Status.Denied -> showMessage(SignInViewModel.Status.Denied.MESSAGE, "Sign in")
            SignInViewModel.Status.NeedsNewCode ->
                showMessage("The code ran out before anyone signed in. Get a new code to try again.", "Get a new code")
            is SignInViewModel.Status.Problem -> showMessage(status.message, "Try again")
        }
    }

    /** The prominent disclosure: what TubeGuard will receive, before anything is sent. */
    private fun showConsent() {
        val content = column(Gravity.CENTER_HORIZONTAL).apply {
            setPadding(dp(64), dp(32), dp(64), dp(32))
            clipChildren = false
        }
        setContentView(
            ScrollView(this).apply {
                setBackgroundColor(color(R.color.bg))
                isFillViewport = true
                clipChildren = false
                addView(
                    FrameLayout(this@TubeGuardActivity).apply { addView(content, FrameLayout.LayoutParams(dp(860), -2, Gravity.CENTER)) },
                    FrameLayout.LayoutParams(-1, -2),
                )
            },
        )
        content.addView(label(MonitoringConsent.TITLE, sizeSp = 30f, bold = true).apply { gravity = Gravity.CENTER }.fullWidth(this))
        content.addView(label(MonitoringConsent.INTRO, sizeSp = 17f).fullWidth(this, top = 16))
        content.addView(label("TubeGuard will receive:", sizeSp = 17f, weight = Weight.MEDIUM).fullWidth(this, top = 16))
        MonitoringConsent.SENT.forEach { line ->
            content.addView(label("•  $line", sizeSp = 15f, colorId = R.color.muted).fullWidth(this, top = 6))
        }
        content.addView(label(MonitoringConsent.NOT_SENT, sizeSp = 15f, colorId = R.color.muted).fullWidth(this, top = 14))
        content.addView(label(MonitoringConsent.CHANGE_YOUR_MIND, sizeSp = 15f, colorId = R.color.muted).fullWidth(this, top = 10))
        val buttons = row()
        val agree = tvButton(MonitoringConsent.AGREE) {
            ConsentRepository.get(this).agree(System.currentTimeMillis())
            model.agreed()
            step()
        }
        buttons.addView(agree.margins(this, end = 16))
        // Not now sends nothing: back to where the parent came from, which on the welcome screen means choosing again.
        buttons.addView(tvButton(MonitoringConsent.NOT_NOW) { finish() })
        content.addView(buttons.margins(this, top = 24))
        agree.requestFocus()
    }

    private fun screen(): LinearLayout {
        val root = FrameLayout(this).apply { setBackgroundColor(color(R.color.bg)) }
        setContentView(root)
        val content = column(Gravity.CENTER_HORIZONTAL).apply { setPadding(dp(64), 0, dp(64), 0) }
        root.addView(content, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        content.addView(label("Sign in with TubeGuard", sizeSp = 30f, bold = true).apply { gravity = Gravity.CENTER }.fullWidth(this))
        return content
    }

    /** Getting a code, or what went wrong with a button to start again ([action] is null while there is nothing to press). */
    private fun showMessage(text: String, action: String?) {
        val content = screen()
        val warn = action != null
        content.addView(
            label(text, sizeSp = 18f, colorId = if (warn) R.color.warn else R.color.muted).apply { gravity = Gravity.CENTER }
                .fullWidth(this, top = 16),
        )
        val buttons = row()
        val first = action?.let {
            tvButton(it) {
                model.tryAgain()
                step()
            }
        }
        first?.let { buttons.addView(it.margins(this, end = 16)) }
        val cancel = tvButton("Cancel") { finish() }
        buttons.addView(cancel)
        content.addView(buttons.margins(this, top = 28))
        (first ?: cancel).requestFocus()
    }

    private fun showCode(status: SignInViewModel.Status.ShowingCode) {
        val content = screen()
        val body = row().apply { gravity = Gravity.CENTER }
        val size = Qr.outerSize(this)
        body.addView(Qr.view(this, status.uriComplete), LinearLayout.LayoutParams(size, size).apply { marginEnd = dp(48) })

        val steps = column()
        steps.addView(label("Scan the code with your phone's camera.", sizeSp = 20f))
        steps.addView(label("No camera? On any phone or computer, go to", sizeSp = 16f, colorId = R.color.muted).margins(this, top = 20))
        steps.addView(label(status.uri.removePrefix("https://").removePrefix("http://"), sizeSp = 20f, weight = Weight.MEDIUM).margins(this, top = 4))
        steps.addView(label("and enter this code:", sizeSp = 16f, colorId = R.color.muted).margins(this, top = 12))
        steps.addView(label(status.code, sizeSp = 40f, bold = true).apply { letterSpacing = 0.08f }.margins(this, top = 4))
        body.addView(steps)
        content.addView(body.margins(this, top = 24))

        // The picture the parent taps on their phone, so they can only connect a TV they can see.
        // Local copies: core's properties can't be smart cast from this module.
        val matchEmoji = status.matchEmoji
        val matchName = status.matchName
        if (matchEmoji != null && matchName != null) {
            val match = row().apply { gravity = Gravity.CENTER_VERTICAL }
            match.addView(label(matchEmoji, sizeSp = 56f))
            match.addView(
                label("On your phone, tap the ${matchName.lowercase()}.", sizeSp = 22f, weight = Weight.MEDIUM).apply { setPadding(dp(20), 0, 0, 0) },
            )
            content.addView(match.margins(this, top = 20))
        }

        val waiting = status.notice ?: "Waiting for you to finish on your phone."
        content.addView(
            label(waiting, sizeSp = 16f, colorId = if (status.notice != null) R.color.warn else R.color.muted).apply { gravity = Gravity.CENTER }
                .fullWidth(this, top = 24),
        )
        val cancel = tvButton("Cancel") { finish() }
        content.addView(cancel.margins(this, top = 20))
        cancel.requestFocus()
    }

    private fun showConnected(status: SignInViewModel.Status.Connected) {
        main.removeCallbacks(ticker)
        val root = FrameLayout(this).apply { setBackgroundColor(color(R.color.bg)) }
        setContentView(root)
        val content = column(Gravity.CENTER_HORIZONTAL).apply { setPadding(dp(64), 0, dp(64), 0) }
        content.addView(label("Signed in to TubeGuard", sizeSp = 34f, bold = true).apply { gravity = Gravity.CENTER }.fullWidth(this))
        content.addView(
            label("This TV is now connected to ${SignInViewModel.names(status.children)}.", sizeSp = 22f).apply { gravity = Gravity.CENTER }
                .margins(this, top = 16),
        )
        val access = if (PermissionStatus.hasNotificationAccess(this)) {
            ""
        } else {
            " One more step: on the main screen, allow notification access so TV Limiter can see what is playing."
        }
        val next = if (fromWelcome) " Next, choose the parent passkey that keeps children out of these settings." else ""
        content.addView(
            label(
                "Each YouTube video watched here is now reported to your family's TubeGuard parent app. Nothing is reported while parent mode is on.$access$next",
                sizeSp = 16f,
                colorId = R.color.muted,
            ).apply { gravity = Gravity.CENTER }.margins(this, top = 12),
        )
        askToShowNotice()
        val done = tvButton(if (fromWelcome) "Next" else "Done") {
            setResult(RESULT_OK)
            finish()
        }
        content.addView(done.margins(this, top = 28))
        root.addView(content, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        done.requestFocus()
    }

    /** Android 13 and newer needs this before the "monitored by TubeGuard" notice shows. */
    private fun askToShowNotice() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTICE)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTICE) TrackingService.refreshNotice(this)
    }

    @Deprecated("Back after signing in counts as Next or Done")
    override fun onBackPressed() {
        // Signed in already: back counts as pressing Next or Done, so the welcome screen moves on.
        if (model.status is SignInViewModel.Status.Connected) setResult(RESULT_OK)
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    companion object {
        private const val REQUEST_NOTICE = 43
        private const val TICK_MS = 1_000L
        private const val EXTRA_FROM_WELCOME = "from_welcome"

        fun fromWelcome(context: Context): Intent =
            Intent(context, TubeGuardActivity::class.java).putExtra(EXTRA_FROM_WELCOME, true)
    }
}
