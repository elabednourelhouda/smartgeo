package ma.smartgeo.app.data

import java.time.Instant

// Same shapes as the API contract shared with Malak (see repartition-taches-malak-nora.md)

data class User(
    val id: Long,
    val name: String,
    val username: String,
    val phone: String
)

enum class SharingStatus { SHARING, PAUSED, STALE }

data class Position(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,      // in meters
    val recordedAt: Instant
)

// The phone's sharing state: is it sending its position, and the last one sent
data class SharingState(
    val status: SharingStatus,
    val lastPosition: Position?
)

data class Schedule(
    val startTime: String,    // "08:00"
    val endTime: String,      // "18:00"
    val days: List<String>,   // ["MON", "TUE", ...]
    val frequency: Int,       // seconds between two sendings
    val enabled: Boolean
)

data class Message(
    val id: Long,
    val senderId: Long,
    val receiverId: Long,
    val content: String,
    val fileUrl: String?,
    val sentAt: Instant,
    val readAt: Instant?
)

// Statuses: PENDING, DELIVERED, TRANSMITTED, REFUSED, EXPIRED (same as the web)
data class LocationRequest(
    val id: Long,
    val requestedAt: Instant,
    val status: String,
    val respondedAt: Instant?
)

data class AppNotification(
    val id: Long,
    val title: String,
    val text: String,
    val time: Instant,
    val read: Boolean
)

// The user's preferences on the phone
data class AppSettings(
    val autoAnswerRequests: Boolean,     // send the position automatically when the admin asks (only if sharing is active)
    val messageNotifications: Boolean,   // notify new messages
    val requestNotifications: Boolean    // notify location requests
)


// ===== "Aller à une adresse" =====
// A place found by the search (later: Nominatim, by Malak)
data class Place(
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double
)

data class LatLng(val latitude: Double, val longitude: Double)

// A route to a place (later: OSRM, by Malak)
data class Route(
    val points: List<LatLng>,
    val distanceMeters: Double,
    val durationSeconds: Double
)