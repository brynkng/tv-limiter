package dev.tvlimiter.domain

/**
 * What the parent is told, and agrees to, before this TV signs in to TubeGuard. Google Play asks monitoring apps
 * for a prominent disclosure with consent before any data is collected. Raise [VERSION] whenever what the TV sends
 * changes in a way a parent should hear about: a TV that agreed to an older version is asked again before it can
 * sign in.
 */
object MonitoringConsent {
    const val VERSION = 1

    const val TITLE = "Before you sign in"

    const val INTRO =
        "Signing in connects this TV to your family's TubeGuard account. From then on, TV Limiter monitors what " +
            "your children watch on YouTube here and sends it to TubeGuard, so a parent can see it on their phone."

    /** What is sent once the TV is signed in. Keep it in step with docs/privacy.md and the Data safety answers. */
    val SENT = listOf(
        "Each YouTube video watched: its title, channel and length, when it was watched, and which parts were played.",
        "For a YouTube Short: its length and one small still picture of it, which TubeGuard deletes once it has rated it.",
        "How long YouTube and its ads were on each day, for each child.",
        "Your limits, your children's names and age groups on this TV, and the names of the apps on this TV, so you can change limits from your phone.",
        "This TV's name and time zone.",
    )

    const val NOT_SENT =
        "Not sent: the parent passkey, anything else on the screen, or what is watched in other apps. " +
            "Nothing is reported while parent mode is on."

    const val CHANGE_YOUR_MIND =
        "This TV will always show that it is monitored. You can stop at any time by signing out in TV Limiter's " +
            "settings or removing the TV in the TubeGuard parent app."

    const val AGREE = "Agree and sign in"
    const val NOT_NOW = "Not now"

    /** True when this TV must show the disclosure before signing in: it never agreed, or agreed to an older text. */
    fun needed(agreedVersion: Int?): Boolean = agreedVersion == null || agreedVersion < VERSION
}

/** The "this TV is monitored" line shown on TV Limiter's own screens, as well as in the ongoing notification. */
object MonitoredNotice {
    const val TEXT = "This TV is monitored by your family's TubeGuard parent app. YouTube videos watched here are reported to a parent."

    /**
     * Shown whenever the TV is signed in to TubeGuard. It doesn't wait for notification access: the TV still
     * sends its settings and daily time without it, and a notice that is there too often is better than one missing.
     */
    fun text(signedIn: Boolean): String? = if (signedIn) TEXT else null
}
