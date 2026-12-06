package ma.smartgeo.app.location

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ma.smartgeo.app.data.ApiClient
import ma.smartgeo.app.data.LatLng
import ma.smartgeo.app.data.Mission
import ma.smartgeo.app.data.MissionApi
import ma.smartgeo.app.data.metersBetween
import org.json.JSONException
import java.io.IOException

// Automatic check-in (geofencing): when the GPS enters the zone of a mission that is
// still to do / on the way, the mission becomes "Sur place" by itself, with the exact time.
object MissionWatcher {

    @Volatile
    private var missions: List<Mission> = emptyList()
    private val lock = Mutex()

    /** Re-reads today's missions (called every minute by the GPS service). */
    suspend fun refresh() {
        try {
            missions = MissionApi.today()
        } catch (e: IOException) {
            // offline: keep the last known list
        } catch (e: JSONException) {
            // keep the last known list
        }
    }

    /** Called at each new GPS position. Returns the mission that was checked in, if any. */
    suspend fun onLocation(context: Context, here: LatLng): Mission? = lock.withLock {
        val target = missions.firstOrNull { it.isOpen && metersBetween(here, it.location) <= it.radiusMeters }
            ?: return@withLock null
        try {
            val updated = MissionApi.setStatus(target.id, "ON_SITE", at = here, auto = true)
            missions = missions.map { if (it.id == updated.id) updated else it }
            PhoneNotifier.onCheckIn(context, updated.title)
            updated
        } catch (e: ApiClient.ApiException) {
            refresh()   // already checked in, or cancelled by the admin
            null
        } catch (e: IOException) {
            null        // offline: we'll try again at the next position
        } catch (e: JSONException) {
            null
        }
    }
}
