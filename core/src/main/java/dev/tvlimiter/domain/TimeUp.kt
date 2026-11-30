package dev.tvlimiter.domain

import java.time.Duration
import java.time.LocalDateTime

/**
 * What will cover the app next, and how soon. [key] names this one run of the clock: it changes with the day, with
 * time a parent adds, and with each night, so a warning or a chance to finish a show comes once for each.
 */
data class Upcoming(val key: String, val secondsLeft: Long, val isBedtime: Boolean, val limit: Limit?)

/** Works out what blocks the app next, for the warnings and for finishing a show. */
object TimeUp {

    /** The key of a limit that ran out or will run out, with today's date and the time added to it. */
    fun limitKey(limit: Limit, usage: DayUsage): String =
        "limit:${limit.id}:${usage.date}:${usage.grantMinutesByLimitId[limit.id] ?: 0}"

    /** The key of the night that locks at [start], with any time a parent let the TV stay on. */
    fun bedtimeKey(start: LocalDateTime, staysOnUntil: LocalDateTime?): String = "bed:$start:${staysOnUntil ?: ""}"

    /**
     * The key of the run of the clock that blocks [profileId] now: tonight's bedtime when it is locking, else the
     * limit that ran out, else null. The tracking service and the block screen both use it, so they agree on which
     * run a finished show belongs to.
     */
    fun runKey(profileId: String, night: BedtimeSpan?, staysOnUntil: LocalDateTime?, limit: Limit?, usage: DayUsage): String? = when {
        night != null -> "$profileId:${bedtimeKey(night.start, staysOnUntil)}"
        limit != null -> "$profileId:${limitKey(limit, usage)}"
        else -> null
    }

    /**
     * The soonest block coming for the app: the covering limit with the least time left, or bedtime, whichever is
     * sooner. Null when nothing will block it today, or when something already does.
     */
    fun next(evaluation: Evaluation, usage: DayUsage, bedtime: Bedtime, staysOnUntil: LocalDateTime?, now: LocalDateTime): Upcoming? {
        if (evaluation.blocking != null) return null
        val limit = evaluation.covering
            .filter { it.remainingSeconds != null }
            .sortedWith(compareBy<LimitStatus> { it.remainingSeconds }.thenBy { it.limit.isWholeTv })
            .firstOrNull()
            ?.let { Upcoming(limitKey(it.limit, usage), it.remainingSeconds!!, isBedtime = false, limit = it.limit) }
        val night = bedtimeUpcoming(bedtime, staysOnUntil, now)
        return listOfNotNull(limit, night).minByOrNull { it.secondsLeft }
    }

    private fun bedtimeUpcoming(bedtime: Bedtime, staysOnUntil: LocalDateTime?, now: LocalDateTime): Upcoming? {
        // During a night a parent let the TV stay on, bedtime comes back when that time is up.
        BedtimeSchedule.current(bedtime, now)?.let { span ->
            if (staysOnUntil == null || !now.isBefore(staysOnUntil)) return null
            return Upcoming(bedtimeKey(span.start, staysOnUntil), Duration.between(now, staysOnUntil).seconds, isBedtime = true, limit = null)
        }
        val span = BedtimeSchedule.next(bedtime, now) ?: return null
        return Upcoming(bedtimeKey(span.start, null), Duration.between(now, span.start).seconds, isBedtime = true, limit = null)
    }
}

/**
 * Decides when to warn that time is nearly up: once each as 10, 5 and 1 minutes are left. Opening an app with 3
 * minutes left warns once right away, then again at 1 minute. Kept in memory only, so a restart can repeat a warning.
 */
class Warnings {
    private val warned = HashMap<String, Long>()

    /** The minutes to announce now for [upcoming], or null when there's nothing new to say. */
    @Synchronized fun check(upcoming: Upcoming): Long? {
        val seconds = upcoming.secondsLeft
        if (seconds <= 0) return null
        val step = THRESHOLDS.filter { seconds <= it }.minOrNull() ?: return null
        val last = warned[upcoming.key]
        if (last != null && step >= last) return null
        if (warned.size > MAX_KEYS) warned.clear()
        warned[upcoming.key] = step
        return (seconds + 59) / 60
    }

    companion object {
        val THRESHOLDS = listOf(10 * 60L, 5 * 60L, 60L)
        private const val MAX_KEYS = 100
    }
}

/** What a media session says about the app in front, if TV Limiter can see it. */
sealed interface MediaNow {
    /** No notification access, so nothing is known. */
    data object Unknown : MediaNow

    /** The app has nothing playing. */
    data object Idle : MediaNow

