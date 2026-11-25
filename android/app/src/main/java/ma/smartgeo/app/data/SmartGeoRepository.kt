package ma.smartgeo.app.data

import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant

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
    suspend fun sendMessage(content: String, fileName: String? = null): Message
    suspend fun markMessagesAsRead()

    suspend fun getLastLocationRequest(): LocationRequest?
    suspend fun getNotifications(): List<AppNotification>

    suspend fun getSettings(): AppSettings
    suspend fun saveSettings(settings: AppSettings): AppSettings
}

// ===== The ONE line to change when Malak's real repository is ready =====
object AppData {
    val repository: SmartGeoRepository = FakeRepository()
    // later: val repository: SmartGeoRepository = RealRepository()
}

// ===== FAKE version, with data in memory (until Malak's backend exists) =====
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

    // Later (Malak): POST /api/messages, multipart when there is a file
    override suspend fun sendMessage(content: String, fileName: String?): Message {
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
}