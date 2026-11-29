package dev.tvlimiter.domain

/**
 * Parent mode: nothing is counted or blocked until the screensaver starts or the TV goes to sleep. It lives only in
 * memory, so a restart of the app always ends it rather than leaving the TV unlimited.
 *
 * Starting or ending it also forgets who was watching. Otherwise a child picked before parent mode would be charged
 * again as soon as a parent turned it off, and the TV would not ask who is watching.
 */
class ParentMode(private val viewer: Viewer = Viewer()) {
    @Volatile var active = false
        private set

    fun start() {
        viewer.end()
        active = true
    }

    fun end() {
        viewer.end()
        active = false
    }

    companion object {
        /** The one switch shared by the block screen, the settings and the tracking service. */
        val shared = ParentMode(Viewer.shared)
    }
}
