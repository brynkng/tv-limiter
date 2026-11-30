package dev.tvlimiter.domain

/**
 * A new parent passkey a parent set in the TubeGuard app. The browser hashed the arrows with the same PBKDF2 as
 * [PinHasher], so only the salt and hash arrive; the passkey itself never leaves the parent's phone. The TV never
 * sends its own passkey or hash.
 */
data class WebPasskey(val id: String, val salt: String, val hash: String, val iterations: Int) {
    /** A fresh record: no wrong tries and no lockout, as if the parent had just chosen it on the TV. */
    fun toRecord() = PinRecord(salt = salt, hash = hash, iterations = iterations)
}

object PasskeyChange {
    private val SALT = Regex("[0-9a-f]{32}")
    private val HASH = Regex("[0-9a-f]{64}")
    const val MIN_ITERATIONS = 1_000
    const val MAX_ITERATIONS = 100_000
    private const val MAX_ID = 100

    /** The change when it has the shape [PinHasher] makes (16 byte salt, 32 byte hash, a sane round count), else null. */
    fun validate(id: String?, salt: String?, hash: String?, iterations: Int?): WebPasskey? {
        if (id.isNullOrEmpty() || id.length > MAX_ID) return null
        if (salt == null || !SALT.matches(salt)) return null
        if (hash == null || !HASH.matches(hash)) return null
        if (iterations == null || iterations !in MIN_ITERATIONS..MAX_ITERATIONS) return null
        return WebPasskey(id, salt, hash, iterations)
    }
}
