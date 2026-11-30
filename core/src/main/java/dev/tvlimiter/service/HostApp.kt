package dev.tvlimiter.service

import android.content.Context
import android.content.Intent

/**
 * What the app around the shared code supplies: its build settings and the screens the tracking service opens.
 * The app's Application sets [current] in onCreate, which Android runs before any service, receiver or activity.
 */
interface HostApp {
    /** The TubeGuard backend address. Empty switches every TubeGuard part off. */
    val tubeguardUrl: String

    val versionName: String

    /** Whether each screen is up now. Read from the tracking service, listener and worker threads. */
    val blockShowing: Boolean
    val whoShowing: Boolean
    val videoBlockShowing: Boolean
    val tvSettingsLockShowing: Boolean

    /** The screen that covers [packageName] when one of [profileId]'s limits runs out. */
    fun blockScreen(context: Context, packageName: String, profileId: String): Intent

    /** "Who's watching", over [coveredPackage] when an app was opened before anyone picked. */
    fun whoScreen(context: Context, coveredPackage: String?): Intent

    /** The screen that covers YouTube when a video is over the child's limits. */
    fun videoBlockScreen(context: Context): Intent

    /** The parent passkey screen that covers the TV's own Settings app. */
    fun tvSettingsLockScreen(context: Context): Intent

    /**
     * Shows a short note over whatever is playing, such as a warning that time is nearly up. It takes no focus, so
     * the show keeps playing. Safe to call from the tracking thread.
     */
    fun showTimeNotice(headline: String, detail: String?)

    companion object {
        lateinit var current: HostApp
    }
}
