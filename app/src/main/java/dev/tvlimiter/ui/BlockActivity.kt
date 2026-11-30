package dev.tvlimiter.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.tvlimiter.R
import dev.tvlimiter.data.BedtimeRepository
import dev.tvlimiter.data.InstalledApps
import dev.tvlimiter.data.LimitsRepository
import dev.tvlimiter.data.PinRepository
import dev.tvlimiter.data.UsageRepository
import dev.tvlimiter.domain.FinishShowAsk
import dev.tvlimiter.domain.FinishShowOffer
import dev.tvlimiter.domain.GrantChoice
import dev.tvlimiter.domain.ParentMode
import dev.tvlimiter.domain.PinCheck
import dev.tvlimiter.domain.Profiles
import dev.tvlimiter.domain.ShowEnding
import dev.tvlimiter.domain.TimeUp
import dev.tvlimiter.service.TubeGuard

/**
 * Covers an app whose time ran out, or any app at bedtime. The viewer can only go home or hand the remote to the
 * parent for the passkey. When the time cap cut off a show with time left, and the TV is signed in to TubeGuard, they
 * can also ask a parent to let it finish. Leaving this screen never resumes the blocked app, except when a parent
 * says yes to that ask.
 */
class BlockActivity : Activity() {
    private lateinit var model: BlockViewModel
    private lateinit var blockedPackage: String
    private lateinit var profileId: String
    private lateinit var headline: TextView
    private lateinit var subline: TextView
    private lateinit var choosePanel: LinearLayout
    private lateinit var pad: PinPadView
    private lateinit var grantPanel: LinearLayout
    private lateinit var grantTitle: TextView
    private lateinit var grantChoices: LinearLayout
    private lateinit var homeButton: View
    private lateinit var finishButton: View
    private lateinit var askStatus: TextView
    private val main = Handler(Looper.getMainLooper())
    private var gone = false

