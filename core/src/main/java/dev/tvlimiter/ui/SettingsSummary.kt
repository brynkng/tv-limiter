package dev.tvlimiter.ui

import dev.tvlimiter.domain.LinkStatus

/** The one-line summaries on the home screen's closed sections, so a parent can see the state without opening them. */
object SettingsSummary {
    /** A summary line. [warn] makes the screen show it in the warning color, and open the section on its own. */
    data class Line(val text: String, val warn: Boolean = false)

    private const val SEPARATOR = " · "

    /** "Warnings on · Finish the show: up to 10 min" or "Warnings off · Finish the show: off". */
    fun timeUp(warningsOn: Boolean, finishShowMinutes: Int): String {
        val warnings = if (warningsOn) "Warnings on" else "Warnings off"
        val show = if (finishShowMinutes > 0) "Finish the show: up to $finishShowMinutes min" else "Finish the show: off"
        return warnings + SEPARATOR + show
    }

    /** With one profile it invites adding another. With more it counts and names them. */
    fun profiles(names: List<String>): String =
        if (names.size < 2) "Add a profile to give each child their own limits." else "${names.size} profiles: ${SignInViewModel.names(names)}"

    /** A short status for the TubeGuard section. [children] are the names the parent app has for this TV. */
    fun tubeGuard(status: LinkStatus, isConnected: Boolean, notificationAccess: Boolean, children: List<String>): Line = when {
        isConnected && !notificationAccess -> Line("Signed in, but videos can't be reported", warn = true)
        isConnected -> Line("Signed in for ${SignInViewModel.names(children)}")
        status == LinkStatus.DISCONNECTED -> Line("Signed out. This TV was removed in the parent app.", warn = true)
        else -> Line("Not signed in")
    }
}
