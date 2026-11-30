package dev.tvlimiter.data

import android.content.Intent
import android.content.pm.PackageManager

/** The apps a limit can name, and their names as the launcher shows them. */
object InstalledApps {
    /** Packages with a launcher icon on a TV or a phone, leaving out [ownPackage]. */
    fun launchablePackages(pm: PackageManager, ownPackage: String): Set<String> =
        listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
            .flatMap { category -> pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0) }
            .map { it.activityInfo.packageName }
            .filter { it != ownPackage }
            .toSet()

    /** The app's name, or [packageName] when it is no longer installed. */
    fun label(pm: PackageManager, packageName: String): String = try {
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        packageName
    }
}
