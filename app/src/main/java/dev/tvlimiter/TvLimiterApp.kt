package dev.tvlimiter

import android.app.Application
import android.content.Context
import android.content.Intent
import dev.tvlimiter.service.HostApp
import dev.tvlimiter.ui.BlockActivity
import dev.tvlimiter.ui.TimeUpNotice
import dev.tvlimiter.ui.TvSettingsLockActivity
import dev.tvlimiter.ui.VideoBlockActivity
import dev.tvlimiter.ui.WhoActivity

/** The TV app: tells the shared code its build settings and which TV screens to open. */
class TvLimiterApp : Application(), HostApp {
    override fun onCreate() {
        super.onCreate()
        HostApp.current = this
    }

    override val tubeguardUrl: String get() = BuildConfig.TUBEGUARD_URL
    override val versionName: String get() = BuildConfig.VERSION_NAME

    override val blockShowing: Boolean get() = BlockActivity.visible
    override val whoShowing: Boolean get() = WhoActivity.visible
    override val videoBlockShowing: Boolean get() = VideoBlockActivity.visible
    override val tvSettingsLockShowing: Boolean get() = TvSettingsLockActivity.visible

    override fun blockScreen(context: Context, packageName: String, profileId: String): Intent =
        BlockActivity.intent(context, packageName, profileId)

    override fun whoScreen(context: Context, coveredPackage: String?): Intent = WhoActivity.intent(context, coveredPackage)

    override fun videoBlockScreen(context: Context): Intent = VideoBlockActivity.intent(context)

    override fun tvSettingsLockScreen(context: Context): Intent = TvSettingsLockActivity.intent(context)

    private val timeNotice by lazy { TimeUpNotice(this) }

    override fun showTimeNotice(headline: String, detail: String?) = timeNotice.show(headline, detail)
}
