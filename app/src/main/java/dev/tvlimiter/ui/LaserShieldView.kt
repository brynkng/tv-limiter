package dev.tvlimiter.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import dev.tvlimiter.R
import dev.tvlimiter.domain.LaserBolt
import dev.tvlimiter.domain.LaserShield

/**
 * Lasers bouncing off a shield around the passkey circles, shown while a passkey is checked. It uses only plain lines
 * and arcs with no blur, and makes no objects while drawing, so it stays smooth on a TV's slow processor.
 */
internal class LaserShieldView(context: Context) : View(context) {
    private val unit = context.dp(1).toFloat()
    private val shield = LaserShield(radiusX = 168 * unit, radiusY = 34 * unit)
    private val oval = RectF(-168 * unit, -34 * unit, 168 * unit, 34 * unit)
    private val shieldColor = context.color(R.color.accent)
    private val laserColors = intArrayOf(context.color(R.color.chart_2), context.color(R.color.chart_3), context.color(R.color.chart_4))
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var startedAt = 0L

    /** Whether it is on now. */
    var running = false
        private set

    init {
        visibility = INVISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    val shownMs: Long get() = if (running) SystemClock.uptimeMillis() - startedAt else 0

    /** Does nothing when animations are turned off in the TV's settings. */
    fun start() {
        if (running || !ValueAnimator.areAnimatorsEnabled()) return
        animate().cancel()
        startedAt = SystemClock.uptimeMillis()
        running = true
        alpha = 0f
        visibility = VISIBLE
        animate().alpha(1f).setDuration(FADE_MILLIS).start()
        invalidate()
    }

    fun stop() {
        if (!running) return
        running = false
        animate().cancel()
        visibility = INVISIBLE
    }

    override fun onDraw(canvas: Canvas) {
        if (!running) return
        val elapsed = SystemClock.uptimeMillis() - startedAt
        canvas.translate(width / 2f, height / 2f)
        paint.style = Paint.Style.FILL
        ink(shieldColor, 0.08f)
        canvas.drawOval(oval, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2 * unit
        ink(shieldColor, 0.55f)
        canvas.drawOval(oval, paint)
        for (i in shield.bolts.indices) {
            val bolt = shield.bolts[i]
            val flight = LaserShield.flightMs(bolt, elapsed) ?: continue
            drawBolt(canvas, bolt, flight, laserColors[i % laserColors.size])
            if (flight >= LaserShield.IN_MS) drawRipple(canvas, bolt, (flight - LaserShield.IN_MS) / LaserShield.OUT_MS.toFloat())
        }
        postInvalidateOnAnimation()
    }

    private fun drawBolt(canvas: Canvas, bolt: LaserBolt, flight: Long, color: Int) {
        val arriving = flight < LaserShield.IN_MS
        val part = if (arriving) flight / LaserShield.IN_MS.toFloat() else (flight - LaserShield.IN_MS) / LaserShield.OUT_MS.toFloat()
        val head = if (arriving) (part - 1) * IN_DP * unit else part * OUT_DP * unit
        val tail = head - LENGTH_DP * unit
        val strength = if (arriving) (part * 3).coerceAtMost(1f) else 1 - part
        // A wide faint line under a thin bright one looks like a glow without a blur.
        bend(canvas, bolt, tail, head, 9 * unit, color, 0.22f * strength)
        bend(canvas, bolt, tail, head, 3 * unit, color, strength)
    }

    /** The bolt from [tail] to [head], in two pieces while it is going around the bounce. */
    private fun bend(canvas: Canvas, bolt: LaserBolt, tail: Float, head: Float, stroke: Float, color: Int, strength: Float) {
        paint.strokeWidth = stroke
        ink(color, strength)
        if (tail < 0) {
            val end = head.coerceAtMost(0f)
            canvas.drawLine(bolt.x(tail), bolt.y(tail), bolt.x(end), bolt.y(end), paint)
        }
        if (head > 0) {
            val start = tail.coerceAtLeast(0f)
            canvas.drawLine(bolt.x(start), bolt.y(start), bolt.x(head), bolt.y(head), paint)
        }
    }

    /** A soft ring that grows and fades where a bolt hit. */
    private fun drawRipple(canvas: Canvas, bolt: LaserBolt, part: Float) {
        paint.strokeWidth = 2 * unit
        ink(shieldColor, 0.7f * (1 - part))
        canvas.drawCircle(bolt.hitX, bolt.hitY, (4 + 16 * part) * unit, paint)
    }

    private fun ink(color: Int, strength: Float) {
        paint.color = color
        paint.alpha = (Color.alpha(color) * strength).toInt().coerceIn(0, 255)
    }

    companion object {
        const val WIDTH_DP = 700
        const val HEIGHT_DP = 180
        private const val IN_DP = 170
        private const val OUT_DP = 120
        private const val LENGTH_DP = 46
        private const val FADE_MILLIS = 120L
    }
}
