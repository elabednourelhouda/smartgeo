package ma.smartgeo.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.Instant
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// ===== The CONTRACT: everything the screens need =====
// "suspend" = the function can take time (like a network call), without freezing the screen.
interface SmartGeoRepository {
    suspend fun login(username: String, password: String): User?
    suspend fun getCurrentUser(): User
    suspend fun changePassword(current: String, new: String): Boolean

    suspend fun getSharingState(): SharingState
    suspend fun setSharing(active: Boolean): SharingState

    suspend fun getSchedule(): Schedule
    suspend fun updateSchedule(schedule: Schedule): Schedule

    suspend fun getMessages(): List<Message>
    suspend fun sendMessage(content: String, fileName: String? = null, fileBytes: ByteArray? = null): Message
    suspend fun markMessagesAsRead()

    suspend fun getLastLocationRequest(): LocationRequest?
    suspend fun getNotifications(): List<AppNotification>

    suspend fun getSettings(): AppSettings
    suspend fun saveSettings(settings: AppSettings): AppSettings

    // "Aller à une adresse" (search: Nominatim, see Nominatim.kt; route: OSRM)
    suspend fun searchAddress(query: String): List<Place>
    suspend fun getRoute(to: Place): Route
}

// ===== Which data the app uses =====
object AppData {
    // true  = the REAL Spring Boot server (it must be running on the PC: IntelliJ → Run)
    // false = fake data in memory (works without the server)
    private const val USE_REAL_SERVER = true

    val repository: SmartGeoRepository = if (USE_REAL_SERVER) RealRepository() else FakeRepository()
}

// ===== FAKE version, with data in memory (works without the server) =====
class FakeRepository : SmartGeoRepository {

    private val adminId = 1L
    private val me = User(id = 125, name = "Ali Benali", username = "ali.benali", phone = "+212 6 12 34 56 78")
    private var password = "demo1234"   // fake current password, to test "Modifier le mot de passe"

    private fun minutesAgo(minutes: Long): Instant = Instant.now().minus(Duration.ofMinutes(minutes))

    private var sharing = SharingState(
        status = SharingStatus.SHARING,
        lastPosition = Position(33.5731, -7.5898, accuracy = 8f, recordedAt = minutesAgo(1))
    )

    private var schedule = Schedule(
        startTime = "08:00", endTime = "18:00",
        days = listOf("MON", "TUE", "WED", "THU", "FRI"),
        frequency = 30, enabled = true
    )

    private var settings = AppSettings(autoAnswerRequests = true, messageNotifications = true, requestNotifications = true)

    private val messages = mutableListOf(
        Message(1, adminId, me.id, "Bonjour Ali, vous partez à quelle heure vers le site de Maârif ?", null, minutesAgo(170), minutesAgo(169)),
        Message(2, me.id, adminId, "Bonjour, je pars maintenant.", null, minutesAgo(168), minutesAgo(167)),
        Message(3, me.id, adminId, "Je suis arrivé sur le chantier.", null, minutesAgo(40), minutesAgo(38)),
        Message(4, adminId, me.id, "Merci Ali, bon courage !", null, minutesAgo(12), null),
        Message(5, adminId, me.id, "Pouvez-vous m'envoyer une photo du chantier quand vous aurez un moment ?", null, minutesAgo(5), null)
    )

    private val notifications = listOf(
        AppNotification(1, "Nouveau message", "Pouvez-vous m'envoyer une photo du chantier…", minutesAgo(5), read = false),
        AppNotification(2, "Demande de position", "L'administrateur a demandé votre position. Position transmise.", minutesAgo(50), read = false),
        AppNotification(3, "Suivi programmé", "Le partage automatique a démarré à 08:00.", minutesAgo(180), read = true)
    )

    // A few well-known places in Casablanca: backup search when there is no internet
    private val places = listOf(
        Place("Gare Casa-Port", "Boulevard Mohammed V, Casablanca", 33.5996, -7.6128),
        Place("Twin Center", "Boulevard Zerktouni, Maârif, Casablanca", 33.5893, -7.6326),
        Place("Morocco Mall", "Boulevard de l'Océan Atlantique, Casablanca", 33.5762, -7.7068),
        Place("Mosquée Hassan II", "Boulevard de la Corniche, Casablanca", 33.6084, -7.6326),
        Place("Parc de la Ligue Arabe", "Boulevard Moulay Youssef, Casablanca", 33.5833, -7.6222)
    )

    override suspend fun login(username: String, password: String): User? {
        delay(600)   // pretend to wait for the server
        return if (username.isNotBlank() && password.length >= 4) me else null
    }

    override suspend fun getCurrentUser(): User {
        delay(200)
        return me
    }

    override suspend fun changePassword(current: String, new: String): Boolean {
        delay(500)
        if (current != password) return false
        password = new
        return true
    }

