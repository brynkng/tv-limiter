package dev.tvlimiter.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import dev.tvlimiter.R
import dev.tvlimiter.data.BedtimeRepository
import dev.tvlimiter.data.ProfilesRepository
import dev.tvlimiter.domain.Bedtime
import dev.tvlimiter.domain.BedtimeSchedule
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * Edits one profile's bedtime in the same weekday table as a limit: one row per night, each with a bedtime and
 * a wake-up time. Left and right change the selected time, OK switches between the two. Every change is saved at once.
 */
class BedtimeEditorActivity : GuardedActivity() {
    private lateinit var content: LinearLayout
    private lateinit var state: BedtimeEditorState
    private val bedtimeValues = mutableListOf<TextView>()
    private val wakeUpValues = mutableListOf<TextView>()
    private var enableButton: Button? = null
    private var statusLine: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = scrollScreen()
    }

    override fun onUnlockedResume() {
        state = BedtimeEditorState(repo().bedtime().windowsByDay)
        build()
    }

    private fun repo() = BedtimeRepository.get(this, profileId)

    private fun build() {
        content.removeAllViews()
        bedtimeValues.clear()
        wakeUpValues.clear()
        val repo = repo()
        val today = repo.now().dayOfWeek

        content.addView(label("Bedtime", sizeSp = 34f, bold = true))
        statusLine = label("", sizeSp = 20f, colorId = R.color.muted)
        content.addView(statusLine?.margins(this, top = 6))
        repo.staysOnUntil()?.takeIf { it.isAfter(repo.now()) }?.let { stayOnRow(BedtimeSchedule.clock(it)) }

        content.addView(
            label(
                "When the TV locks each night for ${whose()}, and when it unlocks the next morning. Left and right change the " +
                    "selected time by 15 minutes, and OK switches between bedtime and wake-up. Earlier than 4:00 PM means no bedtime that night.",
                sizeSp = 15f,
                colorId = R.color.muted,
            ).margins(this, top = 20),
        )
        val header = row().apply { setPadding(dp(24), 0, dp(24), 0) }
        header.addView(label("Night", sizeSp = 15f, colorId = R.color.muted), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(label("Bedtime", sizeSp = 15f, colorId = R.color.muted).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(260), -2))
        header.addView(label("Wake up", sizeSp = 15f, colorId = R.color.muted).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(260), -2))
        content.addView(header.fullWidth(this, top = 12))

        var firstNight: LinearLayout? = null
        DayOfWeek.entries.forEachIndexed { index, day ->
            val row = nightRow(index, day, isToday = day == today)
            content.addView(row.fullWidth(this, top = if (index == 0) 8 else 6))
            if (firstNight == null) firstNight = row
        }

        val copies = row().apply { clipChildren = false }
        copies.addView(tvButton("Copy Monday to every night") { state.copyMondayToAllDays(); save() }.margins(this, end = 12))
        copies.addView(tvButton("Copy Monday to weeknights") { state.copyMondayToWeekdays(); save() }.margins(this, end = 12))
        copies.addView(tvButton("Copy Saturday to Sunday") { state.copySaturdayToWeekend(); save() })
        content.addView(copies.margins(this, top = 28))

        enableButton = tvButton("") { update { it.copy(enabled = !it.enabled) } }
        content.addView(enableButton?.margins(this, top = 12))
        refresh(repo.bedtime())
        firstNight?.requestFocus()
    }

    /** "Staying on until 9:15 PM" with a button that ends it, so bedtime starts again now. */
    private fun stayOnRow(until: String) {
        val row = row().apply {
            background = rounded(R.color.bg, radiusDp = 16, strokeColorId = R.color.panel_raised)
            clipChildren = false
            setPadding(dp(24), dp(12), dp(12), dp(12))
        }
        row.addView(label("You let the TV stay on until $until.", sizeSp = 18f), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(
            tvButton("Start bedtime now") {
                repo().clearStayOn()
                build()
            },
        )
        content.addView(row.fullWidth(this, top = 20))
    }

    private fun nightRow(index: Int, day: DayOfWeek, isToday: Boolean): LinearLayout {
        val row = focusRow { state.switchSide(); refresh(repo().bedtime()) }.apply { setPadding(dp(24), dp(10), dp(24), dp(10)) }
        val name = day.getDisplayName(TextStyle.FULL, Locale.getDefault()) + if (isToday) " (tonight)" else ""
        row.addView(label(name, sizeSp = 20f, weight = if (isToday) Weight.SEMIBOLD else Weight.REGULAR), LinearLayout.LayoutParams(0, -2, 1f))
        val bedtime = label("", sizeSp = 20f, weight = Weight.MEDIUM).apply { gravity = Gravity.END }
        row.addView(bedtime, LinearLayout.LayoutParams(dp(260), -2))
        val wakeUp = label("", sizeSp = 20f, weight = Weight.MEDIUM).apply { gravity = Gravity.END }
        row.addView(wakeUp, LinearLayout.LayoutParams(dp(260), -2))
        bedtimeValues += bedtime
        wakeUpValues += wakeUp
        row.setOnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> state.left(index)
                KeyEvent.KEYCODE_DPAD_RIGHT -> state.right(index)
                else -> return@setOnKeyListener false
            }
            save()
            true
        }
        return row
    }

    private fun save() = update { it.copy(windowsByDay = state.windows) }

    private fun update(change: (Bedtime) -> Bedtime) {
        val repo = repo()
        val updated = change(repo.bedtime())
        repo.update(updated)
        refresh(updated)
    }

    private fun refresh(bedtime: Bedtime) {
        val editingBedtime = state.side == BedtimeEditorState.Side.BEDTIME
        state.windows.forEachIndexed { index, window ->
            val off = window == null
            bedtimeValues[index].text = arrows(BedtimeEditorState.describeBedtime(window), editingBedtime)
            bedtimeValues[index].setTextColor(color(if (off || !editingBedtime) R.color.muted else R.color.text))
            wakeUpValues[index].text = arrows(BedtimeEditorState.describeWakeUp(window), !editingBedtime && !off)
            wakeUpValues[index].setTextColor(color(if (off || editingBedtime) R.color.muted else R.color.text))
        }
        enableButton?.text = if (bedtime.enabled) "Turn bedtime off" else "Turn bedtime on"
        val repo = repo()
        val status = BedtimeSchedule.status(bedtime, repo.staysOnUntil(), repo.now())
        statusLine?.text = status.text
        statusLine?.setTextColor(color(if (status.locked) R.color.warn else R.color.muted))
    }

    /** The selected time gets the arrows, so the parent can see which one left and right change. */
    private fun arrows(text: String, selected: Boolean) = if (selected) "‹  $text  ›" else text

    /** The child's name in profiles mode; "your child" for the shared profile. */
    private fun whose(): String = ProfilesRepository.get(this).current().find(profileId)?.name ?: "your child"

    companion object {
        fun intent(context: Context, profileId: String): Intent =
            Intent(context, BedtimeEditorActivity::class.java).withProfile(profileId)
    }
}
