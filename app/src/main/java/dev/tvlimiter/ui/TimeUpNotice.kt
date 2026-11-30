package dev.tvlimiter.ui

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import dev.tvlimiter.R

/**
 * A small notice in the top corner over whatever is playing, for a few seconds. It takes no focus and no presses, so
 * the show keeps playing and the remote keeps working. It uses the same "display over other apps" permission as the
 * block screen. The tracking service shows it through HostApp.
 */
class TimeUpNotice(context: Context) {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var shown: View? = null
    private val hide = Runnable { remove() }

    /** Shows [headline] and an optional [detail], replacing any notice already up. Safe to call from any thread. */
    fun show(headline: String, detail: String?) {
        main.post {
            if (!Settings.canDrawOverlays(context)) return@post
            remove()
            val view = context.column().apply {
                background = context.rounded(R.color.panel, radiusDp = 16, strokeColorId = R.color.accent)
                setPadding(context.dp(28), context.dp(18), context.dp(28), context.dp(20))
                addView(context.label(headline, sizeSp = 22f, weight = Weight.MEDIUM))
                detail?.let { addView(context.label(it, sizeSp = 16f, colorId = R.color.muted)) }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = context.dp(48)
                y = context.dp(36)
            }
            try {
                context.getSystemService(WindowManager::class.java).addView(view, params)
                shown = view
                main.postDelayed(hide, SHOWN_FOR_MS)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not show the time notice", e)
            }
        }
    }

    private fun remove() {
        main.removeCallbacks(hide)
        val view = shown ?: return
        shown = null
        runCatching { context.getSystemService(WindowManager::class.java).removeView(view) }
    }

    companion object {
        private const val SHOWN_FOR_MS = 8_000L
        private const val TAG = "TimeUpNotice"
    }
}
