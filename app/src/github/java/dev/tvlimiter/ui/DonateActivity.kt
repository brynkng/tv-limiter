package dev.tvlimiter.ui

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import dev.tvlimiter.BuildConfig
import dev.tvlimiter.R

/** Shows a QR code for the Venmo donation link, since a TV can't open the link itself. */
class DonateActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = column(Gravity.CENTER_HORIZONTAL)
        content.addView(label("Support TV Limiter", sizeSp = 34f, bold = true))
        content.addView(
            label(
                "TV Limiter is free and open source. If it helps your family, you can leave a tip on Venmo. Scan the code with your phone's camera.",
                sizeSp = 18f,
                colorId = R.color.muted,
            ).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(dp(640), -2).apply { topMargin = dp(12) },
        )
        val size = Qr.outerSize(this)
        content.addView(Qr.view(this, BuildConfig.DONATE_URL), LinearLayout.LayoutParams(size, size).apply { topMargin = dp(28) })
        content.addView(label("venmo.com/u/bk.ceramics", sizeSp = 18f, weight = Weight.MEDIUM).margins(this, top = 16))
        content.addView(tvButton("Done") { finish() }.margins(this, top = 28))
        setContentView(
            FrameLayout(this).apply {
                setBackgroundColor(color(R.color.bg))
                addView(content, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            },
        )
    }
}
