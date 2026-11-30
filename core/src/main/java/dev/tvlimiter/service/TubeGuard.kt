package dev.tvlimiter.service

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import dev.tvlimiter.data.BlockCacheRepository
import dev.tvlimiter.data.ConsentRepository
import dev.tvlimiter.data.FlushResult
import dev.tvlimiter.data.HistoryRepository
import dev.tvlimiter.data.HttpTransport
import dev.tvlimiter.data.PinRepository
import dev.tvlimiter.data.ProfilesRepository
import dev.tvlimiter.data.ReportQueueRepository
import dev.tvlimiter.data.ReportUploader
import dev.tvlimiter.data.RepositorySettings
import dev.tvlimiter.data.SettingsSyncRepository
import dev.tvlimiter.data.SettingsSyncer
import dev.tvlimiter.data.SyncResult
import dev.tvlimiter.data.SpanUploader
import dev.tvlimiter.data.TubeGuardLinkRepository
import dev.tvlimiter.data.TubeGuardTransport
import dev.tvlimiter.data.UsageRepository
import dev.tvlimiter.data.UsageUploader
import dev.tvlimiter.domain.AddChildRequest
import dev.tvlimiter.domain.AddChildResult
import dev.tvlimiter.domain.DayUsage
import dev.tvlimiter.domain.FamilyChildrenResult
import dev.tvlimiter.domain.Allowances
import dev.tvlimiter.domain.BlockCache
import dev.tvlimiter.domain.Fetch
import dev.tvlimiter.domain.Gate
import dev.tvlimiter.domain.Moment
import dev.tvlimiter.domain.OutcomeWire
import dev.tvlimiter.domain.ParentMode
import dev.tvlimiter.domain.PairResult
import dev.tvlimiter.domain.ProfileLinks
import dev.tvlimiter.domain.Shorts
import dev.tvlimiter.domain.SpanUpdate
import dev.tvlimiter.domain.StartResult
import dev.tvlimiter.domain.TokenResult
import dev.tvlimiter.domain.TubeGuardChild
import dev.tvlimiter.domain.TubeGuardWire
import dev.tvlimiter.domain.UploadOutcome
import dev.tvlimiter.domain.Viewer
import dev.tvlimiter.domain.ViewerGate
import dev.tvlimiter.domain.VideoBlocker
import dev.tvlimiter.domain.VideoKey
import dev.tvlimiter.domain.Watch
import dev.tvlimiter.ui.ApproveResult
import dev.tvlimiter.ui.AskResult
import dev.tvlimiter.ui.PermissionStatus
import java.io.IOException
import java.time.LocalDate
import java.util.TimeZone
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Everything that talks to TubeGuard. With no backend address in the build ([enabled] is false) every
 * call does nothing, so a build without one behaves exactly like TV Limiter did before.
 *
 * Network work runs on one background thread. Nothing here logs a title or the device token.
 */
object TubeGuard {
    private const val TAG = "TubeGuard"
    internal const val JOB_HEARTBEAT = 7001
    private const val JOB_RETRY = 7002
    private const val HEARTBEAT_EVERY_MS = 4 * 60 * 60 * 1000L

    val enabled: Boolean get() = HostApp.current.tubeguardUrl.isNotEmpty()

    private val worker = Executors.newSingleThreadExecutor()
    private val transport: TubeGuardTransport by lazy { HttpTransport(HostApp.current.tubeguardUrl) }
    private var uploader: ReportUploader? = null
    private var spanUploader: SpanUploader? = null
    private var usageUploader: UsageUploader? = null

    /** The local date the media listener last saw, to send the finished day's usage when it changes. */
    @Volatile private var usageDay: String? = null

    fun now() = Moment(SystemClock.elapsedRealtime(), System.currentTimeMillis())

    fun isConnected(context: Context): Boolean = enabled && TubeGuardLinkRepository.get(context).current().isConnected

    /** Settings.Global.BOOT_COUNT counts boots, which tells the backend when the elapsed clock started over. */
    fun bootCount(context: Context): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    /** Queues a watch and sends what is queued. Safe to call from any thread. */
    fun submit(context: Context, watch: Watch) {
        if (!isConnected(context)) return
        val app = context.applicationContext
        worker.execute {
            ReportQueueRepository.get(app).add(TubeGuardWire.queued(watch, bootCount(app), linkedChildId(app, watch.profileId)))
            flushNow(app)
        }
    }

