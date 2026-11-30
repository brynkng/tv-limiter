package dev.tvlimiter.data

import android.content.Context
import dev.tvlimiter.domain.Bedtime
import dev.tvlimiter.domain.BedtimeSchedule
import dev.tvlimiter.domain.BedtimeSpan
import dev.tvlimiter.domain.GrantChoice
import dev.tvlimiter.domain.Profiles
import java.time.Clock
import java.time.LocalDateTime
import kotlinx.serialization.Serializable

/**
 * One profile's bedtime and, apart from it, how long a parent let the TV stay on tonight. The stay-on time is
 * a moment rather than a day's grant, because a night crosses midnight.
 */
@Serializable
data class BedtimeFile(
    val bedtime: Bedtime = Bedtime(),
    /** Local date and time, such as "2026-11-29T21:15". */
    val staysOnUntil: String? = null,
)

/** The only in-memory copy of one profile's bedtime.json. Read on every tracking tick, so it stays cached. */
class BedtimeRepository(private val store: JsonFileStore<BedtimeFile>, private val clock: Clock) {
    private val lock = Any()
    private var cached: BedtimeFile? = null

    fun bedtime(): Bedtime = synchronized(lock) { current().bedtime }

    fun update(bedtime: Bedtime) = synchronized(lock) { save(current().copy(bedtime = bedtime)) }

    fun now(): LocalDateTime = LocalDateTime.now(clock)

    fun staysOnUntil(): LocalDateTime? = synchronized(lock) { current().staysOnUntil?.let(::parse) }

    /** The bedtime blocking the TV now, or null. */
    fun locking(): BedtimeSpan? = synchronized(lock) { BedtimeSchedule.locking(current().bedtime, staysOnUntil(), now()) }

    /** Lets the TV stay on past bedtime, after the parent passkey. Does nothing outside bedtime. */
    fun stayOn(choice: GrantChoice) = synchronized(lock) {
        val now = now()
        val span = BedtimeSchedule.current(current().bedtime, now) ?: return@synchronized
        val until = BedtimeSchedule.stayOnUntil(choice, span, staysOnUntil(), now)
        save(current().copy(staysOnUntil = until.toString()))
    }

    /** Takes back the time a parent let the TV stay on, so bedtime starts again now. */
    fun clearStayOn() = synchronized(lock) { save(current().copy(staysOnUntil = null)) }

    /** Replaces the bedtime outright, as when a new profile starts from a copy of the shared one. */
    fun replace(bedtime: Bedtime) = synchronized(lock) { save(BedtimeFile(bedtime)) }

    private fun parse(text: String): LocalDateTime? = try {
        LocalDateTime.parse(text)
    } catch (e: java.time.format.DateTimeParseException) {
        null
    }

    private fun current(): BedtimeFile = cached ?: store.read().also { cached = it }

    private fun save(file: BedtimeFile) {
        store.write(file)
        cached = file
    }

    companion object {
        private val instances = mutableMapOf<String, BedtimeRepository>()

        /** The bedtime of [profileId]; the shared profile's is bedtime.json next to limits.json. */
        fun get(context: Context, profileId: String = Profiles.DEFAULT_ID): BedtimeRepository = synchronized(instances) {
            instances.getOrPut(profileId) {
                val file = Profiles.dataFile(context.applicationContext.filesDir, profileId, "bedtime.json")
                BedtimeRepository(JsonFileStore(file, BedtimeFile.serializer()) { BedtimeFile() }, Clock.systemDefaultZone())
            }
        }

        fun forget(profileId: String) = synchronized(instances) { instances.remove(profileId) }
    }
}
