package dev.tvlimiter.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import dev.tvlimiter.core.R
import dev.tvlimiter.data.BedtimeRepository
import dev.tvlimiter.data.InstalledApps
import dev.tvlimiter.data.LimitsRepository
import dev.tvlimiter.data.OptionsRepository
import dev.tvlimiter.data.PinRepository
import dev.tvlimiter.data.ProfilesRepository
import dev.tvlimiter.data.UsageRepository
import dev.tvlimiter.domain.Gate
import dev.tvlimiter.domain.GraceStep
import dev.tvlimiter.domain.MediaNow
import dev.tvlimiter.domain.ShowEnding
import dev.tvlimiter.domain.TimeUp
import dev.tvlimiter.domain.TimeUpWords
import dev.tvlimiter.domain.Warnings
import dev.tvlimiter.domain.LimitEvaluator
import dev.tvlimiter.domain.MonitoredNotice
import dev.tvlimiter.domain.Allowances
import dev.tvlimiter.domain.ParentMode
import dev.tvlimiter.domain.TvSettingsLock
import dev.tvlimiter.domain.Viewer
import dev.tvlimiter.domain.ViewerGate

/**
 * Polls usage events, charges foreground time, and covers an app with the block screen when it
 * runs out or at the profile's bedtime. A notice warns 10, 5 and 1 minutes before, and a parent can let a child finish
 * the show that was on when time ran out. The time goes to whoever picked on the "Who's watching" screen, and an app opened
 * before anyone picked is covered by that screen. A TV with one profile and no passkey on it
 * never shows that screen. The TV's own Settings app is covered by the parent passkey screen unless the parent
 * turned that off.
 */
class TrackingService : Service() {
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private val accountant = TickAccountant(INTERVAL_MILLIS)
    private val warnings = Warnings()
    private val showEnding = ShowEnding()
    private var foreground: String? = null
    private var lastQueryEnd = 0L
    private val settingsPackages by lazy {
        val resolved = packageManager.resolveActivity(Intent(android.provider.Settings.ACTION_SETTINGS), PackageManager.MATCH_DEFAULT_ONLY)
        TvSettingsLock.settingsPackages(resolved?.activityInfo?.packageName)
    }