    /** Queues what was played of a watch and sends what is queued. Safe to call from any thread. */
    fun submitSpans(context: Context, update: SpanUpdate) {
        if (!isConnected(context)) return
        val app = context.applicationContext
        val key = TubeGuardWire.watchKey(bootCount(app), update.start.elapsedMs)
        worker.execute {
            spanUploaderFor(app).add(key, update.spans, update.positionSec)
            flushSpans(app)
        }
    }

    private fun spanUploaderFor(context: Context): SpanUploader = spanUploader ?: SpanUploader(
        queue = ReportQueueRepository.get(context),
        transport = transport,
        token = { TubeGuardLinkRepository.get(context).current().deviceToken },
    ).also { spanUploader = it }

    /** Runs on the worker thread. A failure is left for the next update, which carries everything again. */
    private fun flushSpans(context: Context) {
        try {
            spanUploaderFor(context).flush()
        } catch (e: Exception) {
            Log.w(TAG, "Sending what was played failed: ${e.javaClass.simpleName}")
        }
    }

    // Daily usage ------------------------------------------------------------------------------------------

    /** Sends yesterday's final usage once the date changes. Called every few seconds by the media listener. */
    fun noteDay(context: Context) {
        val today = LocalDate.now().toString()
        val last = usageDay
        usageDay = today
        if (last == null || last == today || !isConnected(context)) return
        val app = context.applicationContext
        worker.execute { sendUsage(app) }
    }

