package dev.tvlimiter.ui

import dev.tvlimiter.domain.Bedtime
import dev.tvlimiter.domain.BedtimeSchedule
import dev.tvlimiter.domain.BedtimeWindow

/**
 * The seven nights being edited, Monday first. Each night has a bedtime and a wake-up time, and OK switches
 * which of the two left and right change, by 15 minutes. Bedtime runs from 4:00 PM to 3:00 AM, and stepping
 * it earlier than 4:00 PM means no bedtime that night. Wake-up runs from 4:00 AM to noon.
 */
class BedtimeEditorState(windows: List<BedtimeWindow?>) {
    enum class Side { BEDTIME, WAKE_UP }

    private val nights = windows.toMutableList()

    val windows: List<BedtimeWindow?> get() = nights.toList()

    /** Which time left and right change. The same for every night, so moving up and down keeps the column. */
    var side = Side.BEDTIME
        private set

    fun switchSide() {
        side = if (side == Side.BEDTIME) Side.WAKE_UP else Side.BEDTIME
    }

    fun right(day: Int) = step(day, +STEP)

    fun left(day: Int) = step(day, -STEP)

    private fun step(day: Int, by: Int) {
        val window = nights[day]
        if (window == null) {
            // Either arrow on a night with no bedtime starts it at the usual time.
            nights[day] = Bedtime.DEFAULT_WINDOW
            return
        }
        nights[day] = when (side) {
            Side.BEDTIME -> {
                val next = evening(window.startMinute) + by
                if (next < EARLIEST_BEDTIME) null else window.copy(startMinute = minOf(next, LATEST_BEDTIME) % DAY)
            }
            Side.WAKE_UP -> window.copy(endMinute = (window.endMinute + by).coerceIn(EARLIEST_WAKE_UP, LATEST_WAKE_UP))
        }
    }

    fun copyMondayToAllDays() {
        for (day in 1..6) nights[day] = nights[0]
    }

    fun copyMondayToWeekdays() {
        for (day in 1..4) nights[day] = nights[0]
    }

    fun copySaturdayToWeekend() {
        nights[6] = nights[5]
    }

    companion object {
        const val STEP = 15
        private const val DAY = 24 * 60

        /** 4:00 PM to 3:00 AM, counted on from the evening so that after midnight comes after 11:45 PM. */
        private const val EARLIEST_BEDTIME = 16 * 60
        private const val LATEST_BEDTIME = DAY + 3 * 60
        private const val EARLIEST_WAKE_UP = 4 * 60
        private const val LATEST_WAKE_UP = 12 * 60

        private fun evening(minute: Int): Int = if (minute < 12 * 60) minute + DAY else minute

        fun describeBedtime(window: BedtimeWindow?): String = window?.let { BedtimeSchedule.clock(it.startMinute) } ?: "No bedtime"

        fun describeWakeUp(window: BedtimeWindow?): String = window?.let { BedtimeSchedule.clock(it.endMinute) } ?: "–"
    }
}
