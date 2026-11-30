package dev.tvlimiter.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import dev.tvlimiter.BuildConfig
import dev.tvlimiter.R
import dev.tvlimiter.domain.ParentMode
import dev.tvlimiter.data.BedtimeRepository
import dev.tvlimiter.data.LimitsRepository
import dev.tvlimiter.data.OnboardingRepository
import dev.tvlimiter.data.OptionsRepository
import dev.tvlimiter.data.PinRepository
import dev.tvlimiter.data.ProfilesRepository
import dev.tvlimiter.data.RecoveryRepository
import dev.tvlimiter.data.SettingsSyncRepository
import dev.tvlimiter.data.TubeGuardLinkRepository
import dev.tvlimiter.data.UsageRepository
import dev.tvlimiter.domain.BedtimeSchedule
import dev.tvlimiter.domain.FirstRun
import dev.tvlimiter.domain.FirstStep
import dev.tvlimiter.domain.Limit
import dev.tvlimiter.domain.LinkStatus
import dev.tvlimiter.domain.Profile
import dev.tvlimiter.domain.Profiles
import dev.tvlimiter.domain.ShowEnding
import dev.tvlimiter.domain.TimeUpWords
import dev.tvlimiter.domain.NotificationAccessGuide
import dev.tvlimiter.domain.TvSettingsLock
import dev.tvlimiter.service.MediaPeek
import dev.tvlimiter.service.TrackingService
import dev.tvlimiter.service.TubeGuard
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * The owner's home screen: every limit with today's time left, a way to add app limits, the
 * profiles, and anything that needs fixing. In profiles mode it shows one child's limits at a time.
 * Settings a parent rarely changes sit in an Advanced group, closed until the parent opens it.
 */
class SettingsActivity : GuardedActivity() {
    private lateinit var content: LinearLayout
    private var confirmSignOut = false

    /** Whether the Advanced group is open. It starts closed each time this screen opens. */
    private var advancedOpen = false

