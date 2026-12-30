package com.sza.filler.run

import android.content.Context
import android.util.Log
import com.sza.filler.data.schedule.FillScheduleStore
import com.sza.filler.data.schedule.movedFromZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.ZoneId
import java.util.TimeZone

// Ported from FastMediaSorter (worker/ScheduledSlotZoneManager.kt, S5452; FILLER-0122).
// Deliberate differences:
// - no Hilt DI (FillerApplication owns the single instance);
// - uses FillScheduleStore.updateSchedules (atomic JSON file) instead of Room DAO, and java.time.ZoneId to match
//   FillSchedule.movedFromZone (FILLER-0120).

/**
 * Keeps stored scheduled-fill slots in the device's current time zone. The zone they were computed in is
 * persisted in private SharedPreferences because ACTION_TIMEZONE_CHANGED does not name the previous zone
 * and a force-stopped app receives no broadcast at all.
 */
class FillScheduleSlotZoneManager(
    context: Context,
    private val store: FillScheduleStore,
) {
    private val appContext = context.applicationContext

    // The change broadcast and the app start it triggers can arrive together; a slot must move only once.
    private val mutex = Mutex()

    /**
     * Moves all stored slots (including disabled ones) when [currentZone] differs from the recorded zone.
     * With no zone recorded yet, only records [currentZone] and returns false.
     * Returns true when slots were moved for a zone change.
     */
    suspend fun moveSlotsToCurrentZone(
        now: Long = System.currentTimeMillis(),
        currentZone: ZoneId = ZoneId.systemDefault(),
    ): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            val currentZoneId = currentZone.id
            val slotZoneId = preferences.getString(KEY_SLOT_ZONE, null)
            if (slotZoneId == currentZoneId) return@withContext false
            if (slotZoneId == null) {
                preferences.edit().putString(KEY_SLOT_ZONE, currentZoneId).apply()
                return@withContext false
            }
            val slotZone = resolveZoneId(slotZoneId)
            try {
                val moved = store.updateSchedules { stored ->
                    stored.movedFromZone(slotZone, now, currentZone)
                }
                preferences.edit().putString(KEY_SLOT_ZONE, currentZoneId).apply()
                Log.i(LOG_TAG, "Slots moved from $slotZoneId to $currentZoneId (changed=$moved)")
                true
            } catch (e: IOException) {
                Log.e(LOG_TAG, "Could not move slots from $slotZoneId to $currentZoneId", e)
                false
            }
        }
    }

    private fun resolveZoneId(zoneId: String): ZoneId =
        runCatching { ZoneId.of(zoneId) }.getOrElse { TimeZone.getTimeZone(zoneId).toZoneId() }

    internal companion object {
        const val PREFERENCES_NAME = "scheduled_slot_zone"
        const val KEY_SLOT_ZONE = "zone_id"
        private const val LOG_TAG = "FillScheduleSlotZone"
    }
}