    /** [remainingMs] is null when the app doesn't say how long the item is. */
    data class Playing(val title: String, val remainingMs: Long?) : MediaNow
}

/**
 * A show the time cap cut off while it still had time left. [remainingMs] is what the show had left at that moment.
 * The block screen reads it to offer "Ask to finish the show".
 */
data class Unfinished(val key: String, val packageName: String, val title: String?, val remainingMs: Long) {
    /** The minutes to ask a parent for: what is left, rounded up, at least 1 and at most [FinishShowAsk.MAX_MINUTES]. */
    val askMinutes: Int get() = ((remainingMs + 59_999) / 60_000).coerceIn(1L, FinishShowAsk.MAX_MINUTES.toLong()).toInt()
}

enum class GraceStep {
    /** Block now. */
    BLOCK,

    /** A chance to finish the show just began. */
    STARTED,

    /** Still finishing the show. */
    CONTINUING,
}

/**
 * Lets a child finish the show that was on when time ran out, for up to the minutes a parent chose. It ends at that
 * cap, when they leave the app, when a different show or episode starts, or when nothing has played for a minute.
 * When the app says how long the show has left and it ends sooner, that is the end, plus a little for the credits.
 * Without notification access only the cap and leaving the app end it. Each run of the clock gets one chance:
 * reopening the app after it ended blocks at once. Kept in memory only.
 *
 * When the cap, not the show, ends the chance and the show still had more than the credits time left, it is kept as
 * [unfinished] so the block screen can ask a parent for the rest. A parent's yes comes back as [extend]. That is the
 * run's one extra chance: when it ends, nothing more is offered.
 */
class ShowEnding {
    private data class Grace(
        val key: String,
        val packageName: String,
        val deadlineMs: Long,
        val title: String?,
        val lastPlayingMs: Long?,
    )

    private var active: Grace? = null
    private val finished = LinkedHashSet<String>()
    private val unfinished = LinkedHashMap<String, Unfinished>()
    private val extended = LinkedHashSet<String>()

    /** How the chance in progress ends, for the notice: the time it ends at, in the same clock as [nowMs]. */
    @get:Synchronized val deadlineMs: Long? get() = active?.deadlineMs

    /** The show the cap cut off in run [key], or null when there is none or a parent's extra time already ran. */
    @Synchronized fun unfinished(key: String): Unfinished? = unfinished[key]

    /**
     * A parent said yes: lets the show of run [key] play on for [minutes] more, plus the credits, from [nowMs]. The
     * usual endings still apply: a different show, leaving the app, nothing playing for a minute, or the show's own
     * end. It is the run's last chance, so the run is not offered again.
     */
    @Synchronized fun extend(key: String, packageName: String, title: String?, minutes: Int, nowMs: Long) {
        if (minutes <= 0) return
        active?.takeIf { it.key != key }?.let { finish(it.key) }
        finished -= key
        unfinished -= key
        if (extended.size > MAX_KEYS) extended.remove(extended.first())
        extended += key
        active = Grace(key, packageName, nowMs + minutes * 60_000L + CREDITS_MS, title?.takeIf { it.isNotBlank() }, nowMs)
    }

    /** Forgets everything. For tests that share the one instance. */
    @Synchronized fun clear() {
        active = null
        finished.clear()
        unfinished.clear()
        extended.clear()
    }

    @Synchronized fun decide(key: String, packageName: String, nowMs: Long, graceMinutes: Int, media: MediaNow): GraceStep {
        if (graceMinutes <= 0 || key in finished) return GraceStep.BLOCK
        val current = active
        if (current == null || current.key != key) {
            current?.let { finish(it.key) }
            var deadline = nowMs + graceMinutes * 60_000L
            val playing = media as? MediaNow.Playing
            playing?.remainingMs?.let { deadline = minOf(deadline, nowMs + it + CREDITS_MS) }
            active = Grace(key, packageName, deadline, playing?.title?.takeIf { it.isNotBlank() }, if (playing != null) nowMs else null)
            return GraceStep.STARTED
        }
        if (packageName != current.packageName) return block(current)
        if (nowMs >= current.deadlineMs) return block(current, media)
        return when (media) {
            MediaNow.Unknown -> GraceStep.CONTINUING
            MediaNow.Idle -> {
                val stoppedFor = current.lastPlayingMs?.let { nowMs - it }
                if (stoppedFor != null && stoppedFor >= STOPPED_MS) block(current) else GraceStep.CONTINUING
            }
            is MediaNow.Playing -> {
                // Items load untitled for a moment, so a blank title says nothing about a new show.
                val title = media.title.takeIf { it.isNotBlank() }
                if (title != null && current.title != null && title != current.title) return block(current)
                val deadline = media.remainingMs?.let { minOf(current.deadlineMs, nowMs + it + CREDITS_MS) } ?: current.deadlineMs
                active = current.copy(deadlineMs = deadline, title = current.title ?: title, lastPlayingMs = nowMs)
                GraceStep.CONTINUING
            }
        }
    }

