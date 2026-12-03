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
import kotlinx.coroutines.launch
import ma.smartgeo.app.data.ApiClient
import org.json.JSONObject
import java.io.IOException
import java.time.Instant

// Background service: reads the GPS every X seconds and sends each position to the server.
// Android requires a visible notification while it runs (also good for the user's privacy).
class LocationService : Service() {

    companion object {
        const val EXTRA_FREQUENCY = "frequency"   // seconds between two positions
        private const val CHANNEL_ID = "sharing"
        private const val NOTIFICATION_ID = 1
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var locationManager: LocationManager? = null
    private val listener = LocationListener { location -> send(location) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val frequency = (intent?.getIntExtra(EXTRA_FREQUENCY, 30) ?: 30).coerceIn(5, 3600)
        showNotification()
        if (!startGps(frequency)) stopSelf()
        // Not restarted automatically if Android kills it (the login token would be lost)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        locationManager?.removeUpdates(listener)
        scope.cancel()
        super.onDestroy()
    }

    // ===== Notification "SmartGeo partage votre position" =====
    private fun showNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Partage de position", NotificationManager.IMPORTANCE_LOW)
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("SmartGeo partage votre position")
            .setContentText("Vous pouvez suspendre le partage à tout moment dans l'appli.")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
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
            manager.getLastKnownLocation(provider)?.let { send(it) }   // send one position right away
        } catch (e: SecurityException) {
            return false
        }
        return true
    }

    // ===== Send one position: POST /api/positions =====
    private fun send(location: Location) {
        scope.launch {
            val body = JSONObject()
                .put("latitude", location.latitude)
                .put("longitude", location.longitude)
                .put("accuracy", location.accuracy.toDouble())
                .put("speed", location.speed.toDouble())
                .put("bearing", location.bearing.toDouble())
                .put("recordedAt", Instant.ofEpochMilli(location.time).toString())
            try {
                ApiClient.postJson("/api/positions", body)
            } catch (e: ApiClient.ApiException) {
                // 400 = sharing paused on the server, 401/403 = logged out: stop tracking
                if (e.code == 400 || e.code == 401 || e.code == 403) stopSelf()
            } catch (e: IOException) {
                // no internet: the position is lost for now (offline mode = step 4)
            }
        }
    }
}