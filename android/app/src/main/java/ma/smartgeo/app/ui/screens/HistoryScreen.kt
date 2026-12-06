package ma.smartgeo.app.ui.screens

import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ma.smartgeo.app.data.ApiClient
import ma.smartgeo.app.data.LatLng
import ma.smartgeo.app.data.Osrm
import ma.smartgeo.app.data.metersBetween
import ma.smartgeo.app.ui.theme.*
import org.json.JSONArray
import org.json.JSONException
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val STOP_RADIUS_M = 60.0      // same rule as the web: 60 m…
private const val STOP_MIN_MINUTES = 5L     // …for at least 5 minutes

private data class TrackPoint(val at: Instant, val place: LatLng)
private data class Stop(val place: LatLng, val from: Instant, val to: Instant, val minutes: Long)

// ===== "Mon historique": the agent sees his own route and stops (today or yesterday) =====
@Composable
fun HistoryScreen(onBack: () -> Unit) {
    var daysAgo by remember { mutableIntStateOf(0) }                    // 0 = today, 1 = yesterday
    var points by remember { mutableStateOf<List<TrackPoint>?>(null) }  // null = loading
    var road by remember { mutableStateOf<List<LatLng>?>(null) }
    var roadMeters by remember { mutableStateOf<Double?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(daysAgo) {
        points = null
        road = null
        roadMeters = null
        error = null
        val zone = ZoneId.systemDefault()
        val date = LocalDate.now().minusDays(daysAgo.toLong())
        val from = date.atStartOfDay(zone).toInstant()
        val to = if (daysAgo == 0) Instant.now() else date.plusDays(1).atStartOfDay(zone).toInstant()
        try {
            val array = JSONArray(ApiClient.get("/api/positions/history?from=$from&to=$to"))
            val list = (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                TrackPoint(Instant.parse(o.getString("recordedAt")), LatLng(o.getDouble("latitude"), o.getDouble("longitude")))
            }.sortedBy { it.at }
            points = list
            if (list.size >= 2) {
                val (path, meters) = Osrm.routeThrough(list.map { it.place })
                road = path
                roadMeters = meters
            }
        } catch (e: IOException) {
            if (points == null) {
                error = e.message ?: "Serveur injoignable."
                points = emptyList()
            }   // else: only the road (OSRM) failed → straight lines
        } catch (e: JSONException) {
            if (points == null) points = emptyList()
        }
    }

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar("Mon historique", onBack = onBack)

        // Today / yesterday
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DayChip("Aujourd'hui", daysAgo == 0) { daysAgo = 0 }
            DayChip("Hier", daysAgo == 1) { daysAgo = 1 }
        }

        val list = points
        if (list == null) {
            Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Cornflower)
            }
            return@Column
        }
        if (list.isEmpty()) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    error ?: "Aucune position enregistrée ce jour-là.",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (error != null) RaspberryDeep else Ink
                )
                Text(
                    "Votre trajet apparaît ici quand le partage de position est actif (onglet Position).",
                    style = MaterialTheme.typography.bodySmall,
                    color = Graphite
                )
            }
            return@Column
        }

        val stops = remember(list) { findStops(list) }
        val straight = list.zipWithNext { a, b -> metersBetween(a.place, b.place) }.sum()
        val meters = roadMeters ?: straight
        val total = Duration.between(list.first().at, list.last().at).toMinutes()

        Box(
            Modifier
                .fillMaxWidth()
                .height(280.dp)
        ) {
            TrackMap(list, road, stops)
        }
        HorizontalDivider(color = Line)

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            // Summary
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Distance", distanceLabel(meters), Modifier.weight(1f))
                Stat("Durée", durationLabel(total * 60.0), Modifier.weight(1f))
                Stat("Arrêts", "${stops.size}", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "De ${formatTime(list.first().at)} à ${formatTime(list.last().at)} · ${list.size} positions GPS",
                style = MaterialTheme.typography.bodySmall,
                color = Graphite
            )

            // Legend
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LegendDot(Cornflower)
                Text(" Départ   ", style = MaterialTheme.typography.bodySmall, color = Graphite)
                LegendDot(BlueDeep)
                Text(" Arrêt   ", style = MaterialTheme.typography.bodySmall, color = Graphite)
                LegendDot(Raspberry)
                Text(" Dernière position", style = MaterialTheme.typography.bodySmall, color = Graphite)
            }

            // Stops
            Spacer(Modifier.height(20.dp))
            Text("MES ARRÊTS (5 MIN OU PLUS)", style = MaterialTheme.typography.labelSmall, color = Graphite)
            Spacer(Modifier.height(4.dp))
            if (stops.isEmpty()) {
                Text("Aucun arrêt.", style = MaterialTheme.typography.bodyMedium, color = Graphite, modifier = Modifier.padding(vertical = 8.dp))
            }
            stops.forEachIndexed { i, stop ->
                if (i > 0) HorizontalDivider(color = Line)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 10.dp)) {
                    Text("${formatTime(stop.from)} → ${formatTime(stop.to)}", style = MaterialTheme.typography.bodyMedium, color = Ink, modifier = Modifier.weight(1f))
                    Text(durationLabel(stop.minutes * 60.0), style = MaterialTheme.typography.labelLarge, color = BlueDeep)
                }
            }
        }
    }
}

