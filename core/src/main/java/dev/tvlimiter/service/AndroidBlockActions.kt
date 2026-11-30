package dev.tvlimiter.service

import android.content.Context
import dev.tvlimiter.domain.BlockActions
import dev.tvlimiter.domain.BlockedVideo

/** Pauses YouTube through its media session and covers it with the app's video block screen. Safe to call from any thread. */
class AndroidBlockActions(private val context: Context) : BlockActions {
    override fun pause() {
        WatchListener.running?.pauseYouTube()
    }

    override fun show(video: BlockedVideo) {
        context.startActivity(HostApp.current.videoBlockScreen(context))
    }

    override fun isShowing(): Boolean = HostApp.current.videoBlockShowing
}
