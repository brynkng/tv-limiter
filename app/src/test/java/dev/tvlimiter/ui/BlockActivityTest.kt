package dev.tvlimiter.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import dev.tvlimiter.SharedState
import dev.tvlimiter.data.LimitsRepository
import dev.tvlimiter.data.PinRepository
import dev.tvlimiter.data.UsageRepository
import dev.tvlimiter.domain.Limit
import dev.tvlimiter.domain.LimitScope
import dev.tvlimiter.domain.ParentMode
import dev.tvlimiter.domain.PinHasher
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/**
 * Opens the real block screen on Robolectric with limits and usage in the app's files, then presses its buttons and
 * the remote's arrows the way a parent would.
 */
@RunWith(RobolectricTestRunner::class)
class BlockActivityTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private var controller: ActivityController<BlockActivity>? = null

    init {
        SharedState.reset()
    }

    @After
    fun tearDown() {
        controller?.let { if (!it.get().isDestroyed) it.pause().stop().destroy() }
        SharedState.reset()
    }

    @Test
    fun `a used up TV limit says TV time is done and offers home or a parent`() {
        usedUp(Limit(Limit.WHOLE_TV_ID, LimitScope.WholeTv, List(7) { 1 }))
        val screen = open()

        assertShown(screen, "TV time is done for today")
        assertShown(screen, "Time for something else. If you need more, ask a parent.")
        assertShown(screen, "Go home")
        assertShown(screen, "Ask a parent")
        assertTrue(BlockActivity.visible)
    }

    @Test
    fun `a used up app limit names the app`() {
        usedUp(Limit.newAppLimit(GAME).copy(minutesByDay = List(7) { 1 }))
        val screen = open()

        // An app that isn't installed is named by its package.
        assertShown(screen, "$GAME is done for today")
    }

    @Test
    fun `go home starts the home screen and closes the block screen`() {
        usedUp(tvLimit())
        val screen = open()

        click(screen, "Go home")

        assertTrue(shadowOf(app).nextStartedActivity.hasCategory(Intent.CATEGORY_HOME))
        assertTrue(screen.isFinishing)
    }

    @Test
    fun `back goes home rather than back to the blocked app`() {
        usedUp(tvLimit())
        val screen = open()

        @Suppress("DEPRECATION")
        screen.onBackPressed()

        assertTrue(shadowOf(app).nextStartedActivity.hasCategory(Intent.CATEGORY_HOME))
        assertTrue(screen.isFinishing)
    }

    @Test
    fun `leaving the screen closes it, so opening the app again blocks again`() {
        usedUp(tvLimit())
        val screen = open()

        controller!!.pause().stop()

        assertFalse(BlockActivity.visible)
        assertTrue(screen.isFinishing)
    }

    @Test
    fun `with time left it hands straight back to the app`() {
        installed(GAME)
        val screen = open()

        assertEquals(GAME, shadowOf(app).nextStartedActivity.component?.packageName)
        assertTrue(screen.isFinishing)
    }

    @Test
    fun `without an app to cover it closes`() {
        val screen = open(Intent(app, BlockActivity::class.java))

        assertTrue(screen.isFinishing)
    }

    @Test
    fun `ask a parent shows the passkey pad, and back returns to the choice`() {
        usedUp(tvLimit())
        val screen = open()

        click(screen, "Ask a parent")
        assertShown(screen, "Parent: enter your passkey.")
        assertEquals(View.VISIBLE, pad(screen).visibility)

        @Suppress("DEPRECATION")
        screen.onBackPressed()
        assertShown(screen, "Time for something else. If you need more, ask a parent.")
        assertEquals(View.GONE, pad(screen).visibility)
        assertFalse(screen.isFinishing)
    }

    @Test
    fun `the right passkey offers more time, and picking some returns to the app`() {
        setPasskey()
        installed(GAME)
        usedUp(tvLimit())
        val screen = open()

        click(screen, "Ask a parent")
        enter(screen, PASSKEY)
        waitFor { find(screen, "Add time to TV time") != null }
        assertShown(screen, "+15 min")
        assertShown(screen, "Extra time is for today only.")

        click(screen, "+15 min")

        assertEquals(15, UsageRepository.get(app).today().grantMinutesByLimitId[Limit.WHOLE_TV_ID])
        assertEquals(GAME, shadowOf(app).nextStartedActivity.component?.packageName)
        assertTrue(screen.isFinishing)
    }

    @Test
    fun `a wrong passkey adds no time`() {
        setPasskey()
        usedUp(tvLimit())
        val screen = open()

        click(screen, "Ask a parent")
        enter(screen, "DDDDDD")
        // Gives the check on the pad's own thread time to come back.
        repeat(20) { settle() }

        assertNull(find(screen, "Add time to TV time"))
        assertShown(screen, "Parent: enter your passkey.")
        assertNull(UsageRepository.get(app).today().grantMinutesByLimitId[Limit.WHOLE_TV_ID])
    }

    @Test
    fun `parent mode from the grant menu turns limits off and returns to the app`() {
        setPasskey()
        installed(GAME)
        usedUp(tvLimit())
        val screen = open()

        click(screen, "Ask a parent")
        enter(screen, PASSKEY)
        waitFor { find(screen, "Parent mode until the TV sleeps") != null }
        click(screen, "Parent mode until the TV sleeps")

        assertTrue(ParentMode.shared.active)
        assertEquals(GAME, shadowOf(app).nextStartedActivity.component?.packageName)
    }

    @Test
    fun `the service asking again for the same app keeps the passkey entry going`() {
        usedUp(tvLimit())
        val screen = open()
        click(screen, "Ask a parent")

        controller!!.newIntent(BlockActivity.intent(app, GAME))

        assertShown(screen, "Parent: enter your passkey.")
    }

    private fun tvLimit() = Limit(Limit.WHOLE_TV_ID, LimitScope.WholeTv, List(7) { 1 })

    /** Saves [limit] with all of its minute already used on [GAME]. */
    private fun usedUp(limit: Limit) {
        LimitsRepository.get(app).upsert(limit)
        UsageRepository.get(app).charge(GAME, 60)
    }

    private fun setPasskey() {
        PinRepository.guard(app).replaceRecord(PinHasher(iterations = 1_000).create(PASSKEY))
    }

    /** Makes [pkg] look installed with a launcher screen, so the block screen can hand back to it. */
    private fun installed(pkg: String) {
        val component = ComponentName(pkg, "$pkg.Main")
        val pm = shadowOf(app.packageManager)
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    private fun open(intent: Intent = BlockActivity.intent(app, GAME)): BlockActivity {
        val built = Robolectric.buildActivity(BlockActivity::class.java, intent).setup()
        controller = built
        return built.get()
    }

    /** Presses the arrows for [code] (U, D, L, R) on the pad. */
    private fun enter(screen: BlockActivity, code: String) {
        val pad = pad(screen)
        code.forEach { letter ->
            val key = when (letter) {
                'U' -> KeyEvent.KEYCODE_DPAD_UP
                'D' -> KeyEvent.KEYCODE_DPAD_DOWN
                'L' -> KeyEvent.KEYCODE_DPAD_LEFT
                else -> KeyEvent.KEYCODE_DPAD_RIGHT
            }
            pad.onKeyDown(key, KeyEvent(KeyEvent.ACTION_DOWN, key))
        }
    }

    /** The passkey is checked on the pad's own thread, so this waits for the answer to reach the screen. */
    private fun waitFor(condition: () -> Boolean) {
        repeat(200) {
            if (condition()) return
            settle()
        }
        throw AssertionError("The screen never reached the expected state")
    }

    private fun settle() {
        Thread.sleep(10)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
    }

    private fun click(screen: BlockActivity, text: String) {
        val view = find(screen, text) ?: throw AssertionError("No \"$text\" on screen")
        assertTrue("\"$text\" did nothing", view.performClick())
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun assertShown(screen: BlockActivity, text: String) {
        assertNotNull("\"$text\" is not on screen", find(screen, text))
    }

    private fun pad(screen: BlockActivity): PinPadView = all(screen.window.decorView).filterIsInstance<PinPadView>().single()

    /** A shown view with exactly [text], skipping any inside a hidden panel. */
    private fun find(screen: BlockActivity, text: String): TextView? =
        all(screen.window.decorView).filterIsInstance<TextView>().firstOrNull { it.text.toString() == text && it.isShown }

    private fun all(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()

    companion object {
        private const val GAME = "com.example.game"
        private const val PASSKEY = "UUUUUU"
    }
}