    /**
     * Queues today's and yesterday's YouTube and ad time for every profile, with each one's linked child or none,
     * and sends it. Runs on the worker thread or a job's own thread. A failure schedules the retry job, whose
     * check-in queues the usage again.
     */
    private fun sendUsage(context: Context): Unit = synchronized(this) {
        if (!isConnected(context)) return
        try {
            val today = LocalDate.now()
            val profiles = ProfilesRepository.get(context).profiles()
            val children = TubeGuardLinkRepository.get(context).current().childList
            val uploader = usageUploaderFor(context)
            for (date in listOf(today.minusDays(1), today)) {
                val key = date.toString()
                val rows = profiles.map { profile ->
                    val usage = if (date == today) {
                        UsageRepository.get(context, profile.id).today()
                    } else {
                        HistoryRepository.get(context, profile.id).all().days.lastOrNull { it.date == key } ?: DayUsage(date = key)
                    }
                    TubeGuardWire.usageRow(usage, ProfileLinks.childIdFor(profile.id, profiles, children))
                }
                uploader.add(key, TubeGuardWire.usageBody(key, rows))
            }
            when (val result = uploader.flush()) {
                is FlushResult.Retry -> scheduleRetry(context, result.afterMs)
                FlushResult.Disconnected -> removedByParent(context)
                FlushResult.Done -> Unit
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sending the day's usage failed: ${e.javaClass.simpleName}")
        }
    }

    private fun usageUploaderFor(context: Context): UsageUploader = usageUploader ?: UsageUploader(
        transport = transport,
        token = { TubeGuardLinkRepository.get(context).current().deviceToken },
        clockMs = SystemClock::elapsedRealtime,
    ).also { usageUploader = it }

    /** The TubeGuard child linked to the profile that was active when a watch started, or null. */
    private fun linkedChildId(context: Context, profileId: String?): String? =
        ProfileLinks.childIdFor(profileId, ProfilesRepository.get(context).profiles(), TubeGuardLinkRepository.get(context).current().childList)

    /** Keeps the children TubeGuard listed, links the only profile to the only child, and names linked profiles after their child. */
    private fun childrenListed(context: Context, children: List<TubeGuardChild>, shortsBlocked: Boolean? = null) {
        TubeGuardLinkRepository.get(context).updateChildren(children, shortsBlocked)
        ProfilesRepository.get(context).autoLink(children)
        ProfilesRepository.get(context).matchChildNames(children)
    }

    // Linking a child to a new profile ---------------------------------------------------------------------

    /**
     * Asks TubeGuard for every child of the family, for the new profile screen. [done] runs on the worker thread.
     * A token TubeGuard refuses disconnects this TV, as it does anywhere else.
     */
    fun familyChildren(context: Context, done: (FamilyChildrenResult) -> Unit) {
        val app = context.applicationContext
        worker.execute {
            val result = synchronized(this) {
                val token = TubeGuardLinkRepository.get(app).current().deviceToken
                if (!isConnected(app) || token.isNullOrEmpty()) return@synchronized FamilyChildrenResult.Disconnected
                val answer = try {
                    val reply = transport.get(TubeGuardWire.DEVICE_CHILDREN, token)
                    TubeGuardWire.familyChildrenResult(reply.status, reply.body)
                } catch (e: IOException) {
                    FamilyChildrenResult.Offline
                } catch (e: Exception) {
                    Log.w(TAG, "Listing the family's children failed: ${e.javaClass.simpleName}")
                    FamilyChildrenResult.Failed
                }
                if (answer == FamilyChildrenResult.Disconnected) removedByParent(app)
                answer
            }
            done(result)
        }
    }

    /**
     * Links a child to this TV, or creates one and links it. On success the TV's child list and profiles are brought
     * up to date before [done] runs, on the worker thread, so a profile linked to the child counts as linked.
     */
    fun addChildToTv(context: Context, request: AddChildRequest, done: (AddChildResult) -> Unit) {
        val app = context.applicationContext
        worker.execute {
            val result = synchronized(this) {
                val token = TubeGuardLinkRepository.get(app).current().deviceToken
                if (!isConnected(app) || token.isNullOrEmpty()) return@synchronized AddChildResult.Disconnected
                val answer = try {
                    val reply = transport.post(TubeGuardWire.DEVICE_CHILDREN, token, request.body())
                    TubeGuardWire.addChildResult(reply.status, reply.body)
                } catch (e: IOException) {
                    AddChildResult.Offline
                } catch (e: Exception) {
                    Log.w(TAG, "Adding a child failed: ${e.javaClass.simpleName}")
                    AddChildResult.Failed
                }
                when (answer) {
                    is AddChildResult.Added -> childrenListed(app, answer.children)
                    AddChildResult.Disconnected -> removedByParent(app)
                    else -> Unit
                }
                answer
            }
            done(result)
        }
    }

    /** Sends whatever is queued. Safe to call from any thread. */
    fun flush(context: Context) {
        if (!isConnected(context)) return
        val app = context.applicationContext
        worker.execute { flushNow(app) }
    }

    /** Runs on the worker thread (or a job's own thread). Returns false when it should be tried again. */
    internal fun flushNow(context: Context): Boolean = synchronized(this) {
        if (!isConnected(context)) return true
        val link = TubeGuardLinkRepository.get(context)
        val sender = uploader ?: ReportUploader(
            queue = ReportQueueRepository.get(context),
            transport = transport,
            token = { link.current().deviceToken },
            now = ::now,
            bootCount = { bootCount(context) },
            onSent = { report, watchEventId, outcome ->
                blocker(context).onReported(VideoKey.of(report), watchEventId, outcome, SystemClock.elapsedRealtime())
            },
            onShortsSetting = { report, blocked -> link.updateShorts(report.childId, blocked) },
        ).also { uploader = it }
        try {
            val result = sender.flush()
            // A report that has just been taken may be the one some waiting spans were for.
            flushSpans(context)
            when (result) {
                FlushResult.Done -> true
                is FlushResult.Retry -> {
                    scheduleRetry(context, result.afterMs)
                    false
                }
                FlushResult.Disconnected -> {
                    removedByParent(context)
                    true
                }
            }
        } catch (e: Exception) {
            // A disk problem or similar. The report stays queued and the next attempt tries again.
            Log.w(TAG, "Sending reports failed: ${e.javaClass.simpleName}")
            scheduleRetry(context, RETRY_AFTER_ERROR_MS)
            false
        }
    }

    // Blocking ---------------------------------------------------------------------------------------------

    private val blockerLock = Any()
    @Volatile private var blockerInstance: VideoBlocker? = null
    private val polling = AtomicBoolean(false)

    /** Runs the block screen's own calls (asking a parent, polling), so they never queue behind a slow upload. */
    val screenWorker: ExecutorService = Executors.newSingleThreadExecutor()

    /** The one blocker, shared by the media listener (which feeds it what plays) and the block screen. */
    fun blocker(context: Context): VideoBlocker = blockerInstance ?: synchronized(blockerLock) {
        val app = context.applicationContext
        blockerInstance ?: VideoBlocker(
            cache = BlockCache(BlockCacheRepository.get(app), System::currentTimeMillis),
            allowances = Allowances.shared,
            parentMode = { ParentMode.shared.active },
            shortsBlocked = { shortsBlocked(app) },
            clockMs = SystemClock::elapsedRealtime,
            source = { id -> fetchOutcome(app, id) },
            actions = AndroidBlockActions(app),
        ).also { blockerInstance = it }
    }

    /** The profile watching now: the one picked, or the only one on a TV that shows no picker. Null while nobody has picked. */
    fun activeProfileId(context: Context): String? {
        val gate = ViewerGate.decide(Viewer.shared.current, ParentMode.shared.active, ProfilesRepository.get(context).profiles()) {
            PinRepository.guard(context, it).hasPin()
        }
        return (gate as? Gate.CountFor)?.profileId
    }

    /** Whether Shorts are blocked for whoever is watching, by the setting TubeGuard last sent this TV. */
    fun shortsBlocked(context: Context): Boolean =
        Shorts.blocked(activeProfileId(context), ProfilesRepository.get(context).profiles(), TubeGuardLinkRepository.get(context).current())

    /** Asks about undecided watches, and again about the fine video on screen. Called every few seconds by the media listener. */
    fun pollBlocks(context: Context) {
        if (!isConnected(context)) return
        val blocker = blocker(context)
        if (!blocker.hasWork() || !polling.compareAndSet(false, true)) return
        worker.execute {
            try {
                blocker.poll(SystemClock.elapsedRealtime())
            } catch (e: Exception) {
                Log.w(TAG, "Checking a video's outcome failed: ${e.javaClass.simpleName}")
            } finally {
                polling.set(false)
            }
        }
    }

    /** What TubeGuard says about one of this TV's watches. Slow: call it off the main thread. Never throws. */
    fun fetchOutcome(context: Context, watchEventId: String): Fetch {
        val token = TubeGuardLinkRepository.get(context).current().deviceToken ?: return Fetch.Unreachable
        return try {
            val reply = transport.get(TubeGuardWire.watchPath(watchEventId), token)
            when {
                reply.status == 404 -> Fetch.Gone
                reply.status in 200..299 -> OutcomeWire.parse(reply.body)?.let { Fetch.Got(it) } ?: Fetch.Unreachable
                else -> Fetch.Unreachable
            }
        } catch (e: IOException) {
            Fetch.Unreachable
        }
    }

    /** Tells the family's parents this TV wants to watch a blocked video. Slow: call it off the main thread. */
    fun requestApproval(context: Context, watchEventId: String): AskResult {
        val token = TubeGuardLinkRepository.get(context).current().deviceToken ?: return AskResult.Unreachable
        return try {
            val reply = transport.post(TubeGuardWire.requestApprovalPath(watchEventId), token, "{}")
            when {
                reply.status in 200..299 -> AskResult.Sent
                reply.status == 429 -> AskResult.TooMany
                reply.status == 404 || reply.status == 409 -> AskResult.Refused
                else -> AskResult.Unreachable
            }
        } catch (e: IOException) {
            AskResult.Unreachable
        }
    }

    /** Records the parent's passkey approval of a video with TubeGuard. Slow: call it off the main thread. */
    fun approveVideo(context: Context, watchEventId: String): ApproveResult {
        val token = TubeGuardLinkRepository.get(context).current().deviceToken ?: return ApproveResult.Unreachable
        return try {
            val reply = transport.post(TubeGuardWire.approvePath(watchEventId), token, "{}")
            when {
                reply.status in 200..299 -> ApproveResult.Recorded
                reply.status == 409 -> ApproveResult.Banned
                else -> ApproveResult.Unreachable
            }
        } catch (e: IOException) {
            ApproveResult.Unreachable
        }
    }

    /**
     * A check-in now, off the main thread, for when the TV's list of children may be stale: when tracking starts
     * and when a parent opens a profile's editor. [then] runs on the worker thread afterwards.
     */
    fun checkInNow(context: Context, then: (() -> Unit)? = null) {
        if (!isConnected(context)) return
        val app = context.applicationContext
        worker.execute {
            try {
                heartbeatNow(app)
            } catch (e: Exception) {
                Log.w(TAG, "Check-in failed: ${e.javaClass.simpleName}")
            }
            then?.invoke()
        }
    }

    /** The check-in. Reports whether notification access is still granted. Returns false when it should be retried. */
    internal fun heartbeatNow(context: Context): Boolean = synchronized(this) {
        if (!isConnected(context)) return true
        val token = TubeGuardLinkRepository.get(context).current().deviceToken
        val body = TubeGuardWire.heartbeatBody(PermissionStatus.hasNotificationAccess(context), HostApp.current.versionName)
        var children: List<TubeGuardChild>? = null
        var shortsBlocked: Boolean? = null
        val outcome = try {
            val reply = transport.post(TubeGuardWire.HEARTBEAT, token, body)
            if (reply.status in 200..299) {
                children = TubeGuardWire.children(reply.body)
                shortsBlocked = TubeGuardWire.shortsBlocked(reply.body)
            }
            UploadOutcome.of(reply.status)
        } catch (e: IOException) {
            UploadOutcome.Retry
        }
        children?.let { childrenListed(context, it, shortsBlocked) }
        when (outcome) {
            UploadOutcome.Disconnected -> removedByParent(context)
            UploadOutcome.Retry -> return false
            UploadOutcome.Sent -> sendUsage(context)
            UploadOutcome.Rejected -> Unit
        }
        TrackingService.refreshNotice(context)
        // Each check-in also brings the settings up to date, so a TV that is rarely on still catches up.
        syncSettingsNow(context)
        true
    }

    // Settings sync --------------------------------------------------------------------------------------

    private var settingsSyncer: SettingsSyncer? = null
    private val settingsSyncQueued = AtomicBoolean(false)
    @Volatile private var lastSettingsSyncMs = 0L

    /**
     * Brings the TV's settings and the account's copy up to date, on the worker thread. Safe to call from any thread
     * and often: a sync already waiting to run covers this call too.
     */
    fun syncSettings(context: Context) {
        if (!isConnected(context)) return
        if (!settingsSyncQueued.compareAndSet(false, true)) return
        val app = context.applicationContext
        worker.execute {
            settingsSyncQueued.set(false)
            syncSettingsNow(app)
        }
    }

    /** Called on each tracking tick while the screen is on: a sync every 2 minutes. Never waits on the network. */
    fun syncSettingsIfDue(context: Context, nowElapsedMs: Long) {
        if (nowElapsedMs - lastSettingsSyncMs < SETTINGS_SYNC_EVERY_MS && lastSettingsSyncMs != 0L) return
        lastSettingsSyncMs = nowElapsedMs
        syncSettings(context)
    }

    /** Runs on the worker thread (or a job's own thread). A failure is left for the next sync, which sends the same changes. */
    internal fun syncSettingsNow(context: Context): SyncResult = synchronized(this) {
        if (!isConnected(context)) return SyncResult.NotSignedIn
        lastSettingsSyncMs = SystemClock.elapsedRealtime()
        val link = TubeGuardLinkRepository.get(context)
        val syncer = settingsSyncer ?: SettingsSyncer(
            state = SettingsSyncRepository.get(context),
            local = RepositorySettings(context),
            transport = transport,
            token = { link.current().deviceToken },
        ).also { settingsSyncer = it }
        val result = try {
            syncer.sync()
        } catch (e: Exception) {
            // A disk problem or similar. The base is saved only after everything applied, so the next sync tries again.
            Log.w(TAG, "Settings sync failed: ${e.javaClass.simpleName}")
            SyncResult.Failed
        }
        if (result == SyncResult.Disconnected) removedByParent(context)
        result
    }

    /** The name the TV's owner gave it in its settings ("Living Room TV"), or a plain one when it has none. */
    private fun deviceName(context: Context): String =
        Settings.Global.getString(context.contentResolver, "device_name")?.takeIf { it.isNotBlank() } ?: "Android TV (${Build.MODEL})"

    /**
     * Asks TubeGuard for a sign-in code to show as a QR code. Slow: call it off the main thread, for example on
     * [screenWorker]. [nowMs] is the screen's elapsed clock, which the code's expiry is measured on.
     */
    fun startSignIn(context: Context, nowMs: Long): StartResult {
        if (!enabled) return StartResult.Unreachable
        val body = TubeGuardWire.deviceAuthBody(deviceName(context), TimeZone.getDefault().id, HostApp.current.versionName)
        val reply = try {
            transport.post(TubeGuardWire.DEVICE_AUTH, null, body)
        } catch (e: IOException) {
            return StartResult.Unreachable
        }
        return TubeGuardWire.startResult(reply.status, reply.body, nowMs)
    }

    /**
     * Asks TubeGuard whether a parent approved the sign-in request [deviceCode] belongs to. Slow: call it off the
     * main thread. On [TokenResult.Paired] the caller saves the pairing with [connected].
     */
    fun pollSignIn(deviceCode: String): TokenResult {
        if (!enabled) return TokenResult.Unreachable
        val reply = try {
            transport.post(TubeGuardWire.DEVICE_AUTH_TOKEN, null, TubeGuardWire.deviceAuthTokenBody(deviceCode))
        } catch (e: IOException) {
            return TokenResult.Unreachable
        }
        return TubeGuardWire.tokenResult(reply.status, reply.body)
    }

    /** Saves a new pairing and starts the check-ins. */
    fun connected(context: Context, paired: PairResult.Paired) {
        val app = context.applicationContext
        // Reports queued under an earlier pairing belong to that family.
        spanUploader?.clear()
        usageUploader?.clear()
        ReportQueueRepository.get(app).clear()
        // A new sign-in starts the account's copy of the settings from what this TV has now.
        SettingsSyncRepository.get(app).clear()
        TubeGuardLinkRepository.get(app).connect(paired.deviceId, paired.deviceToken, paired.children, paired.shortsBlocked)
        ProfilesRepository.get(app).autoLink(paired.children)
        schedule(app)
        TrackingService.refreshNotice(app)
        worker.execute { heartbeatNow(app) }
    }

    /** A parent disconnects this TV. Queued reports are dropped: they were never sent, and now they never will be. */
    fun disconnect(context: Context) {
        val app = context.applicationContext
        // Tell the backend too, so the TV leaves the parent app's device list. Best effort: offline, the parent
        // can still remove it there, and the token is forgotten here either way.
        val token = TubeGuardLinkRepository.get(app).current().deviceToken
        if (enabled && !token.isNullOrEmpty()) {
            worker.execute {
                try {
                    transport.post(TubeGuardWire.DISCONNECT, token, "{}")
                } catch (e: IOException) {
                    Log.w(TAG, "Could not tell TubeGuard about the disconnect")
                }
            }
        }
        TubeGuardLinkRepository.get(app).forget()
        // The next sign-in, maybe by another family, shows the disclosure again.
        ConsentRepository.get(app).forget()
        // Only the record of what the account had. Every limit, profile and passkey stays on the TV.
        SettingsSyncRepository.get(app).clear()
        spanUploader?.clear()
        usageUploader?.clear()
        ReportQueueRepository.get(app).clear()
        BlockCacheRepository.get(app).save(emptyList())
        cancelJobs(app)
        TrackingService.refreshNotice(app)
    }

    /** The backend said 401: a parent removed this TV. Reporting stops until it is paired again. */
    private fun removedByParent(context: Context) {
        spanUploader?.clear()
        usageUploader?.clear()
        TubeGuardLinkRepository.get(context).markDisconnected()
        ConsentRepository.get(context).forget()
        // The account's copy is gone. The TV keeps its own settings and keeps enforcing them.
        SettingsSyncRepository.get(context).clear()
        ReportQueueRepository.get(context).clear()
        BlockCacheRepository.get(context).save(emptyList())
        cancelJobs(context)
        TrackingService.refreshNotice(context)
    }

    /** Makes sure the periodic check-in is scheduled while paired, and cancels it otherwise. Safe to call often. */
    fun schedule(context: Context) {
        if (!enabled) return
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (!isConnected(context)) return cancelJobs(context)
        if (scheduler.getPendingJob(JOB_HEARTBEAT) != null) return
        safely(scheduler, "check-in") {
            schedule(
                JobInfo.Builder(JOB_HEARTBEAT, jobService(context))
                    .setPeriodic(HEARTBEAT_EVERY_MS)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build(),
            )
        }
    }

    private fun scheduleRetry(context: Context, afterMs: Long) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        safely(scheduler, "retry") {
            schedule(
                JobInfo.Builder(JOB_RETRY, jobService(context))
                    .setMinimumLatency(afterMs)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build(),
            )
        }
    }

    /** Scheduling is a convenience for the tracking service and the listener. A refusal must never crash them. */
    private fun safely(scheduler: JobScheduler, what: String, block: JobScheduler.() -> Unit) {
        try {
            scheduler.block()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not schedule the $what job: ${e.javaClass.simpleName}")
        }
    }

    private fun cancelJobs(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.apply {
            cancel(JOB_HEARTBEAT)
            cancel(JOB_RETRY)
        }
    }

    private fun jobService(context: Context) = ComponentName(context, TubeGuardJobService::class.java)

    private const val RETRY_AFTER_ERROR_MS = 5 * 60_000L
    private const val SETTINGS_SYNC_EVERY_MS = 2 * 60_000L
}
