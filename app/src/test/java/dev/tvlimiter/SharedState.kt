package dev.tvlimiter

import dev.tvlimiter.data.BedtimeRepository
import dev.tvlimiter.data.HistoryRepository
import dev.tvlimiter.data.LimitsRepository
import dev.tvlimiter.data.OptionsRepository
import dev.tvlimiter.data.PinRepository
import dev.tvlimiter.data.ProfilesRepository
import dev.tvlimiter.data.UsageRepository
import dev.tvlimiter.domain.Allowances
import dev.tvlimiter.domain.FinishShowAsk
import dev.tvlimiter.domain.ParentMode
import dev.tvlimiter.domain.ShowEnding
import dev.tvlimiter.domain.TvSettingsLock
import dev.tvlimiter.domain.Viewer

/**
 * For Robolectric tests. The repositories keep one copy per process, and Robolectric gives each test a fresh files
 * folder, so the copies are dropped between tests. The in-memory switches go back to their start-up values too.
 */
object SharedState {
    fun reset() {
        listOf(ProfilesRepository::class.java, OptionsRepository::class.java).forEach { clearField(it, "instance") }
        listOf(LimitsRepository::class.java, UsageRepository::class.java, BedtimeRepository::class.java, HistoryRepository::class.java)
            .forEach { clearMap(it, "instances") }
        clearMap(PinRepository::class.java, "guards")
        ParentMode.shared.end()
        Viewer.shared.end()
        Allowances.shared.clear()
        TvSettingsLock.shared.lock()
        ShowEnding.shared.clear()
        FinishShowAsk.shared.clear()
    }

    private fun clearField(owner: Class<*>, name: String) {
        owner.getDeclaredField(name).apply { isAccessible = true }.set(null, null)
    }

    private fun clearMap(owner: Class<*>, name: String) {
        val map = owner.getDeclaredField(name).apply { isAccessible = true }.get(null) as MutableMap<*, *>
        synchronized(map) { map.clear() }
    }
}
