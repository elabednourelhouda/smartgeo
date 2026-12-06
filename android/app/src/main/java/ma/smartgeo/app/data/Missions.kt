package ma.smartgeo.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// ===== Missions given by the admin (server: /api/missions) =====
// Statuses: TODO (à faire) → ON_THE_WAY (en route) → ON_SITE (sur place) → DONE (terminée), or CANCELLED.

data class Mission(
    val id: Long,
    val title: String,
    val description: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int,
    val plannedTime: String?,     // "09:30" or null
    val status: String,
    val startedAt: Instant?,
    val arrivedAt: Instant?,
    val autoCheckIn: Boolean,     // true = checked in by the GPS
    val completedAt: Instant?,
    val report: String?,
    val proofUrl: String?,
    val late: Boolean
) {
    /** Not reached yet (the GPS can still check the agent in). */
    val isOpen: Boolean get() = status == "TODO" || status == "ON_THE_WAY"
    val isActive: Boolean get() = status != "CANCELLED"
    val location: LatLng get() = LatLng(latitude, longitude)
}

object MissionApi {

    /** The connected agent's missions for today, in order of time. */
    suspend fun today(): List<Mission> {
        val array = JSONArray(ApiClient.get("/api/missions"))
        return (0 until array.length()).map { parse(array.getJSONObject(it)) }
    }

    suspend fun find(id: Long): Mission? = today().firstOrNull { it.id == id }

    /** Changes the status. at = where the phone is, auto = checked in by the GPS, report = when finishing. */
    suspend fun setStatus(
        id: Long,
        status: String,
        at: LatLng? = null,
        auto: Boolean = false,
        report: String? = null
    ): Mission {
        val body = JSONObject().put("status", status).put("auto", auto)
        if (at != null) body.put("latitude", at.latitude).put("longitude", at.longitude)
        if (report != null) body.put("report", report)
        return parse(JSONObject(ApiClient.putJson("/api/missions/$id/status", body)))
    }

    /** Sends the photo proof (JPEG) taken on site. */
    suspend fun uploadProof(id: Long, jpeg: ByteArray): Mission =
        parse(JSONObject(ApiClient.postMultipart("/api/missions/$id/proof", emptyMap(), ApiClient.FilePart("preuve-mission-$id.jpg", jpeg))))

    /** The mission to focus on: the one the agent is at, going to, or the next one to do. */
    fun current(list: List<Mission>): Mission? =
        list.firstOrNull { it.status == "ON_SITE" }
            ?: list.firstOrNull { it.status == "ON_THE_WAY" }
            ?: list.firstOrNull { it.status == "TODO" }

    private fun parse(o: JSONObject) = Mission(
        id = o.getLong("id"),
        title = o.getString("title"),
        description = o.text("description") ?: "",
        address = o.text("address") ?: "",
        latitude = o.getDouble("latitude"),
        longitude = o.getDouble("longitude"),
        radiusMeters = o.optInt("radiusMeters", 100),
        plannedTime = o.text("plannedTime"),
        status = o.getString("status"),
        startedAt = o.text("startedAt")?.let { Instant.parse(it) },
        arrivedAt = o.text("arrivedAt")?.let { Instant.parse(it) },
        autoCheckIn = o.optBoolean("autoCheckIn", false),
        completedAt = o.text("completedAt")?.let { Instant.parse(it) },
        report = o.text("report"),
        proofUrl = o.text("proofUrl"),
        late = o.optBoolean("late", false)
    )

    // JSON null → Kotlin null (optString would give the text "null")
    private fun JSONObject.text(name: String): String? = if (!has(name) || isNull(name)) null else getString(name)
}

/** Distance in meters between two GPS points (haversine formula). */
fun metersBetween(a: LatLng, b: LatLng): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLon = Math.toRadians(b.longitude - a.longitude)
    val h = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLon / 2).pow(2)
    return 2 * r * asin(sqrt(h))
}
