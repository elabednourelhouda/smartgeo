package ma.smartgeo.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// Address search with Nominatim (OpenStreetMap's free geocoding service).
// Usage rules of the free server: at most 1 request per second + an identifying User-Agent.
// Malak can reuse this object as-is in RealRepository.searchAddress().
object Nominatim {

    private const val MIN_INTERVAL_MS = 1100L
    private var lastCallAt = 0L
    private val mutex = Mutex()

    suspend fun search(query: String): List<Place> = mutex.withLock {
        // Respect "1 request per second", even if the user taps very fast
        val wait = lastCallAt + MIN_INTERVAL_MS - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        lastCallAt = System.currentTimeMillis()
        withContext(Dispatchers.IO) { request(query) }
    }

    // Network call: runs on a background thread (Dispatchers.IO)
    private fun request(query: String): List<Place> {
        val q = URLEncoder.encode(query, "UTF-8")
        val url = URL(
            "https://nominatim.openstreetmap.org/search" +
                    "?format=jsonv2&limit=8&countrycodes=ma&accept-language=fr&q=$q"
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "SmartGeo-school-project (ma.smartgeo.app)")
        }
        try {
            val array = JSONArray(connection.inputStream.bufferedReader().readText())
            return (0 until array.length()).map { i ->
                val item = array.getJSONObject(i)
                val fullAddress = item.getString("display_name")
                // Short name (e.g. "Twin Center") + the rest of the address underneath
                val name = item.optString("name").ifBlank { fullAddress.substringBefore(",") }
                val address = fullAddress.removePrefix(name).trimStart(',', ' ').ifBlank { fullAddress }
                Place(
                    name = name,
                    address = address,
                    latitude = item.getString("lat").toDouble(),
                    longitude = item.getString("lon").toDouble()
                )
            }
        } finally {
            connection.disconnect()
        }
    }
}