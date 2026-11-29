package dev.tvlimiter.data

import android.content.Context
import dev.tvlimiter.domain.SettingsSnapshot
import java.io.File
import kotlinx.serialization.Serializable

/** Where a signed-in TV is with the account's copy of its settings. Nothing here is enforced; the TV's own files are. */
@Serializable
data class SettingsSyncFile(
    /** The account's revision the TV last caught up to. */
    val lastRev: Long = 0,
    /** The settings as the TV and the account last agreed on them, or null before the first sync. */
    val base: SettingsSnapshot? = null,
    /** A fingerprint of the app list last sent, so it goes out again only when an app is added or removed. */
    val appsKey: String? = null,
    /** Wall clock time of the last sync that went through, for "Last saved" in Settings. */
    val lastSyncedAtMs: Long? = null,
)

/** settings-sync.json. Cleared when the TV signs out or is removed, so a later sign-in starts with a fresh upload. */
class SettingsSyncRepository(private val store: JsonFileStore<SettingsSyncFile>) {
    private val lock = Any()
    private var cached: SettingsSyncFile? = null

    fun current(): SettingsSyncFile = synchronized(lock) { cached ?: store.read().also { cached = it } }

    fun save(file: SettingsSyncFile) = synchronized(lock) {
        store.write(file)
        cached = file
    }

    fun clear() = save(SettingsSyncFile())

    companion object {
        @Volatile private var instance: SettingsSyncRepository? = null

        fun get(context: Context): SettingsSyncRepository = instance ?: synchronized(this) {
            instance ?: SettingsSyncRepository(
                JsonFileStore(File(context.applicationContext.filesDir, "settings-sync.json"), SettingsSyncFile.serializer()) {
                    SettingsSyncFile()
                },
            ).also { instance = it }
        }
    }
}