@Composable
private fun DayChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) Color.White else Ink,
        modifier = Modifier
            .background(if (selected) BlueDeep else PageWhite, RoundedCornerShape(50))
            .border(1.dp, if (selected) BlueDeep else Silver, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp)
    )
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(
        modifier
            .border(1.dp, Line, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Graphite)
        Text(value, style = MaterialTheme.typography.titleMedium, color = BlueDeep)
    }
}

@Composable
private fun LegendDot(color: Color) {
    Box(Modifier.size(10.dp).background(color, CircleShape))
}

// ===== Map: road path + start + stops + last position =====
@Composable
private fun TrackMap(points: List<TrackPoint>, road: List<LatLng>?, stops: List<Stop>) {
    val context = LocalContext.current
    val mapView = remember {
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(14.0)
        }
    }
    DisposableEffect(Unit) { onDispose { mapView.onDetach() } }

    AndroidView(
        factory = { mapView },
        modifier = Modifier.fillMaxSize().clipToBounds(),
        update = { map ->
            map.overlays.clear()
            val path = (road ?: points.map { it.place }).map { GeoPoint(it.latitude, it.longitude) }
            if (path.size >= 2) {
                map.overlays.add(Polyline(map).apply {
                    setPoints(path)
                    outlinePaint.color = android.graphics.Color.WHITE
                    outlinePaint.strokeWidth = 16f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                })
                map.overlays.add(Polyline(map).apply {
                    setPoints(path)
                    outlinePaint.color = Cornflower.toArgb()
                    outlinePaint.strokeWidth = 9f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                })
            }
            val first = points.first().place
            val last = points.last().place
            map.overlays.add(mapDot(map, GeoPoint(first.latitude, first.longitude), Cornflower.toArgb(), 44))
            stops.forEach { s -> map.overlays.add(mapDot(map, GeoPoint(s.place.latitude, s.place.longitude), BlueDeep.toArgb(), 46)) }
            map.overlays.add(mapDot(map, GeoPoint(last.latitude, last.longitude), Raspberry.toArgb(), 56))

            val all = points.map { GeoPoint(it.place.latitude, it.place.longitude) }
            if (all.size >= 2) {
                map.post { map.zoomToBoundingBox(BoundingBox.fromGeoPoints(all), false, 80) }
            } else {
                map.controller.setCenter(all.first())
                map.controller.setZoom(16.0)
            }
            map.invalidate()
        }
    )
}

/** Same rule as the web: the agent stayed within 60 m for at least 5 minutes. */
private fun findStops(points: List<TrackPoint>): List<Stop> {
    val stops = mutableListOf<Stop>()
    var i = 0
    while (i < points.size) {
        var lat = points[i].place.latitude
        var lng = points[i].place.longitude
        var j = i
        while (j + 1 < points.size && metersBetween(LatLng(lat, lng), points[j + 1].place) <= STOP_RADIUS_M) {
            j++
            val n = j - i + 1
            lat += (points[j].place.latitude - lat) / n
            lng += (points[j].place.longitude - lng) / n
        }
        val minutes = Duration.between(points[i].at, points[j].at).toMinutes()
        if (j > i && minutes >= STOP_MIN_MINUTES) {
            stops += Stop(LatLng(lat, lng), points[i].at, points[j].at, minutes)
            i = j + 1
        } else {
            i++
        }
    }
    return stops
}
