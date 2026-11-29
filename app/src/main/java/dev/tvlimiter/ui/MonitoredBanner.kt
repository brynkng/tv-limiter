package dev.tvlimiter.ui

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import dev.tvlimiter.R
import dev.tvlimiter.domain.MonitoredNotice
import dev.tvlimiter.service.TubeGuard

/**
 * The "this TV is monitored" line for TV Limiter's own screens, or null when the TV isn't signed in to TubeGuard.
 * On many TVs the ongoing notification only shows in a panel nobody opens, so the screens a child and a parent
 * actually see say it too.
 */
internal fun Context.monitoredBanner(): View? {
    val text = MonitoredNotice.text(TubeGuard.isConnected(this)) ?: return null
    return label(text, sizeSp = 15f, colorId = R.color.muted).apply {
        background = rounded(R.color.panel, radiusDp = 12)
        setPadding(dp(20), dp(10), dp(20), dp(10))
        // Not focusable: the D-pad skips it.
        isFocusable = false
    }
}

/** Adds the monitored line to [column] with a top margin, when there is one to show. */
internal fun Context.addMonitoredBanner(column: LinearLayout, topDp: Int) {
    monitoredBanner()?.let { column.addView(it.margins(this, top = topDp)) }
}
