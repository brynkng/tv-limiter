package dev.tvlimiter.service

import android.app.Application
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.os.HandlerThread
import android.os.Looper
import dev.tvlimiter.SharedState
import dev.tvlimiter.data.LimitsRepository
import dev.tvlimiter.data.PinRepository
import dev.tvlimiter.data.ProfilesRepository
import dev.tvlimiter.data.UsageRepository
import dev.tvlimiter.domain.AgeBand
import dev.tvlimiter.domain.Limit
import dev.tvlimiter.domain.LimitScope
import dev.tvlimiter.domain.ParentMode
import dev.tvlimiter.domain.PinHasher
import dev.tvlimiter.domain.Profile
import dev.tvlimiter.domain.Profiles
import dev.tvlimiter.domain.TvSettingsLock
import dev.tvlimiter.domain.Viewer
import dev.tvlimiter.ui.BlockActivity
import dev.tvlimiter.ui.TvSettingsLockActivity
import dev.tvlimiter.ui.WhoActivity
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowUsageStatsManager

/**
 * Runs the real service on Robolectric: usage events go in through the shadow UsageStatsManager, each tick runs on the
 * service's own thread with the clock moved forward, and the tests read back the charged time and the screens started.
 */
@RunWith(RobolectricTestRunner::class)
class TrackingServiceTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private var controller: ServiceController<TrackingService>? = null

    init {
        SharedState.reset()
    }

    @After
    fun tearDown() {
        controller?.destroy()
        SharedState.reset()
    }

    @Test
    fun `starting puts up the ongoing notification and asks to be restarted`() {
        val service = start()

        val manager = app.getSystemService(NotificationManager::class.java)
        assertNotNull(manager.getNotificationChannel("tracking"))
        assertNotNull(shadowOf(service).lastForegroundNotification)
        assertEquals(Service.START_STICKY, service.onStartCommand(null, 0, 1))
    }

    @Test
    fun `an app in front is charged to the only profile`() {
        inFront(GAME)
        start()

        tick(times = 3)

        // The first tick only sets the clock; the next two charge 2 seconds each.
        assertEquals(4L, usage().secondsFor(GAME))
    }

    @Test
    fun `the home screen is never charged`() {
        setHomeLauncher(LAUNCHER)
        inFront(LAUNCHER)
        start()

        tick(times = 3)

        assertEquals(0L, usage().secondsFor(LAUNCHER))
        assertNull(nextScreen())
    }

    @Test
    fun `a used up limit covers the app with the block screen`() {
        LimitsRepository.get(app).upsert(Limit(Limit.WHOLE_TV_ID, LimitScope.WholeTv, List(7) { 1 }))
        UsageRepository.get(app).charge(GAME, 60)
        inFront(GAME)
        start()

        tick()

        val started = nextScreen()
        assertEquals(BlockActivity::class.java.name, started?.component?.className)
        assertEquals(GAME, started?.getStringExtra("package"))
    }

    @Test
    fun `with several profiles and nobody picked, the picker covers the app and nothing counts`() {
        ProfilesRepository.get(app).upsert(Profile("kid", "Sam", AgeBand.YOUNG))
        inFront(GAME)
        start()

        tick(times = 3)

        assertEquals(WhoActivity::class.java.name, nextScreen()?.component?.className)
        assertEquals(0L, usage().secondsFor(GAME))
    }

    @Test
    fun `time goes to the profile that was picked`() {
        ProfilesRepository.get(app).upsert(Profile("kid", "Sam", AgeBand.YOUNG))
        Viewer.shared.start("kid")
        inFront(GAME)
        start()

        tick(times = 2)

        assertEquals(2L, usage("kid").secondsFor(GAME))
        assertEquals(0L, usage().secondsFor(GAME))
    }

    @Test
    fun `parent mode counts and blocks nothing`() {
        LimitsRepository.get(app).upsert(Limit(Limit.WHOLE_TV_ID, LimitScope.WholeTv, List(7) { 1 }))
        UsageRepository.get(app).charge(GAME, 60)
        ParentMode.shared.start()
        inFront(GAME)
        start()

        tick(times = 3)

        assertEquals(60L, usage().secondsFor(GAME))
        assertNull(nextScreen())
    }

    @Test
    fun `the TV's settings app asks for the parent passkey`() {
        PinRepository.guard(app).replaceRecord(PinHasher(iterations = 1_000).create("UUUUUU"))
        inFront(TV_SETTINGS)
        start()

        tick()

        assertEquals(TvSettingsLockActivity::class.java.name, nextScreen()?.component?.className)
    }

    @Test
    fun `the TV's settings app stays open without a parent passkey`() {
        inFront(TV_SETTINGS)
        start()

        tick()

        assertFalse(nextScreen()?.component?.className == TvSettingsLockActivity::class.java.name)
    }

    @Test
    fun `the screen going off ends parent mode and forgets the viewer`() {
        start()
        ParentMode.shared.start()
        Viewer.shared.start("kid")
        TvSettingsLock.shared.unlock(0)

        screenChanges(Intent(Intent.ACTION_SCREEN_OFF))

        assertFalse(ParentMode.shared.active)
        assertNull(Viewer.shared.current)
        assertFalse(TvSettingsLock.shared.unlocked)
    }

    @Test
    fun `the screen coming on asks who is watching when there are several profiles`() {
        ProfilesRepository.get(app).upsert(Profile("kid", "Sam", AgeBand.YOUNG))
        start()

        screenChanges(Intent(Intent.ACTION_SCREEN_ON))

        assertEquals(WhoActivity::class.java.name, nextScreen()?.component?.className)
    }

    private fun start(): TrackingService {
        val built = Robolectric.buildService(TrackingService::class.java).create()
        controller = built
        return built.get()
    }

    /** Runs the first tick, then [times] - 1 more, each 2 seconds later on the service's clock. */
    private fun tick(times: Int = 1) {
        val looper = trackingLooper()
        shadowOf(looper).idle()
        repeat(times - 1) { shadowOf(looper).idleFor(Duration.ofMillis(2_000)) }
    }

    private fun trackingLooper(): Looper {
        val field = TrackingService::class.java.getDeclaredField("thread").apply { isAccessible = true }
        return (field.get(controller!!.get()) as HandlerThread).looper
    }

    private fun inFront(pkg: String) {
        val stats = shadowOf(app.getSystemService(UsageStatsManager::class.java))
        stats.addEvent(
            ShadowUsageStatsManager.EventBuilder.buildEvent()
                .setPackage(pkg)
                .setTimeStamp(System.currentTimeMillis() - 1_000)
                .setEventType(UsageEvents.Event.ACTIVITY_RESUMED)
                .build(),
        )
    }

    private fun setHomeLauncher(pkg: String) {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = "$pkg.Home"
            }
        }
        shadowOf(app.packageManager).addResolveInfoForIntent(home, info)
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(pkg, "$pkg.Home"))
    }

    /**
     * Hands [intent] to the service's screen receiver. It goes straight to the receiver because Robolectric's own
     * broadcast delivery prints a line, and Gradle can fail to save the results of a test that prints.
     */
    private fun screenChanges(intent: Intent) {
        val registered = shadowOf(app).registeredReceivers.filter { it.intentFilter.hasAction(intent.action) }
        assertEquals("The service listens for ${intent.action}", 1, registered.size)
        registered.single().broadcastReceiver.onReceive(app, intent)
    }

    private fun usage(profileId: String = Profiles.DEFAULT_ID) = UsageRepository.get(app, profileId).today()

    private fun nextScreen(): Intent? = shadowOf(app).nextStartedActivity

    companion object {
        private const val GAME = "com.example.game"
        private const val LAUNCHER = "com.google.android.tvlauncher"
        private const val TV_SETTINGS = "com.android.tv.settings"
    }
}
