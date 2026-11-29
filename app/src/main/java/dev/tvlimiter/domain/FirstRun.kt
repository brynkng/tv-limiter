package dev.tvlimiter.domain

/** Which screen opening TV Limiter's settings starts with. */
enum class FirstStep {
    /** "Sign in with TubeGuard" or "Use without an account", before a parent passkey is chosen. */
    WELCOME,

    /** Choose the parent passkey. */
    PASSKEY_SETUP,

    /** Enter the parent passkey. */
    PASSKEY_GATE,
}

object FirstRun {
    /**
     * A TV with a passkey always asks for it. A damaged passkey file also goes to the passkey screen, which
     * explains it, and never to setup, so breaking the file can't be a way to choose a new passkey.
     * The welcome screen shows once, only on a fresh TV and only in a build that has a TubeGuard address.
     * A TV that was set up before the welcome screen existed already has a passkey, so it never sees it.
     */
    fun next(hasPin: Boolean, damaged: Boolean, tubeGuardEnabled: Boolean, welcomeSeen: Boolean): FirstStep = when {
        hasPin || damaged -> FirstStep.PASSKEY_GATE
        tubeGuardEnabled && !welcomeSeen -> FirstStep.WELCOME
        else -> FirstStep.PASSKEY_SETUP
    }
}
