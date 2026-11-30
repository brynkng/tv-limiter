package dev.tvlimiter.service

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import dev.tvlimiter.domain.MediaNow
import dev.tvlimiter.domain.Positions
import dev.tvlimiter.ui.PermissionStatus

/**
 * Reads what an app is playing from its media session, so a show a child may finish ends when it really ends. Android
 * only shows other apps' sessions to an app with notification access, so without it everything is [MediaNow.Unknown].
 */
object MediaPeek {
    /**
     * Whether TV Limiter can see what's playing. Only a build with a TubeGuard address (and debug builds) has the
     * notification listener, and a parent must still turn on its access.
     */
    fun seesShows(context: Context): Boolean =
        PermissionStatus.hasNotificationListener(context) && PermissionStatus.hasNotificationAccess(context)

    fun of(context: Context, packageName: String): MediaNow {
        if (!seesShows(context)) return MediaNow.Unknown
        val controllers = try {
            context.getSystemService(MediaSessionManager::class.java)?.getActiveSessions(PermissionStatus.listener(context))
        } catch (e: SecurityException) {
            null
        } ?: return MediaNow.Unknown
        val controller = controllers.firstOrNull { it.packageName == packageName && it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: return MediaNow.Idle
        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val length = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val state = controller.playbackState!!
        val position = if (length > 0) {
            Positions.now(state.position, state.lastPositionUpdateTime, state.playbackSpeed, SystemClock.elapsedRealtime(), length)
        } else {
            null
        }
        return MediaNow.Playing(title, position?.let { (length - it).coerceAtLeast(0) })
    }
}
