package ma.smartgeo.app.location

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.BatteryManager
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ma.smartgeo.app.data.ApiClient
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.LatLng
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime

// Background service: reads the GPS and sends each position to the server,
// only during the tracking schedule (days + hours) when it is enabled.
// Offline: positions are kept on the phone and sent later, in order.
// Android requires a visible notification while it runs (also good for the user's privacy).
class LocationService : Service() {

    companion object {
        const val EXTRA_FREQUENCY = "frequency"   // seconds between two positions (before the schedule is loaded)
        private const val CHANNEL_ID = "sharing"
        private const val NOTIFICATION_ID = 1
        private const val SCHEDULE_REFRESH_MS = 60_000L   // re-read the schedule + retry offline positions every minute
        private const val REQUESTS_REFRESH_MS = 20_000L   // check the admin's position requests every 20 s
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val flushLock = Mutex()
    private lateinit var pending: PendingPositions
    private var locationManager: LocationManager? = null
    private val listener = LocationListener { location -> onNewLocation(location) }

    private var rule: ScheduleRule? = null        // null = not loaded yet: send (manual sharing)
    private var currentFrequency = 30
    private var lastNotificationText = ""
    private var lastPosition: JSONObject? = null   // last GPS position, for position requests

    override fun onCreate() {
        super.onCreate()
        pending = PendingPositions(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        currentFrequency = (intent?.getIntExtra(EXTRA_FREQUENCY, 30) ?: 30).coerceIn(5, 3600)
        startForegroundWithNotification("Partage actif")
        if (!startGps(currentFrequency)) {
            stopSelf()
        } else {
            watchSchedule()
            watchRequests()
        }
        // Not restarted automatically if Android kills it (the login token would be lost)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        locationManager?.removeUpdates(listener)
        scope.cancel()
        super.onDestroy()
    }

    // ===== Notification =====
    private fun buildNotification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("SmartGeo · $text")
            .setContentText("Vous pouvez suspendre le partage à tout moment dans l'appli.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    private fun startForegroundWithNotification(text: String) {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Partage de position", NotificationManager.IMPORTANCE_LOW)
        )
        lastNotificationText = text
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(text: String) {
        if (text == lastNotificationText) return
        lastNotificationText = text
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text))
    }

    // ===== Every minute: re-read the schedule + retry the offline positions =====
    private fun watchSchedule() {
        scope.launch {
            while (isActive) {
                try {
                    val array = JSONArray(ApiClient.get("/api/schedules"))
                    rule = if (array.length() == 0) null else ScheduleRule.fromJson(array.getJSONObject(0))
                } catch (e: IOException) {
                    // offline or server down: keep the last known schedule
                } catch (e: JSONException) {
                    // keep the last known schedule
                }
                applySchedule()
                flushPending()
                MissionWatcher.refresh()   // today's missions, for the automatic check-in
                delay(SCHEDULE_REFRESH_MS)
            }
        }
    }

    private suspend fun applySchedule() {
        val r = rule
        // New frequency → restart the GPS with the new interval
        if (r != null && r.frequency != currentFrequency) {
            currentFrequency = r.frequency.coerceIn(5, 3600)
            withContext(Dispatchers.Main) { startGps(currentFrequency) }
        }
        if (pending.count() == 0) {
            updateNotification(
                if (r == null || r.allowsAt(LocalDateTime.now())) "Partage actif"
                else "Hors période de suivi (${r.hoursLabel()})"
            )
        }
    }

    // ===== GPS =====
    private fun startGps(frequencySeconds: Int): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine != PackageManager.PERMISSION_GRANTED && coarse != PackageManager.PERMISSION_GRANTED) {
            return false   // no permission: we never track without consent
        }
        val manager = getSystemService(LOCATION_SERVICE) as LocationManager
        locationManager = manager
        manager.removeUpdates(listener)

        val provider = when {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> return false   // location turned off on the phone
        }
        try {
            manager.requestLocationUpdates(provider, frequencySeconds * 1000L, 0f, listener, Looper.getMainLooper())
            manager.getLastKnownLocation(provider)?.let { onNewLocation(it) }   // one position right away
        } catch (e: SecurityException) {
            return false
        }
        return true
    }

    // ===== Every 20 s: answer the admin's position requests (sharing is active here) =====
    private fun watchRequests() {
        scope.launch {
            while (isActive) {
                val autoAnswer = AppData.repository.getSettings().autoAnswerRequests
                RequestResponder.answerPending(sharingActive = true, autoAnswer = autoAnswer, position = lastPosition)
                    .forEach { PhoneNotifier.onRequestAnswered(this@LocationService, it) }
                // New messages from the admin → phone notification (even when the app is closed)
                PhoneNotifier.onMessages(this@LocationService, AppData.repository.getMessages())
                ma.smartgeo.app.call.CallWatcher.checkInBackground(this@LocationService)   // video call → notification
                delay(REQUESTS_REFRESH_MS)
            }
        }
    }

    // ===== A new GPS position: send it only inside the schedule =====
    private fun onNewLocation(location: Location) {
        val r = rule
        lastPosition = toJson(location)   // remembered even outside the schedule (for position requests)
        if (r != null && !r.allowsAt(LocalDateTime.now())) {
            updateNotification("Hors période de suivi (${r.hoursLabel()})")
            return   // outside the tracking period: nothing is sent
        }
        val json = toJson(location)
        lastPosition = json
        send(json)
        // Automatic check-in: inside the zone of a mission → "Sur place"
        val here = LatLng(location.latitude, location.longitude)
        scope.launch { MissionWatcher.onLocation(this@LocationService, here) }
    }

    private fun toJson(location: Location): JSONObject = JSONObject()
        .put("latitude", location.latitude)
        .put("longitude", location.longitude)
        .put("accuracy", location.accuracy.toDouble())
        .put("speed", location.speed.toDouble())
        .put("bearing", location.bearing.toDouble())
        .put("recordedAt", Instant.ofEpochMilli(location.time).toString())   // the REAL time it was taken
        .apply { batteryLevel()?.let { put("battery", it) } }                  // phone battery in %

    /** Battery level in % (0–100), or null if Android doesn't know it. */
    private fun batteryLevel(): Int? {
        val level = getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return level?.takeIf { it in 0..100 }
    }

    // POST /api/positions — offline: keep it for later
    private fun send(body: JSONObject) {
        scope.launch {
            try {
                ApiClient.postJson("/api/positions", body)
                flushPending()   // the connection works: also send what was waiting
                if (pending.count() == 0) updateNotification("Partage actif")
            } catch (e: ApiClient.ApiException) {
                // 400 = sharing paused on the server, 401/403 = logged out: stop tracking
                if (e.code == 400 || e.code == 401 || e.code == 403) stopSelf()
            } catch (e: IOException) {
                pending.add(body)
                updateNotification("Hors connexion · ${pending.count()} position(s) en attente")
            }
        }
    }

    // Sends the positions saved while offline, oldest first. Stops at the first network error.
    private suspend fun flushPending() = flushLock.withLock {
        val lines = pending.all()
        if (lines.isEmpty()) return@withLock
        var done = 0
        for (line in lines) {
            try {
                ApiClient.postJson("/api/positions", JSONObject(line))
                done++
            } catch (e: ApiClient.ApiException) {
                if (e.code == 401 || e.code == 403) break   // logged out: keep them
                done++                                      // refused (e.g. sharing paused): drop it
            } catch (e: IOException) {
                break                                       // still offline: try again later
            } catch (e: JSONException) {
                done++                                      // damaged line: drop it
            }
        }
        pending.keepOnly(lines.drop(done))
        val left = pending.count()
        updateNotification(if (left == 0) "Partage actif" else "Hors connexion · $left position(s) en attente")
    }
}