package ma.smartgeo.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant

// ===== REAL version: talks to the Spring Boot server (routes in repartition-taches-malak-nora.md) =====
// Positions (getSharingState / setSharing) still use fake data until Malak's positions API is merged.
class RealRepository : SmartGeoRepository {

    private val fake = FakeRepository()   // only for positions + route start point, for now
    private var me: User? = null
    private var scheduleId: Long? = null
    private var settings = AppSettings(autoAnswerRequests = true, messageNotifications = true, requestNotifications = true)

    // ----- Account -----

    override suspend fun login(username: String, password: String): User? {
        val body = JSONObject().put("username", username.trim()).put("password", password)
        return try {
            val json = JSONObject(ApiClient.postJson("/api/auth/login", body))
            ApiClient.token = json.getString("token")
            parseUser(json.getJSONObject("user")).also { me = it }
        } catch (e: IOException) {
            null   // wrong password, disabled account, or server not reachable
        }
    }

    override suspend fun getCurrentUser(): User {
        me?.let { return it }
        return parseUser(JSONObject(ApiClient.get("/api/auth/me"))).also { me = it }
    }

    override suspend fun changePassword(current: String, new: String): Boolean {
        val body = JSONObject().put("current", current).put("newPassword", new)
        return try {
            ApiClient.putJson("/api/auth/password", body)
            true
        } catch (e: IOException) {
            false
        }
    }

    // ----- Position sharing (later: Malak's /api/positions) -----

    override suspend fun getSharingState(): SharingState = fake.getSharingState()

    override suspend fun setSharing(active: Boolean): SharingState = fake.setSharing(active)

    // ----- Tracking schedule -----

    override suspend fun getSchedule(): Schedule {
        return try {
            val array = JSONArray(ApiClient.get("/api/schedules"))
            if (array.length() == 0) {
                scheduleId = null
                defaultSchedule()
            } else {
                val o = array.getJSONObject(0)
                scheduleId = o.getLong("id")
                Schedule(
                    startTime = o.getString("startTime"),
                    endTime = o.getString("endTime"),
                    days = o.getString("days").split(",").filter { it.isNotBlank() },
                    frequency = o.getInt("frequency"),
                    enabled = o.getBoolean("enabled")
                )
            }
        } catch (e: IOException) {
            defaultSchedule()
        }
    }

    override suspend fun updateSchedule(schedule: Schedule): Schedule {
        val body = JSONObject()
            .put("userId", getCurrentUser().id)
            .put("startTime", schedule.startTime)
            .put("endTime", schedule.endTime)
            .put("days", schedule.days.joinToString(","))
            .put("frequency", schedule.frequency)
            .put("enabled", schedule.enabled)
        val id = scheduleId
        val answer = if (id != null) {
            ApiClient.putJson("/api/schedules/$id", body)
        } else {
            ApiClient.postJson("/api/schedules", body)
        }
        scheduleId = JSONObject(answer).getLong("id")
        return schedule
    }

    // ----- Messages -----

    override suspend fun getMessages(): List<Message> {
        return try {
            val array = JSONArray(ApiClient.get("/api/messages"))
            (0 until array.length()).map { parseMessage(array.getJSONObject(it)) }.sortedBy { it.sentAt }
        } catch (e: IOException) {
            emptyList()
        }
    }

    override suspend fun sendMessage(content: String, fileName: String?, fileBytes: ByteArray?): Message {
        val fields = if (content.isBlank()) emptyMap() else mapOf("content" to content)
        val file = if (fileName != null && fileBytes != null) ApiClient.FilePart(fileName, fileBytes) else null
        return parseMessage(JSONObject(ApiClient.postMultipart("/api/messages", fields, file)))
    }

    override suspend fun markMessagesAsRead() {
        try {
            ApiClient.putJson("/api/messages/read", null)
        } catch (e: IOException) {
            // not critical: will be retried next time
        }
    }

    // ----- Position requests + notifications -----

    override suspend fun getLastLocationRequest(): LocationRequest? {
        return try {
            val array = JSONArray(ApiClient.get("/api/location-requests"))
            if (array.length() == 0) null else {
                val o = array.getJSONObject(0)
                LocationRequest(
                    id = o.getLong("id"),
                    requestedAt = Instant.parse(o.getString("requestedAt")),
                    status = o.getString("status"),
                    respondedAt = o.instantOrNull("respondedAt")
                )
            }
        } catch (e: IOException) {
            null
        }
    }

    // Built from the real data: latest messages from the admin + the last position request
    override suspend fun getNotifications(): List<AppNotification> {
        val myId = getCurrentUser().id
        val list = mutableListOf<AppNotification>()
        getMessages().filter { it.senderId != myId }.takeLast(5).forEach { m ->
            list += AppNotification(
                id = m.id,
                title = "Nouveau message",
                text = m.content.ifBlank { "Pièce jointe" }.take(80),
                time = m.sentAt,
                read = m.readAt != null
            )
        }
        getLastLocationRequest()?.let { r ->
            list += AppNotification(
                id = -r.id,
                title = "Demande de position",
                text = requestText(r.status),
                time = r.requestedAt,
                read = r.status != "PENDING" && r.status != "DELIVERED"
            )
        }
        return list.sortedByDescending { it.time }
    }

    // ----- Settings: kept on the phone -----

    override suspend fun getSettings(): AppSettings = settings

    override suspend fun saveSettings(settings: AppSettings): AppSettings {
        this.settings = settings
        return settings
    }

    // ----- "Aller à une adresse" -----

    override suspend fun searchAddress(query: String): List<Place> = fake.searchAddress(query)

    override suspend fun getRoute(to: Place): Route = fake.getRoute(to)

    // ===== JSON → app models =====

    private fun parseUser(o: JSONObject) = User(
        id = o.getLong("id"),
        name = o.getString("name"),
        username = o.getString("username"),
        phone = o.textOrNull("phone") ?: ""
    )

    private fun parseMessage(o: JSONObject) = Message(
        id = o.getLong("id"),
        senderId = o.getLong("senderId"),
        receiverId = o.getLong("receiverId"),
        content = o.textOrNull("content") ?: "",
        fileUrl = o.textOrNull("fileUrl"),
        sentAt = Instant.parse(o.getString("sentAt")),
        readAt = o.instantOrNull("readAt")
    )

    private fun defaultSchedule() = Schedule(
        startTime = "08:00", endTime = "18:00",
        days = listOf("MON", "TUE", "WED", "THU", "FRI"),
        frequency = 30, enabled = false
    )

    private fun requestText(status: String) = when (status) {
        "PENDING", "DELIVERED" -> "L'administrateur demande votre position."
        "TRANSMITTED" -> "L'administrateur a demandé votre position. Position transmise."
        "REFUSED" -> "Demande de position refusée (partage en pause)."
        else -> "Demande de position expirée."
    }

    // JSON null → Kotlin null (optString would give the text "null")
    private fun JSONObject.textOrNull(name: String): String? = if (isNull(name)) null else getString(name)

    private fun JSONObject.instantOrNull(name: String): Instant? = textOrNull(name)?.let { Instant.parse(it) }
}