    private val screenChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF, Intent.ACTION_DREAMING_STARTED -> {
                    ParentMode.shared.end()
                    Viewer.shared.end()
                    Allowances.shared.clear()
                    TvSettingsLock.shared.lock()
                }
                // Waking up, or the screensaver ending, asks who is watching.
                Intent.ACTION_SCREEN_ON, Intent.ACTION_DREAMING_STOPPED -> {
                    if (getSystemService(PowerManager::class.java)?.isInteractive == false) return
                    if (gate() == Gate.ShowPicker) showPicker(null)
                }
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            try {
                onTick()
            } catch (e: Exception) {
                Log.e(TAG, "Tracking tick failed", e)
            }
            handler.postDelayed(this, INTERVAL_MILLIS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = this
        startInForeground()
        TubeGuard.schedule(this)
        // Picks up the family's current children (for profile links) without waiting for the 4-hour check-in.
        TubeGuard.checkInNow(this)
        thread = HandlerThread("tracking").apply { start() }
        handler = Handler(thread.looper)
        handler.post(tick)
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_DREAMING_STARTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_DREAMING_STOPPED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenChanges, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenChanges, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        running = null
        unregisterReceiver(screenChanges)
        handler.removeCallbacksAndMessages(null)
        thread.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun onTick() {
        val now = System.currentTimeMillis()
        // The first query looks back further so an app already open when the service starts is found.
        val begin = if (lastQueryEnd == 0L) now - FIRST_LOOKBACK_MILLIS else lastQueryEnd - OVERLAP_MILLIS
        val events = queryEvents(begin, now)
        foreground = ForegroundResolver.resolve(foreground, events)
        lastQueryEnd = now

        val pkg = foreground
        // Leaving the app ends any show it was finishing, even for the home screen, which is never counted.
        showEnding.onForeground(pkg)
        // Looked up each tick so switching the default launcher takes effect right away.
        val exempt = ExemptPackages(packageName, homePackages(packageManager))
        // A second check on top of the screen-off broadcast, in case that one was missed.
        if (getSystemService(PowerManager::class.java)?.isInteractive == false) {
            ParentMode.shared.end()
            Viewer.shared.end()
            Allowances.shared.clear()
            TvSettingsLock.shared.lock()
        } else {
            // Every 2 minutes while the screen is on. It only queues the sync on TubeGuard's own thread.
            TubeGuard.syncSettingsIfDue(this, SystemClock.elapsedRealtime())
        }
        val isSettings = pkg != null && pkg in settingsPackages
        val lock = TvSettingsLock.shared
        events.filter { it.type == AppEvent.Type.RESUMED }.forEach {
            lock.onAppResumed(it.packageName in settingsPackages, it.packageName == packageName, it.timeMillis)
        }
        if (lock.covers(isSettings, OptionsRepository.get(this).lockTvSettings(), PinRepository.guard(this).hasPin(), ParentMode.shared.active)) {
            accountant.secondsToCharge(SystemClock.elapsedRealtime(), false)
            return showTvSettingsLock()
        }
        val gate = gate()
        // Settings a parent unlocked is the parent's time, so it neither counts nor blocks.
        val counted = pkg != null && !exempt.isExempt(pkg) && !(isSettings && lock.unlocked)
        // In parent mode the parent's viewing neither counts nor blocks, and nothing counts
        // before someone picks who is watching.
        val profileId = (gate as? Gate.CountFor)?.profileId
        val seconds = accountant.secondsToCharge(SystemClock.elapsedRealtime(), counted && profileId != null)
        if (pkg == null || !counted) return
        if (gate == Gate.ShowPicker) return showPicker(pkg)
        if (profileId == null) return

        val usage = UsageRepository.get(this, profileId)
        if (seconds > 0) usage.charge(pkg, seconds)
        val today = usage.today()
        val evaluation = LimitEvaluator.evaluate(LimitsRepository.get(this, profileId).all(), today, usage.weekday(), pkg)
        val bedtime = BedtimeRepository.get(this, profileId)
        val options = OptionsRepository.get(this)
        val night = bedtime.locking()
        val limit = evaluation.blocking?.limit
        val runOut = when {
            night != null -> "$profileId:${TimeUp.bedtimeKey(night.start, bedtime.staysOnUntil())}"
            limit != null -> "$profileId:${TimeUp.limitKey(limit, today)}"
            else -> null
        }
        if (runOut != null) return blockOrFinishShow(runOut, pkg, profileId, options.finishShowMinutes(), isBedtime = night != null)
        if (!options.warnings()) return
        val upcoming = TimeUp.next(evaluation, today, bedtime.bedtime(), bedtime.staysOnUntil(), bedtime.now()) ?: return
        val minutes = warnings.check(upcoming.copy(key = "$profileId:${upcoming.key}")) ?: return
        HostApp.current.showTimeNotice(
            TimeUpWords.warning(minutes, upcoming, InstalledApps.label(packageManager, pkg)),
            TimeUpWords.warningDetail(options.finishShowMinutes(), MediaPeek.seesShows(this)),
        )
    }

    /** Covers the app, unless the child may still finish the show that was on when time ran out. */
    private fun blockOrFinishShow(runOut: String, pkg: String, profileId: String, graceMinutes: Int, isBedtime: Boolean) {
        // Only asks the media session while finishing a show is on, since that is the only time it matters.
        val media = if (graceMinutes > 0) MediaPeek.of(this, pkg) else MediaNow.Unknown
        val now = SystemClock.elapsedRealtime()
        when (showEnding.decide(runOut, pkg, now, graceMinutes, media)) {
            GraceStep.BLOCK -> showBlock(pkg, profileId)
            GraceStep.STARTED -> {
                val left = ((showEnding.deadlineMs ?: now) - now + 59_999) / 60_000
                HostApp.current.showTimeNotice(TimeUpWords.graceHeadline(isBedtime), TimeUpWords.graceDetail(left.coerceAtLeast(1), media != MediaNow.Unknown))
            }
            GraceStep.CONTINUING -> Unit
        }
    }

    private fun gate(): Gate {
        val profiles = ProfilesRepository.get(this).profiles()
        return ViewerGate.decide(Viewer.shared.current, ParentMode.shared.active, profiles) { PinRepository.guard(this, it).hasPin() }
    }

    private fun showBlock(pkg: String, profileId: String) {
        // Re-launch whenever the block screen isn't showing, so reopening the app is covered on
        // the next tick. A launch that lands while it is already up is ignored by BlockActivity.
        if (HostApp.current.blockShowing) return
        startActivity(HostApp.current.blockScreen(this, pkg, profileId))
    }

    private fun showTvSettingsLock() {
        if (HostApp.current.tvSettingsLockShowing) return
        startActivity(HostApp.current.tvSettingsLockScreen(this))
    }

    /** Covers [pkg] (or the home screen, when null) with the picker unless it is already up. */
    private fun showPicker(pkg: String?) {
        if (HostApp.current.whoShowing) return
        startActivity(HostApp.current.whoScreen(this, pkg))
    }

    private fun queryEvents(begin: Long, end: Long): List<AppEvent> {
        val manager = getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val events = manager.queryEvents(begin, end) ?: return emptyList()
        val out = mutableListOf<AppEvent>()
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val type = when (event.eventType) {
                EVENT_RESUMED -> AppEvent.Type.RESUMED
                EVENT_PAUSED -> AppEvent.Type.PAUSED
                else -> continue
            }
            out += AppEvent(event.packageName, type, event.timeStamp)
        }
        return out
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.tracking_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val notification = buildNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        /**
         * The ongoing notification. While this TV is signed in to TubeGuard, it also says the TV is monitored by the
         * family's parent app, as Google Play's rules for monitoring apps ask. TV Limiter's own screens say it too.
         */
        private fun buildNotification(context: Context): Notification {
            val builder = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_timer)
                .setContentTitle(context.getString(R.string.tracking_notification))
                .setOngoing(true)
            if (MonitoredNotice.text(TubeGuard.isConnected(context)) != null) {
                builder.setContentText(context.getString(R.string.monitored_notification))
            }
            return builder.build()
        }

