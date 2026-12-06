package ma.smartgeo.app.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

// ===== Turn-by-turn route (OSRM with steps), instructions translated to French =====

/** One maneuver: "Tournez à droite sur Bd Zerktouni", at [location]. */
data class NavStep(
    val instruction: String,
    val location: LatLng,
    val type: String,        // OSRM maneuver type: turn, roundabout, arrive...
    val modifier: String?    // left, right, slight left, uturn...
)

data class NavRoute(
    val points: List<LatLng>,
    val steps: List<NavStep>,
    val distanceMeters: Double,
    val durationSeconds: Double
)

object Osrm {

    suspend fun navRoute(from: LatLng, to: LatLng, io: CoroutineDispatcher = Dispatchers.IO): NavRoute = withContext(io) {
        val url = URI.create(
            "https://router.project-osrm.org/route/v1/driving/" +
                    "${from.longitude},${from.latitude};${to.longitude},${to.latitude}" +
                    "?overview=full&geometries=geojson&steps=true"
        ).toURL()
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "SmartGeo-school-project")
        }
        try {
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val route = json.getJSONArray("routes").getJSONObject(0)
            val coordinates = route.getJSONObject("geometry").getJSONArray("coordinates")
            val points = (0 until coordinates.length()).map { i ->
                val c = coordinates.getJSONArray(i)
                LatLng(latitude = c.getDouble(1), longitude = c.getDouble(0))
            }
            val steps = mutableListOf<NavStep>()
            val legs = route.getJSONArray("legs")
            for (l in 0 until legs.length()) {
                val array = legs.getJSONObject(l).getJSONArray("steps")
                for (s in 0 until array.length()) {
                    val step = array.getJSONObject(s)
                    val maneuver = step.getJSONObject("maneuver")
                    val location = maneuver.getJSONArray("location")
                    val type = maneuver.getString("type")
                    val modifier = maneuver.optString("modifier").ifBlank { null }
                    val exit = if (maneuver.has("exit")) maneuver.getInt("exit") else null
                    steps += NavStep(
                        instruction = frenchInstruction(type, modifier, step.optString("name"), exit),
                        location = LatLng(location.getDouble(1), location.getDouble(0)),
                        type = type,
                        modifier = modifier
                    )
                }
            }
            NavRoute(points, steps, route.getDouble("distance"), route.getDouble("duration"))
        } finally {
            connection.disconnect()
        }
    }

    /** Road path through a day of GPS points (max 100 points for the public server): path + meters. */
    suspend fun routeThrough(points: List<LatLng>, io: CoroutineDispatcher = Dispatchers.IO): Pair<List<LatLng>, Double> = withContext(io) {
        // Points closer than 60 m are merged (otherwise OSRM circles around the block to reach each one)
        val kept = mutableListOf<LatLng>()
        points.forEachIndexed { i, p ->
            val previous = kept.lastOrNull()
            when {
                previous == null || metersBetween(previous, p) >= 60.0 -> kept += p
                i == points.lastIndex -> kept[kept.lastIndex] = p
            }
        }
        val step = (kept.size + 99) / 100
        val sample = kept.filterIndexed { i, _ -> i % step == 0 || i == kept.lastIndex }
        val coordinates = sample.joinToString(";") { "${it.longitude},${it.latitude}" }
        val url = URI.create("https://router.project-osrm.org/route/v1/driving/$coordinates?overview=full&geometries=geojson&continue_straight=false").toURL()
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "SmartGeo-school-project")
        }
        try {
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val route = json.getJSONArray("routes").getJSONObject(0)
            val line = route.getJSONObject("geometry").getJSONArray("coordinates")
            val path = (0 until line.length()).map { i ->
                val c = line.getJSONArray(i)
                LatLng(latitude = c.getDouble(1), longitude = c.getDouble(0))
            }
            path to route.getDouble("distance")
        } finally {
            connection.disconnect()
        }
    }

    /** OSRM maneuver → French sentence. */
    fun frenchInstruction(type: String, modifier: String?, name: String, exit: Int?): String {
        val onto = if (name.isBlank()) "" else " sur $name"
        val direction = when (modifier) {
            "left" -> "à gauche"
            "right" -> "à droite"
            "slight left" -> "légèrement à gauche"
            "slight right" -> "légèrement à droite"
            "sharp left" -> "franchement à gauche"
            "sharp right" -> "franchement à droite"
            "uturn" -> "demi-tour"
            else -> "tout droit"
        }
        return when (type) {
            "depart" -> "Partez$onto"
            "arrive" -> "Vous êtes arrivé à destination"
            "turn", "end of road" -> when (modifier) {
                "uturn" -> "Faites demi-tour$onto"
                "straight", null -> "Continuez tout droit$onto"
                else -> "Tournez $direction$onto"
            }
            "new name", "continue" -> if (modifier == null || modifier == "straight") "Continuez$onto" else "Continuez $direction$onto"
            "merge" -> "Rejoignez la voie$onto"
            "on ramp" -> "Prenez la bretelle$onto"
            "off ramp" -> "Prenez la sortie$onto"
            "fork" -> "À l'embranchement, restez $direction$onto"
            "roundabout", "rotary" ->
                if (exit != null) "Au rond-point, prenez la ${if (exit == 1) "1re" else "${exit}e"} sortie$onto"
                else "Prenez le rond-point$onto"
            "roundabout turn" -> "Au rond-point, tournez $direction$onto"
            "exit roundabout", "exit rotary" -> "Sortez du rond-point$onto"
            else -> "Continuez$onto"
        }
    }
}