    override suspend fun getSharingState(): SharingState {
        delay(300)
        return sharing
    }

    override suspend fun setSharing(active: Boolean): SharingState {
        delay(400)
        sharing = sharing.copy(status = if (active) SharingStatus.SHARING else SharingStatus.PAUSED)
        return sharing
    }

    override suspend fun getSchedule(): Schedule {
        delay(300)
        return schedule
    }

    override suspend fun updateSchedule(schedule: Schedule): Schedule {
        delay(400)
        this.schedule = schedule
        return schedule
    }

    override suspend fun getMessages(): List<Message> {
        delay(300)
        return messages.sortedBy { it.sentAt }
    }

    override suspend fun sendMessage(content: String, fileName: String?, fileBytes: ByteArray?): Message {
        delay(300)
        val message = Message(System.currentTimeMillis(), me.id, adminId, content, fileName, Instant.now(), null)
        messages.add(message)
        return message
    }

    override suspend fun markMessagesAsRead() {
        val now = Instant.now()
        messages.replaceAll { if (it.senderId == adminId && it.readAt == null) it.copy(readAt = now) else it }
    }

    override suspend fun getLastLocationRequest(): LocationRequest? {
        delay(300)
        return LocationRequest(id = 1, requestedAt = minutesAgo(50), status = "TRANSMITTED", respondedAt = minutesAgo(50))
    }

    override suspend fun getNotifications(): List<AppNotification> {
        delay(300)
        return notifications
    }

    override suspend fun getSettings(): AppSettings {
        delay(200)
        return settings
    }

    override suspend fun saveSettings(settings: AppSettings): AppSettings {
        delay(200)
        this.settings = settings
        return settings
    }

    // REAL address search with Nominatim (OpenStreetMap), limited to Morocco.
    // No internet or Nominatim unavailable: search in the 5 local places, so the screen never breaks.
    override suspend fun searchAddress(query: String): List<Place> {
        return try {
            Nominatim.search(query)
        } catch (e: IOException) {
            localSearch(query)
        } catch (e: JSONException) {
            localSearch(query)
        }
    }

    private fun localSearch(query: String): List<Place> {
        val q = query.lowercase()
        return places.filter { it.name.lowercase().contains(q) || it.address.lowercase().contains(q) }
    }

    // REAL route from OSRM (same free server as the web "Trajets" page).
    // If there is no internet or OSRM doesn't answer: fake path, so the screen never breaks.
    override suspend fun getRoute(to: Place): Route {
        val from = sharing.lastPosition
        val start = LatLng(from?.latitude ?: 33.5731, from?.longitude ?: -7.5898)
        val end = LatLng(to.latitude, to.longitude)
        return try {
            osrmRoute(start, end)
        } catch (e: Exception) {
            fakeRoute(start, end)
        }
    }

    // Asks OSRM for the road route. Runs on a background thread (Dispatchers.IO),
    // because Android forbids network calls on the screen's thread.
    private suspend fun osrmRoute(start: LatLng, end: LatLng): Route = withContext(Dispatchers.IO) {
        val url = URL(
            "https://router.project-osrm.org/route/v1/driving/" +
                    "${start.longitude},${start.latitude};${end.longitude},${end.latitude}" +
                    "?overview=full&geometries=geojson"
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "SmartGeo-school-project")
        }
        try {
            val json = JSONObject(connection.inputStream.bufferedReader().readText())
            val route = json.getJSONArray("routes").getJSONObject(0)
            val coordinates = route.getJSONObject("geometry").getJSONArray("coordinates")
            // GeoJSON gives [longitude, latitude]: flip them
            val points = (0 until coordinates.length()).map { i ->
                val c = coordinates.getJSONArray(i)
                LatLng(latitude = c.getDouble(1), longitude = c.getDouble(0))
            }
            Route(points, distanceMeters = route.getDouble("distance"), durationSeconds = route.getDouble("duration"))
        } finally {
            connection.disconnect()
        }
    }

    // Backup when OSRM is unavailable: a simple path with a few turns
    private fun fakeRoute(start: LatLng, end: LatLng): Route {
        val points = listOf(
            start,
            LatLng(start.latitude + (end.latitude - start.latitude) * 0.2, start.longitude + (end.longitude - start.longitude) * 0.5),
            LatLng(start.latitude + (end.latitude - start.latitude) * 0.8, start.longitude + (end.longitude - start.longitude) * 0.6),
            end
        )
        val meters = points.zipWithNext { a, b -> distanceMeters(a, b) }.sum()
        return Route(points, meters, durationSeconds = meters / 8.3)   // about 30 km/h in town
    }

    // Distance between two GPS points (haversine formula)
    private fun distanceMeters(a: LatLng, b: LatLng): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }
}