package dev.tvlimiter.domain

import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.serialization.Serializable

/**
 * The parent's recovery codes, kept only as hashes. All codes share one salt, so checking an entry hashes it once
 * however many codes are left. Wrong entries lock entry for a minute after five in a row, the same as the passkey,
 * but counted separately, so a child locking the passkey out can't also block a parent's recovery code.
 */
@Serializable
data class RecoveryRecord(
    val salt: String,
    val iterations: Int,
    /** One hash per code that is not used yet. A code is removed as soon as it works. */
    val hashes: List<String>,
    val failures: Int = 0,
    /** Elapsed-realtime millis when the current lockout began, or null when not locked. */
    val lockStartedAt: Long? = null,
)

interface RecoveryStore {
    fun load(): RecoveryRecord?
    fun save(record: RecoveryRecord)
}

/**
 * Recovery codes for a forgotten parent passkey. Each is a long run of arrows, so it is entered on the same pad as the
 * passkey, and works once. A right code lets the parent choose a new passkey or open the settings.
 */
class RecoveryGuard(
    private val store: RecoveryStore,
    private val hasher: PinHasher,
    private val elapsedMillis: () -> Long,
    private val random: SecureRandom = SecureRandom(),
) {
    /** How many codes can still be used. */
    fun remaining(): Int = store.load()?.hashes?.size ?: 0

    /**
     * Makes a new set of codes and returns them, in arrow letters. The old codes stop working. The codes are never
     * kept, so this is the only time they can be shown.
     */
    fun create(): List<String> {
        val codes = List(COUNT) { String(CharArray(LENGTH) { Arrow.entries[random.nextInt(Arrow.entries.size)].letter }) }
        val salt = hasher.newSalt()
        store.save(RecoveryRecord(salt.toHex(), hasher.iterations, codes.map { hasher.hash(it, salt).toHex() }))
        return codes
    }

    fun lockoutSecondsLeft(): Int {
        val record = store.load() ?: return 0
        val started = record.lockStartedAt ?: return 0
        val now = elapsedMillis()
        if (now < started) {
            // The monotonic clock restarted, so the device rebooted. Start the minute again.
            store.save(record.copy(lockStartedAt = now))
            return PinGuard.LOCKOUT_SECONDS
        }
        val leftMillis = started + PinGuard.LOCKOUT_SECONDS * 1000L - now
        if (leftMillis <= 0) return 0
        return ((leftMillis + 999) / 1000).toInt()
    }

    /** Checks an entered code. A right one is used up. [PinCheck.NoPin] means no codes are left. */
    fun check(code: String): PinCheck {
        val stored = store.load()
        if (stored == null || stored.hashes.isEmpty()) return PinCheck.NoPin
        val locked = lockoutSecondsLeft()
        if (locked > 0) return PinCheck.LockedOut(locked)
        val record = store.load() ?: return PinCheck.NoPin
        val fresh = if (record.lockStartedAt != null) record.copy(failures = 0, lockStartedAt = null) else record
        val entered = hasher.hash(code, fresh.salt.fromHex(), fresh.iterations)
        // Compare against every code, without stopping early, so the time taken says nothing about which matched.
        var match: String? = null
        for (hash in fresh.hashes) if (MessageDigest.isEqual(entered, hash.fromHex())) match = hash
        if (match != null) {
            store.save(fresh.copy(hashes = fresh.hashes - match, failures = 0, lockStartedAt = null))
            return PinCheck.Ok
        }
        val failures = fresh.failures + 1
        return if (failures >= PinGuard.MAX_FAILURES) {
            store.save(fresh.copy(failures = failures, lockStartedAt = elapsedMillis()))
            PinCheck.LockedOut(PinGuard.LOCKOUT_SECONDS)
        } else {
            store.save(fresh.copy(failures = failures))
            PinCheck.Wrong(PinGuard.MAX_FAILURES - failures)
        }
    }

    companion object {
        const val COUNT = 5

        /** 12 arrows give about 16 million codes, so with five tries a minute guessing one would take years. */
        const val LENGTH = 12

        private const val GROUP = 4

        /** A code as arrows a parent can copy down, in groups of four: "↑↓←→  ↑↑↓↓  ←→←→". */
        fun display(code: String): String = code.map { letter ->
            when (letter) {
                Arrow.UP.letter -> '↑'
                Arrow.DOWN.letter -> '↓'
                Arrow.LEFT.letter -> '←'
                Arrow.RIGHT.letter -> '→'
                else -> letter
            }
        }.joinToString("").chunked(GROUP).joinToString("  ")

        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
        private fun String.fromHex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}
