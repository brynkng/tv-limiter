package dev.tvlimiter.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.serialization.Serializable

/**
 * One night's bedtime, in minutes after midnight. The night belongs to the evening it starts on: Monday's
 * bedtime starts Monday evening and ends Tuesday morning. A start before noon is after midnight, so it falls
 * on the next morning too.
 */
@Serializable
data class BedtimeWindow(val startMinute: Int, val endMinute: Int)

/**
 * When the TV locks for the night, with one window per weekday, Monday first, like the limits' table.
 * A null day has no bedtime. Bedtime starts out turned off.
 */
@Serializable
data class Bedtime(
    val windowsByDay: List<BedtimeWindow?> = List(7) { DEFAULT_WINDOW },
    val enabled: Boolean = false,
) {
    init {
        require(windowsByDay.size == 7) { "windowsByDay needs 7 entries, got ${windowsByDay.size}" }
    }

    fun windowOn(day: DayOfWeek): BedtimeWindow? = windowsByDay[day.value - 1]

    companion object {
        /** 8:00 PM to 7:00 AM. */
        val DEFAULT_WINDOW = BedtimeWindow(20 * 60, 7 * 60)
    }
}

/** A bedtime as real moments: from [start] that evening (or after midnight) until [end] the next morning. */
data class BedtimeSpan(val start: LocalDateTime, val end: LocalDateTime) {
    fun contains(moment: LocalDateTime): Boolean = !moment.isBefore(start) && moment.isBefore(end)
}

object BedtimeSchedule {
    private const val NOON = 12 * 60
    private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    /** The night that starts on [night], or null when that day has none or the window doesn't make sense. */
    fun span(window: BedtimeWindow, night: LocalDate): BedtimeSpan? {
        val startDay = if (window.startMinute >= NOON) night else night.plusDays(1)
        val start = startDay.atStartOfDay().plusMinutes(window.startMinute.toLong())
        val end = night.plusDays(1).atStartOfDay().plusMinutes(window.endMinute.toLong())
        return if (end.isAfter(start)) BedtimeSpan(start, end) else null
    }

    private fun spanOn(bedtime: Bedtime, night: LocalDate): BedtimeSpan? =
        bedtime.windowOn(night.dayOfWeek)?.let { span(it, night) }

    /** The bedtime going on at [now]: last night's, if it hasn't ended, or tonight's, if it has started. */
    fun current(bedtime: Bedtime, now: LocalDateTime): BedtimeSpan? {
        if (!bedtime.enabled) return null
        val today = now.toLocalDate()
        return listOf(today.minusDays(1), today).firstNotNullOfOrNull { night -> spanOn(bedtime, night)?.takeIf { it.contains(now) } }
    }

    /** The next bedtime that starts after [now], looking a week ahead. */
    fun next(bedtime: Bedtime, now: LocalDateTime): BedtimeSpan? {
        if (!bedtime.enabled) return null
        val today = now.toLocalDate()
        return (0L..7L).firstNotNullOfOrNull { offset -> spanOn(bedtime, today.plusDays(offset))?.takeIf { it.start.isAfter(now) } }
    }

    /** The bedtime that blocks the TV now, unless a parent let it stay on past [now]. */
    fun locking(bedtime: Bedtime, staysOnUntil: LocalDateTime?, now: LocalDateTime): BedtimeSpan? {
        val span = current(bedtime, now) ?: return null
        return if (staysOnUntil != null && now.isBefore(staysOnUntil)) null else span
    }

    /**
     * When the TV stays on until after a parent picks [choice] during [span]. Minutes go on top of any time already
     * given, and nothing goes past the morning: "Rest of tonight" is the morning itself.
     */
    fun stayOnUntil(choice: GrantChoice, span: BedtimeSpan, staysOnUntil: LocalDateTime?, now: LocalDateTime): LocalDateTime {
        val minutes = choice.minutes ?: return span.end
        val from = if (staysOnUntil != null && staysOnUntil.isAfter(now)) staysOnUntil else now
        return minOf(from.plusMinutes(minutes.toLong()), span.end)
    }

    /** "8:00 PM". */
    fun clock(minute: Int): String = CLOCK.format(LocalDate.of(2000, 1, 1).atStartOfDay().plusMinutes(minute.toLong()))

    fun clock(moment: LocalDateTime): String = CLOCK.format(moment)

    /** How bedtime stands, as the settings screen and the bedtime editor show it. */
    fun status(bedtime: Bedtime, staysOnUntil: LocalDateTime?, now: LocalDateTime): BedtimeStatus {
        if (!bedtime.enabled) return BedtimeStatus("Off", locked = false)
        current(bedtime, now)?.let { span ->
            return if (staysOnUntil != null && now.isBefore(staysOnUntil)) {
                BedtimeStatus("Staying on until ${clock(staysOnUntil)}, then locked until ${clock(span.end)}", locked = false)
            } else {
                BedtimeStatus("Locked until ${clock(span.end)}", locked = true)
            }
        }
        val next = next(bedtime, now) ?: return BedtimeStatus("No bedtime this week", locked = false)
        // The evening the night belongs to: a start after midnight still belongs to the evening before.
        val night = next.end.toLocalDate().minusDays(1)
        val whenText = when (night) {
            now.toLocalDate() -> "Tonight"
            now.toLocalDate().plusDays(1) -> "Tomorrow"
            else -> night.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)
        }
        return BedtimeStatus("$whenText ${clock(next.start)} to ${clock(next.end)}", locked = false)
    }
}

data class BedtimeStatus(val text: String, val locked: Boolean)