    /** When a new parent passkey came from the TubeGuard app. Shown on this visit only, after the parent unlocked. */
    private var passkeyNoticeAtMs: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TrackingService.start(this)
        // When the TV asks who is watching, the TV Limiter icon opens that picker, which has its own way here.
        val profiles = ProfilesRepository.get(this).profiles()
        if (Profiles.needsPicker(profiles) { PinRepository.guard(this, it).hasPin() } && !intent.getBooleanExtra(EXTRA_FROM_PICKER, false)) {
            startActivity(WhoActivity.intent(this))
            finish()
            return
        }
        content = scrollScreen()
    }

    override fun unlockIntent(): Intent {
        val guard = PinRepository.guard(this)
        // A TV already signed in (an older build paired it) has nothing to welcome it to.
        val welcomeSeen = OnboardingRepository.get(this).welcomeSeen() || TubeGuard.isConnected(this)
        return when (FirstRun.next(guard.hasPin(), guard.isDamaged(), TubeGuard.enabled, welcomeSeen)) {
            FirstStep.WELCOME -> Intent(this, WelcomeActivity::class.java)
            FirstStep.PASSKEY_SETUP -> Intent(this, PinSetupActivity::class.java)
            // A damaged passkey file goes to the passkey gate, which explains it, never to setup.
            FirstStep.PASSKEY_GATE -> super.unlockIntent()
        }
    }

    override fun onStop() {
        super.onStop()
        // A parent leaving Settings may have changed a limit or a profile here. Send it now rather than in 2 minutes.
        TubeGuard.syncSettings(this)
    }

    override fun onUnlockedResume() {
        confirmSignOut = false
        SettingsSyncRepository.get(this).takePasskeyNotice()?.let { passkeyNoticeAtMs = it }
        render()
    }

    /** Rebuilds the screen. [focusTag] names the view to focus afterwards, so a button press doesn't lose its place. */
    private fun render(focusTag: String? = null) {
        content.removeAllViews()
        val profiles = ProfilesRepository.get(this).current()
        val several = profiles.profiles.size > 1
        val shown = profiles.find(shownProfileId ?: "") ?: profiles.profiles.first()
        val profileId = shown.id
        val header = row()
        header.addView(label(getString(R.string.app_name), sizeSp = 34f, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(label(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d")), sizeSp = 18f, colorId = R.color.muted))
        content.addView(header.fullWidth(this))
        val whose = if (several) shown.possessive else "Your child's"
        content.addView(label("$whose screen time today", sizeSp = 18f, colorId = R.color.muted).margins(this, top = 2))
        addMonitoredBanner(content, topDp = 12)
        if (several) profileChooser(profiles.profiles, shown)

        val usageRepo = UsageRepository.get(this, profileId)
        val usage = usageRepo.today()
        val day = usageRepo.weekday()
        val limits = LimitsRepository.get(this, profileId).all().sortedBy { !it.isWholeTv }
        var first: View? = null
        limits.forEachIndexed { index, limit ->
            val row = limitRow(limit, LimitSummary.of(limit, usage, day), profileId)
            content.addView(row.fullWidth(this, top = if (index == 0) 28 else 12))
            if (first == null) first = row
        }
        content.addView(bedtimeRow(profileId).fullWidth(this, top = 12))
        val buttons = row().apply { clipChildren = false }
        buttons.addView(tvButton("Add an app") { startActivity(Intent(this, AppPickerActivity::class.java).withProfile(profileId)) }.margins(this, end = 12))
        buttons.addView(tvButton("See screen time history") { startActivity(Intent(this, ReportActivity::class.java).withProfile(profileId)) })
        content.addView(buttons.margins(this, top = 24))
        timeUpSection()
        parentModeRow()
        profilesSection(profiles.profiles)
        tubeGuardSection()
        permissions()
        notificationAccess()
        advancedSection(several)
        // After layout, so the scroll view can bring a view far down the screen into sight instead of jumping to the top.
        val target = focusTag?.let { content.findViewWithTag<View>(it) } ?: first
        content.post { target?.requestFocus() }
    }

    /** One button per child; the limits below are for the one with the check mark. */
    private fun profileChooser(profiles: List<Profile>, shown: Profile) {
        val line = row().apply { clipChildren = false }
        line.addView(label("Limits for", sizeSp = 18f, colorId = R.color.muted).margins(this, end = 16))
        profiles.forEach { profile ->
            val text = if (profile.id == shown.id) "✓ ${profile.name}" else profile.name
            val button = tvButton(text) {
                shownProfileId = profile.id
                render(focusTag = "show:${profile.id}")
            }.apply { tag = "show:${profile.id}" }
            line.addView(button.margins(this, end = 12))
        }
        content.addView(line.margins(this, top = 20))
    }

    private fun limitRow(limit: Limit, summary: LimitSummary, profileId: String): View {
        val row = focusRow { openEditor(limit.id, profileId) }
        row.addView(label(limitName(limit), sizeSp = 22f, weight = Weight.MEDIUM), LinearLayout.LayoutParams(dp(240), -2))
        val bar = TimeBar(this).apply {
            fraction = summary.fraction
            exhausted = summary.exhausted
        }
        row.addView(bar, LinearLayout.LayoutParams(0, dp(12), 1f).apply { marginEnd = dp(28) })
        val status = column(Gravity.END)
        status.addView(
            label(summary.status, sizeSp = 18f, colorId = if (summary.exhausted) R.color.warn else R.color.text).apply { gravity = Gravity.END },
        )
        summary.added?.let {
            status.addView(label("Added $it", sizeSp = 15f, colorId = R.color.muted).apply { gravity = Gravity.END })
        }
        row.addView(status, LinearLayout.LayoutParams(dp(300), -2))
        return row
    }

    /** Bedtime sits with the limits, since it locks the TV the same way. */
    private fun bedtimeRow(profileId: String): View {
        val repo = BedtimeRepository.get(this, profileId)
        val status = BedtimeSchedule.status(repo.bedtime(), repo.staysOnUntil(), repo.now())
        val row = focusRow { startActivity(BedtimeEditorActivity.intent(this, profileId)) }
        row.addView(label("Bedtime", sizeSp = 22f, weight = Weight.MEDIUM), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(
            label(status.text, sizeSp = 18f, colorId = if (status.locked) R.color.warn else R.color.text).apply { gravity = Gravity.END },
            LinearLayout.LayoutParams(-2, -2),
        )
        return row
    }

    /** The warnings before a limit or bedtime blocks an app, and whether a show may finish first. For every profile. */
    private fun timeUpSection() {
        val options = OptionsRepository.get(this)
        content.addView(label("When time runs out", sizeSp = 20f, weight = Weight.MEDIUM).margins(this, top = 40))
        val warningsOn = options.warnings()
        optionRow(
            title = if (warningsOn) "Warnings: on" else "Warnings: off",
            detail = if (warningsOn) {
                "A note appears over the show 10, 5 and 1 minutes before a limit or bedtime."
            } else {
                "The app is covered with no warning when time runs out."
            },
            button = if (warningsOn) "Turn off" else "Turn on",
            tag = TAG_WARNINGS,
            top = 12,
        ) { options.setWarnings(!warningsOn) }
        val minutes = options.finishShowMinutes()
        optionRow(
            title = if (minutes > 0) "Finish the show: up to $minutes min" else "Finish the show: off",
            detail = TimeUpWords.setting(minutes, MediaPeek.seesShows(this)),
            button = "Change",
            tag = TAG_FINISH_SHOW,
            top = 12,
        ) { options.setFinishShowMinutes(ShowEnding.nextChoice(minutes)) }
    }

    private fun optionRow(title: String, detail: String, button: String, tag: String, top: Int, onClick: () -> Unit) {
        val row = row()
        val text = column()
        text.addView(label(title, sizeSp = 18f, weight = Weight.MEDIUM))
        text.addView(label(detail, sizeSp = 15f, colorId = R.color.muted))
        row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(
            tvButton(button) {
                onClick()
                render(focusTag = tag)
            }.apply { this.tag = tag },
        )
        content.addView(row.fullWidth(this, top = top))
    }

    /** Parent mode can also start here, and this is where a parent ends it early. */
    private fun parentModeRow() {
        val on = ParentMode.shared.active
        val row = row()
        val text = column()
        text.addView(label(if (on) "Parent mode is on" else "Parent mode", sizeSp = 20f, weight = Weight.MEDIUM, colorId = if (on) R.color.accent else R.color.text))
        text.addView(
            label(
                if (on) "Nothing is counted or blocked until the screensaver starts or the TV goes to sleep." else "Turn off every limit until the screensaver starts or the TV goes to sleep.",
                sizeSp = 15f,
                colorId = R.color.muted,
            ),
        )
        row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        val button = tvButton(if (on) "Turn off parent mode" else "Start parent mode") {
            if (on) ParentMode.shared.end() else ParentMode.shared.start()
            render(focusTag = TAG_PARENT_MODE)
        }.apply { tag = TAG_PARENT_MODE }
        row.addView(button)
        content.addView(row.fullWidth(this, top = 40))
    }

    /** Each profile, and a way to add one. With more than one, the TV asks who is watching when it wakes. */
    private fun profilesSection(profiles: List<Profile>) {
        content.addView(label("Profiles", sizeSp = 20f, weight = Weight.MEDIUM).margins(this, top = 40))
        content.addView(
            label(
                if (profiles.size > 1) {
                    "Each child picks their name when the TV wakes up. Their time counts only against their own limits."
                } else {
                    "Add a profile to give each child their own limits. The TV will then ask who is watching when it wakes up."
                },
                sizeSp = 15f,
                colorId = R.color.muted,
            ),
        )
        profiles.forEach { profile ->
            val hasPasskey = PinRepository.guard(this, profile.id).hasPin()
            val item = focusRow { startActivity(ProfileEditorActivity.intent(this, profile.id)) }
            item.addView(label(profile.name, sizeSp = 20f, weight = Weight.MEDIUM), LinearLayout.LayoutParams(0, -2, 1f))
            item.addView(label(profile.ageLabel(none = "Age not set (default under 7)"), sizeSp = 16f, colorId = R.color.muted), LinearLayout.LayoutParams(dp(240), -2))
            val status = if (hasPasskey) "Passkey set" else "No passkey"
            item.addView(
                label(status, sizeSp = 16f, colorId = R.color.muted).apply { gravity = Gravity.END },
                LinearLayout.LayoutParams(dp(220), -2),
            )
            content.addView(item.fullWidth(this, top = 12))
        }
        content.addView(tvButton("Add a profile") { startActivity(ProfileEditorActivity.intent(this, null)) }.margins(this, top = 16))
    }

    private fun passkeyRow() {
        val row = row()
        val text = column()
        text.addView(label("Parent passkey", sizeSp = 20f, weight = Weight.MEDIUM))
        text.addView(label("Needed to change limits or add time.", sizeSp = 15f, colorId = R.color.muted))
        row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(
            tvButton("Change passkey") {
                @Suppress("DEPRECATION")
                startActivityForResult(PinSetupActivity.changeIntent(this), REQUEST_CHANGE_PASSKEY)
            },
        )
        content.addView(row.fullWidth(this, top = 24))
    }

    /** Codes for a forgotten parent passkey. Shown in the warning color until some exist. */
    private fun recoveryCodesRow() {
        val left = RecoveryRepository.guard(this).remaining()
        val row = row()
        val text = column()
        text.addView(label("Recovery codes", sizeSp = 20f, weight = Weight.MEDIUM))
        val status = when (left) {
            0 -> "None yet. Make some in case you forget the parent passkey."
            1 -> "1 code left, in case you forget the parent passkey."
            else -> "$left codes left, in case you forget the parent passkey."
        }
        text.addView(label(status, sizeSp = 15f, colorId = if (left == 0) R.color.warn else R.color.muted))
        row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(tvButton(if (left == 0) "Make codes" else "Manage codes") { startActivity(Intent(this, RecoveryCodesActivity::class.java)) })
        content.addView(row.fullWidth(this, top = 24))
    }

    /** Signing this TV in to a TubeGuard family. Left out entirely in a build with no TubeGuard address. */
    private fun tubeGuardSection() {
        if (!TubeGuard.enabled) return
        val link = TubeGuardLinkRepository.get(this).current()
        val accessOn = PermissionStatus.hasNotificationAccess(this)
        val (status, warn) = when {
            link.isConnected && !accessOn ->
                "Signed in for ${SignInViewModel.names(link.children)}, but notification access is off, so no videos can be reported." to true
            link.isConnected -> "Signed in. YouTube videos watched here are reported for ${SignInViewModel.names(link.children)}." to false
            link.status == LinkStatus.DISCONNECTED ->
                "Signed out. This TV was removed in the TubeGuard parent app, so nothing is being reported." to true
            else -> "Not signed in. Sign in with your family's TubeGuard account to report which YouTube videos are watched." to false
        }
        val row = row()
        val text = column()
        text.addView(label("TubeGuard", sizeSp = 20f, weight = Weight.MEDIUM))
        text.addView(label(status, sizeSp = 15f, colorId = if (warn) R.color.warn else R.color.muted))
        if (link.isConnected) {
            text.addView(label("Nothing is reported while parent mode is on.", sizeSp = 15f, colorId = R.color.muted))
            val synced = SettingsSyncRepository.get(this).current().lastSyncedAtMs
            text.addView(
                label("${SyncNotice.KEPT} ${SyncNotice.lastSaved(synced, System.currentTimeMillis())}", sizeSp = 15f, colorId = R.color.muted),
            )
            passkeyNoticeAtMs?.let { text.addView(label(SyncNotice.passkeyChanged(it), sizeSp = 15f, colorId = R.color.warn)) }
        }
        row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        if (link.isConnected) {
            val button = if (confirmSignOut) {
                tvButton("Press again to sign out") {
                    confirmSignOut = false
                    TubeGuard.disconnect(this)
                    render(focusTag = TAG_TUBEGUARD)
                }
            } else {
                tvButton("Sign out of TubeGuard") {
                    confirmSignOut = true
                    render(focusTag = TAG_TUBEGUARD)
                }
            }
            row.addView(button.apply { tag = TAG_TUBEGUARD })
        } else {
            row.addView(tvButton("Sign in with TubeGuard") { startActivity(Intent(this, TubeGuardActivity::class.java)) }.apply { tag = TAG_TUBEGUARD })
        }
        content.addView(row.fullWidth(this, top = 40))
    }

    @Deprecated("Framework activity result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_CHANGE_PASSKEY) {
            if (resultCode == RESULT_OK) Toast.makeText(this, "Passkey changed", Toast.LENGTH_LONG).show()
            return
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    /** Rarer settings, behind one row so the main screen stays short. */
    private fun advancedSection(severalProfiles: Boolean) {
        val header = focusRow {
            advancedOpen = !advancedOpen
            render(focusTag = TAG_ADVANCED)
        }.apply { tag = TAG_ADVANCED }
        val text = column()
        text.addView(label("Advanced", sizeSp = 20f, weight = Weight.MEDIUM))
        text.addView(label("Parent passkey, recovery codes, locking the TV's settings, and tracking status.", sizeSp = 15f, colorId = R.color.muted))
        header.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(label(if (advancedOpen) "Hide" else "Show", sizeSp = 18f, colorId = R.color.muted))
        content.addView(header.fullWidth(this, top = 40))
        if (!advancedOpen) return
        passkeyRow()
        recoveryCodesRow()
        tvSettingsLockRow()
        statusLines(severalProfiles)
    }

    /** Whether the TV's own Settings app asks for the parent passkey. On unless the parent turns it off. */
    private fun tvSettingsLockRow() {
        val options = OptionsRepository.get(this)
        val on = options.lockTvSettings()
        val row = row()
        val text = column()
        text.addView(label(if (on) "Lock the TV's settings: on" else "Lock the TV's settings: off", sizeSp = 20f, weight = Weight.MEDIUM))
        text.addView(
            label(
                if (on) {
                    "The TV's own Settings app asks for the parent passkey, so a child can't clear TV Limiter's data or turn off what it needs."
                } else {
                    "Anyone can open the TV's own Settings app, where TV Limiter's data can be cleared and its permissions turned off."
                },
                sizeSp = 15f,
                colorId = if (on) R.color.muted else R.color.warn,
            ),
        )
        row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        val button = tvButton(if (on) "Turn off" else "Turn on") {
            options.setLockTvSettings(!on)
            render(focusTag = TAG_TV_SETTINGS)
        }.apply { tag = TAG_TV_SETTINGS }
        row.addView(button)
        content.addView(row.fullWidth(this, top = 24))
    }

    /** Quiet lines saying tracking and YouTube reporting work. Anything that needs fixing shows on the main screen instead. */
    private fun statusLines(severalProfiles: Boolean) {
        if (PermissionStatus.hasUsageAccess(this) && PermissionStatus.canDrawOverlays(this)) {
            val whom = if (severalProfiles) "Each child's limits apply to them only." else "Limits apply to everyone using this TV."
            content.addView(label("Tracking is on. $whom", sizeSp = 15f, colorId = R.color.muted).margins(this, top = 24))
        }
        if (notificationAccessShown() && PermissionStatus.hasNotificationAccess(this)) {
            val line = if (TubeGuard.isConnected(this)) "YouTube videos are being reported to TubeGuard." else "YouTube video titles are being recorded."
            content.addView(label(line, sizeSp = 15f, colorId = R.color.muted).margins(this, top = 12))
        }
    }

    /** A card that says what to fix, when tracking is missing a permission. */
    private fun permissions() {
        val usage = PermissionStatus.hasUsageAccess(this)
        val overlay = PermissionStatus.canDrawOverlays(this)
        if (usage && overlay) return
        val card = column().apply {
            background = rounded(R.color.panel, radiusDp = 16, strokeColorId = R.color.warn)
            setPadding(dp(28), dp(20), dp(28), dp(24))
        }
        card.addView(label("Your child's limits can't work until these are allowed", sizeSp = 20f, weight = Weight.MEDIUM, colorId = R.color.warn))
        if (!usage) {
            permissionRow(card, "Usage access", "Lets TV Limiter see which app is open.", PermissionStatus.usageAccessScreen(), PermissionStatus.usageAdb(this))
        }
        if (!overlay) {
            permissionRow(
                card,
                "Display over other apps",
                "Lets TV Limiter cover an app when its time is up.",
                PermissionStatus.overlayScreen(this),
                PermissionStatus.overlayAdb(this),
            )
        }
        card.addView(
            label(
                "If a button doesn't open anything, this TV hides that screen. Run the adb command from a computer instead.",
                sizeSp = 14f,
                colorId = R.color.muted,
            ).margins(this, top = 16),
        )
        content.addView(card.fullWidth(this, top = 40))
    }

    /**
     * YouTube detection needs notification access. Only builds with the detection listener
     * show this. Limits work without it, so it is a separate card from the required ones.
     */
    private fun notificationAccess() {
        if (!notificationAccessShown() || PermissionStatus.hasNotificationAccess(this)) return
        val card = column().apply {
            // An outline, so the panel colored button stands out inside it.
            background = rounded(R.color.bg, radiusDp = 16, strokeColorId = R.color.panel_raised)
            setPadding(dp(28), dp(20), dp(28), dp(24))
        }
        card.addView(label("Notification access", sizeSp = 20f, weight = Weight.MEDIUM))
        card.addView(label("Lets TV Limiter see which YouTube video is playing, to report it to TubeGuard.", sizeSp = 15f, colorId = R.color.muted))
        when (val guide = PermissionStatus.notificationAccessGuide(this)) {
            NotificationAccessGuide.OnePress -> {
                card.addView(label("Press Allow, then switch on TV Limiter.", sizeSp = 15f).margins(this, top = 12))
                card.addView(tvButton("Allow") { openSystemScreen(PermissionStatus.notificationAccessScreen()) }.margins(this, top = 12))
            }
            is NotificationAccessGuide.Steps -> {
                card.addView(label("This TV can't open that screen directly. Press Open settings, then:", sizeSp = 15f).margins(this, top = 12))
                guide.steps.forEachIndexed { i, step -> card.addView(label("${i + 1}. $step", sizeSp = 15f).margins(this, top = 4)) }
                card.addView(tvButton("Open settings") { openSystemScreen(PermissionStatus.appsScreen()) }.margins(this, top = 12))
            }
            is NotificationAccessGuide.Unsupported -> {
                card.addView(label("${guide.reason} TV Limiter can't see YouTube videos on this TV. Time limits still work.", sizeSp = 15f).margins(this, top = 12))
            }
        }
        content.addView(card.fullWidth(this, top = 24))
    }

    /** Release builds only need notification access once this TV is paired. Debug builds also use it for the detection recorder. */
    private fun notificationAccessShown(): Boolean =
        PermissionStatus.hasNotificationListener(this) && (TubeGuard.isConnected(this) || BuildConfig.DEBUG)

    private fun permissionRow(card: LinearLayout, name: String, why: String, screen: Intent, adb: String) {
        val row = row()
        val text = column()
        text.addView(label(name, sizeSp = 18f, weight = Weight.MEDIUM))
        text.addView(label(why, sizeSp = 15f, colorId = R.color.muted))
        text.addView(label(adb, sizeSp = 13f, colorId = R.color.muted).margins(this, top = 4))
        row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(tvButton("Allow") { openSystemScreen(screen) })
        card.addView(row.fullWidth(this, top = 16))
    }

    private fun openSystemScreen(intent: Intent) {
        // The parent is past the passkey here, so the TV's Settings screen this opens shouldn't ask for it again.
        TvSettingsLock.shared.unlock(System.currentTimeMillis())
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "This TV doesn't have that screen. Use the adb command.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openEditor(limitId: String, profileId: String) = startActivity(ScheduleEditorActivity.intent(this, limitId, profileId))

    companion object {
        /** Set by the picker's Settings button; without it, profiles mode sends the icon to the picker. */
        const val EXTRA_FROM_PICKER = "from_picker"
        private const val REQUEST_CHANGE_PASSKEY = 42
        private const val TAG_PARENT_MODE = "parent_mode"
        private const val TAG_TUBEGUARD = "tubeguard"
        private const val TAG_ADVANCED = "advanced"
        private const val TAG_TV_SETTINGS = "tv_settings"
        private const val TAG_WARNINGS = "warnings"
        private const val TAG_FINISH_SHOW = "finish_show"

        /** The child whose limits the home screen last showed, kept while the app runs. */
        private var shownProfileId: String? = null
    }
}
