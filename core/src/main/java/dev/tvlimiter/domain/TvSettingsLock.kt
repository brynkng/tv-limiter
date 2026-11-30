package dev.tvlimiter.domain

/**
 * Keeps the TV's own Settings app behind the parent passkey, so a child can't clear TV Limiter's data, force stop it
 * or turn off its permissions there.
 *
 * After the passkey, Settings stays open until something other than Settings or TV Limiter comes to the front, or the
 * screen turns off. TV Limiter counts as staying, because its passkey screen sits in front of Settings and its own
 * settings open the TV's permission screens. The unlock lives only in memory, so a restart locks Settings again.
 */
class TvSettingsLock {
    @Volatile var unlocked = false
        private set

    /** When the last unlock happened, so an app that came to the front before it doesn't lock Settings again. */
    @Volatile private var unlockedAtMs = 0L

    fun unlock(atMs: Long) {
        unlockedAtMs = atMs
        unlocked = true
    }

    fun lock() {
        unlocked = false
    }

    /**
     * Called with every app that came to the front, not only the one in front now, so a quick press of Home between
     * two tracking checks still locks Settings again.
     */
    fun onAppResumed(isSettings: Boolean, isOwnApp: Boolean, atMs: Long) {
        if (!isSettings && !isOwnApp && atMs >= unlockedAtMs) unlocked = false
    }

    /**
     * Whether to cover the app in front with the passkey screen: it is the TV's Settings, the option is on, a parent
     * passkey exists to ask for, parent mode is off and nobody has unlocked it yet.
     */
    fun covers(isSettings: Boolean, optionOn: Boolean, hasParentPasskey: Boolean, parentMode: Boolean): Boolean =
        isSettings && optionOn && hasParentPasskey && !parentMode && !unlocked

    companion object {
        /** The one lock shared by the tracking service, its passkey screen and the settings screens. */
        val shared = TvSettingsLock()

        /**
         * The TV's Settings packages: what answers "open settings" on this TV, plus the usual Android TV and Android
         * ones, since some TVs open parts of Settings from the other package.
         */
        fun settingsPackages(resolved: String?): Set<String> =
            setOfNotNull(resolved?.takeUnless { it == CHOOSER_PACKAGE }) + KNOWN_PACKAGES

        private val KNOWN_PACKAGES = setOf("com.android.tv.settings", "com.android.settings")
        private const val CHOOSER_PACKAGE = "android"
    }
}