    /** Asks TubeGuard for a parent's answer every few seconds while the ask to finish the show is waiting. */
    private val poll = object : Runnable {
        override fun run() {
            if (gone) return
            val id = if (::model.isInitialized) model.pollingRequestId else null
            if (id != null) {
                TubeGuard.screenWorker.execute {
                    val fetched = TubeGuard.finishShowStatus(applicationContext, id)
                    main.post {
                        if (gone) return@post
                        model.pollResult(id, fetched)
                        render()
                    }
                }
            }
            main.postDelayed(this, POLL_EVERY_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildViews()
        start(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The service may ask again for the same app before this screen is up; keep any PIN entry in progress.
        if (::blockedPackage.isInitialized && intent.getStringExtra(EXTRA_PACKAGE) == blockedPackage && profileOf(intent) == profileId) return
        start(intent)
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onDestroy() {
        gone = true
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        visible = false
        // Pressing Home leaves the app behind; the next attempt to open it blocks again.
        if (!isChangingConfigurations) finish()
    }

    @Deprecated("Back is handled here to keep the blocked app from resuming")
    override fun onBackPressed() {
        when (model.step) {
            BlockStep.PIN -> if (!pad.handleBack()) {
                model.cancelPin()
                render()
            }
            else -> goHome()
        }
    }

    private fun start(intent: Intent) {
        blockedPackage = intent.getStringExtra(EXTRA_PACKAGE) ?: return finish()
        // Limits, usage and any time added all belong to whoever is watching.
        profileId = profileOf(intent)
        val usage = UsageRepository.get(this, profileId)
        val limits = LimitsRepository.get(this, profileId)
        val bedtime = BedtimeRepository.get(this, profileId)
        model = BlockViewModel(
            blockedPackage = blockedPackage,
            limits = limits::all,
            usage = usage::today,
            weekday = usage::weekday,
            recordGrant = usage::grant,
            guard = PinRepository.guard(this),
            appLabel = { InstalledApps.label(packageManager, it) },
            startParentMode = ParentMode.shared::start,
            bedtime = bedtime::locking,
            stayOn = bedtime::stayOn,
            finishShowOffer = { limit, night ->
                // The same run key the tracking service used when the cap cut the show off.
                val key = TimeUp.runKey(profileId, night, bedtime.staysOnUntil(), limit, usage.today())
                key?.let { ShowEnding.shared.unfinished(it) }?.takeIf { it.packageName == blockedPackage }?.let {
                    FinishShowOffer(it.key, it.packageName, it.title, it.askMinutes)
                }
            },
            connected = { TubeGuard.isConnected(applicationContext) },
            extend = { offer, minutes ->
                ShowEnding.shared.extend(offer.runKey, offer.packageName, offer.title, minutes, SystemClock.elapsedRealtime())
            },
            ask = FinishShowAsk.shared,
        )
        main.removeCallbacks(poll)
        main.postDelayed(poll, FIRST_POLL_MS)
        render()
    }

    private fun render() {
        if (model.step == BlockStep.DONE) return relaunch()
        headline.text = model.headline
        choosePanel.visibility = if (model.step == BlockStep.CHOOSE) View.VISIBLE else View.GONE
        pad.visibility = if (model.step == BlockStep.PIN) View.VISIBLE else View.GONE
        grantPanel.visibility = if (model.step == BlockStep.GRANT) View.VISIBLE else View.GONE
        finishButton.visibility = if (model.canAskToFinish) View.VISIBLE else View.GONE
        (finishButton as? TextView)?.text = model.askToFinishLabel
        val status = if (model.step == BlockStep.CHOOSE) model.notice ?: model.askStatus else null
        askStatus.text = status.orEmpty()
        askStatus.visibility = if (status == null) View.GONE else View.VISIBLE
        when (model.step) {
            BlockStep.CHOOSE -> {
                subline.text = model.bedtimeEnds?.let { "$it If you need more time, ask a parent." }
                    ?: "Time for something else. If you need more, ask a parent."
                homeButton.requestFocus()
            }
            BlockStep.PIN -> subline.text = "Parent: enter your passkey."
            BlockStep.GRANT -> {
                subline.text = if (model.isBedtime) "Bedtime starts again when this time is up." else "Extra time is for today only."
                grantTitle.text = if (model.isBedtime) "Let the TV stay on" else "Add time to ${model.limitName}"
                GrantChoice.entries.forEachIndexed { index, choice ->
                    (grantChoices.getChildAt(index) as? TextView)?.text = grantLabel(choice, model.isBedtime)
                }
                grantChoices.getChildAt(0)?.requestFocus()
            }
            BlockStep.DONE -> Unit
        }
    }

    private fun buildViews() {
        headline = label("", sizeSp = 42f, bold = true).apply { gravity = Gravity.CENTER }
        subline = label("", sizeSp = 20f, colorId = R.color.muted).apply { gravity = Gravity.CENTER }
        // An empty pink bar: the same bar the parent sees on the home screen, run out.
        val spent = TimeBar(this).apply { exhausted = true }

        choosePanel = row().apply { gravity = Gravity.CENTER }
        homeButton = tvButton("Go home") { goHome() }
        choosePanel.addView(homeButton.margins(this, end = 20))
        choosePanel.addView(
            tvButton("Ask a parent") {
                model.requestPin()
                render()
                pad.open()
            },
        )

        finishButton = tvButton("") { askToFinish() }
        askStatus = label("", sizeSp = 20f, colorId = R.color.muted).apply { gravity = Gravity.CENTER }

        pad = PinPadView(this)
        pad.bind(lockoutSeconds = { PinRepository.guard(this).lockoutSecondsLeft() }) { pin ->
            val check = model.checkPin(pin)
            val show = {
                model.applyCheck(check)
                if (check == PinCheck.Ok) pad.unlock { render() } else pad.showResult(check)
            }
            show
        }

        grantTitle = label("", sizeSp = 24f, weight = Weight.MEDIUM).apply { gravity = Gravity.CENTER }
        val choices = row().apply {
            gravity = Gravity.CENTER
            clipChildren = false
        }
        grantChoices = choices
        GrantChoice.entries.forEach { choice ->
            choices.addView(
                tvButton(choice.label) {
                    model.grant(choice)
                    render()
                }.margins(this, end = 16),
            )
        }
        // On its own line: it isn't more time for this limit but no limits at all until the TV sleeps.
        val parentMode = tvButton("Parent mode until the TV sleeps") {
            model.parentMode()
            render()
        }
        grantPanel = column(Gravity.CENTER_HORIZONTAL).apply {
            clipChildren = false
            addView(grantTitle)
            addView(choices.also { it.margins(this@BlockActivity, top = 20) })
            addView(parentMode.margins(this@BlockActivity, top = 16))
        }

        val content = column(Gravity.CENTER_HORIZONTAL).apply {
            setPadding(dp(64), dp(48), dp(64), dp(48))
            clipChildren = false
            addView(headline, LinearLayout.LayoutParams(-1, -2))
            addView(spent, LinearLayout.LayoutParams(dp(420), dp(12)).apply { topMargin = dp(28) })
            addView(subline, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(28) })
            addView(choosePanel.also { it.margins(this@BlockActivity, top = 44) })
            addView(finishButton.also { it.margins(this@BlockActivity, top = 16) })
            addView(askStatus, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
            addView(pad.also { it.margins(this@BlockActivity, top = 44) })
            addView(grantPanel.also { it.margins(this@BlockActivity, top = 44) })
            addMonitoredBanner(this, topDp = 36)
        }
        setContentView(
            FrameLayout(this).apply {
                setBackgroundColor(color(R.color.bg))
                clipChildren = false
                addView(content, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
            },
        )
    }

    /** At bedtime the last choice keeps the TV on for the whole night rather than the whole day. */
    private fun grantLabel(choice: GrantChoice, bedtime: Boolean): String =
        if (bedtime && choice == GrantChoice.REST_OF_DAY) "Rest of tonight" else choice.label

    /** Sends the ask to finish the show off the main thread, then shows how it went. */
    private fun askToFinish() {
        val offer = model.askToFinish() ?: return render()
        render()
        TubeGuard.screenWorker.execute {
            val result = TubeGuard.askFinishShow(applicationContext, profileId, offer.minutes, offer.title.orEmpty(), InstalledApps.label(packageManager, blockedPackage))
            main.post {
                if (gone) return@post
                model.askResult(result)
                render()
            }
        }
    }

    private fun relaunch() {
        val launch = packageManager.getLeanbackLaunchIntentForPackage(blockedPackage)
            ?: packageManager.getLaunchIntentForPackage(blockedPackage)
        if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else goHome()
        finish()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        private const val EXTRA_PACKAGE = "package"
        private const val EXTRA_PROFILE = "profile"
        private const val FIRST_POLL_MS = 1_500L
        private const val POLL_EVERY_MS = 5_000L

        /** Whether the block screen is on screen now; read by the tracking service thread. */
        @Volatile var visible = false
            private set

        fun intent(context: Context, packageName: String, profileId: String = Profiles.DEFAULT_ID): Intent =
            Intent(context, BlockActivity::class.java)
                .putExtra(EXTRA_PACKAGE, packageName)
                .putExtra(EXTRA_PROFILE, profileId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)

        private fun profileOf(intent: Intent): String = intent.getStringExtra(EXTRA_PROFILE) ?: Profiles.DEFAULT_ID
    }
}