    /**
     * Ends the chance in progress once [packageName] is in front instead of the show's app. The tracking service calls
     * this every tick, since it never asks [decide] while the home screen or another uncounted app is in front.
     */
    @Synchronized fun onForeground(packageName: String?) {
        val current = active ?: return
        if (packageName != null && packageName != current.packageName) finish(current.key)
    }

    /** Ends the chance. [capped] is the media when the cap ran out, so a show left unfinished can be noted. */
    private fun block(grace: Grace, capped: MediaNow? = null): GraceStep {
        finish(grace.key)
        if (capped != null) noteUnfinished(grace, capped)
        return GraceStep.BLOCK
    }

    /** Notes the show when the cap ended it with more than the credits time left and it is still the same show. */
    private fun noteUnfinished(grace: Grace, media: MediaNow) {
        if (grace.key in extended) return
        val playing = media as? MediaNow.Playing ?: return
        val left = playing.remainingMs ?: return
        if (left <= CREDITS_MS) return
        val title = playing.title.takeIf { it.isNotBlank() }
        if (title != null && grace.title != null && title != grace.title) return
        if (unfinished.size > MAX_KEYS) unfinished.remove(unfinished.keys.first())
        unfinished[grace.key] = Unfinished(grace.key, grace.packageName, grace.title ?: title, left)
    }

    private fun finish(key: String) {
        active = null
        if (finished.size > MAX_KEYS) finished.remove(finished.first())
        finished += key
    }

    companion object {
        /** The one instance, shared by the tracking service and the block screen. */
        val shared = ShowEnding()

        const val CREDITS_MS = 30_000L
        const val STOPPED_MS = 60_000L
        private const val MAX_KEYS = 100

        /** The choices a parent cycles through on the settings screen, in minutes. 0 is off. */
        val CHOICES = listOf(0, 5, 10, 15, 20, 30)

        fun nextChoice(current: Int): Int = CHOICES.getOrElse(CHOICES.indexOf(current) + 1) { CHOICES.first() }
    }
}

/** The words on the notice that appears over the app. */
object TimeUpWords {
    fun minutes(n: Long): String = if (n == 1L) "1 minute" else "$n minutes"

    /** "5 minutes of YouTube left today", "Bedtime in 1 minute". */
    fun warning(minutesLeft: Long, upcoming: Upcoming, appName: String): String = when {
        upcoming.isBedtime -> "Bedtime in ${minutes(minutesLeft)}"
        upcoming.limit?.isWholeTv == true -> "${minutes(minutesLeft)} of TV time left today"
        else -> "${minutes(minutesLeft)} of $appName left today"
    }

    /**
     * The second line of a warning, when a parent lets shows finish. [seesShow] is whether TV Limiter can see what's
     * playing (notification access), so it knows when a show ends; without it, the extra time is a fixed amount.
     */
    fun warningDetail(graceMinutes: Int, seesShow: Boolean): String? = when {
        graceMinutes <= 0 -> null
        seesShow -> "When time is up, you can finish the show you're watching."
        else -> "When time is up, you get ${minutes(graceMinutes.toLong())} more to finish."
    }

    fun graceHeadline(isBedtime: Boolean): String = if (isBedtime) "It's bedtime. You can finish this show." else "Time's up. You can finish this show."

    /** "The TV locks when it ends, or in 10 minutes at the most." */
    fun graceDetail(minutesLeft: Long, seesShow: Boolean): String =
        if (seesShow) "The TV locks when it ends, or in ${minutes(minutesLeft)} at the most." else "The TV locks in ${minutes(minutesLeft)}."

    /** What the "Finish the show" setting does, on the settings screen. */
    fun setting(graceMinutes: Int, seesShow: Boolean): String = when {
        graceMinutes <= 0 -> "The app is covered as soon as time runs out, even in the middle of a show."
        seesShow -> "When time runs out, the show that's on can finish. The TV locks when it ends, when another starts, or after $graceMinutes minutes."
        else -> "When time runs out, the show that's on gets $graceMinutes more minutes. The TV locks when they're up or when your child leaves the app."
    }
}