        @Volatile private var running: TrackingService? = null

        /**
         * Updates the notification's text after pairing, disconnecting, or notification access changing. It starts
         * the foreground notification again rather than posting a new one, so it needs no notification permission.
         */
        fun refreshNotice(context: Context) {
            running?.startInForeground()
        }

        private const val INTERVAL_MILLIS = 2_000L
        private const val FIRST_LOOKBACK_MILLIS = 6 * 60 * 60 * 1000L
        private const val OVERLAP_MILLIS = 1_000L
        private const val TAG = "TrackingService"
        private const val CHANNEL_ID = "tracking"
        private const val NOTIFICATION_ID = 1

        // UsageEvents.Event.ACTIVITY_RESUMED and ACTIVITY_PAUSED; the same values as the older
        // MOVE_TO_FOREGROUND and MOVE_TO_BACKGROUND, so they work back to API 26.
        private const val EVENT_RESUMED = 1
        private const val EVENT_PAUSED = 2

        /**
         * Starts tracking. Android can refuse when the app is in the background outside the
         * cases it allows (a normal boot is allowed); then tracking starts the next time the
         * settings open, instead of the app crashing.
         */
        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, TrackingService::class.java))
            } catch (e: IllegalStateException) {
                android.util.Log.w("TrackingService", "Android did not allow tracking to start now", e)
            }
        }

        fun homePackages(pm: PackageManager): Set<String> {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val default = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            return ExemptPackages.homes(default) {
                pm.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)
                    .map { it.activityInfo.packageName to it.priority }
            }
        }
    }
}
