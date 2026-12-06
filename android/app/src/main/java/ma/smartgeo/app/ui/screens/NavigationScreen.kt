package ma.smartgeo.app.ui.screens

import android.content.Context
import android.graphics.Paint
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.view.MotionEvent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import ma.smartgeo.app.data.LatLng
import ma.smartgeo.app.data.Mission
import ma.smartgeo.app.data.MissionApi
import ma.smartgeo.app.data.NavRoute
import ma.smartgeo.app.data.NavStep
import ma.smartgeo.app.data.Osrm
import ma.smartgeo.app.data.metersBetween
import ma.smartgeo.app.location.LocationTracker
import ma.smartgeo.app.ui.theme.*
import org.json.JSONException
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import java.io.IOException
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private const val OFF_ROUTE_METERS = 50.0     // further than this from the route = off route
private const val PASSED_METERS = 20.0        // closer than this to a maneuver = done
private const val ANNOUNCE_FAR_METERS = 200.0 // "Dans 200 mètres, …"
private const val ANNOUNCE_NEAR_METERS = 50.0 // "Tournez à droite"
private const val REROUTE_DELAY_MS = 15_000L

// ===== Turn-by-turn navigation to a mission, with French voice (Android's own TextToSpeech) =====
@Composable
fun NavigationScreen(missionId: Long, onExit: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var mission by remember { mutableStateOf<Mission?>(null) }
    var hasPermission by remember { mutableStateOf(LocationTracker.hasLocationPermission(context)) }
    var here by remember { mutableStateOf<LatLng?>(null) }
    var bearing by remember { mutableFloatStateOf(0f) }
    var route by remember { mutableStateOf<NavRoute?>(null) }
    var routeError by remember { mutableStateOf<String?>(null) }
    var stepIndex by remember { mutableIntStateOf(1) }
    var toManeuver by remember { mutableDoubleStateOf(0.0) }
    var remaining by remember { mutableDoubleStateOf(0.0) }
    var arrived by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var follow by remember { mutableStateOf(true) }   // the map follows the agent (like Google Maps)
    val progress = remember { NavProgress() }
    val speaker = remember { Speaker(context) }
    val mapView = remember {
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(18.0)
            controller.setCenter(GeoPoint(33.5899, -7.6200))
        }
    }
    // Moving the map by hand stops following; "Recentrer" brings it back
    DisposableEffect(Unit) {
        mapView.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_MOVE) follow = false
            false   // let the map handle the gesture (move, pinch to zoom)
        }
        onDispose {
            mapView.setOnTouchListener(null)
            mapView.onDetach()
        }
    }

    fun say(text: String) {
        if (!muted) speaker.say(text)
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPermission = LocationTracker.hasLocationPermission(context)
    }

    // Screen stays on while navigating; the voice is released when leaving
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            speaker.shutdown()
        }
    }

    LaunchedEffect(missionId) {
        mission = try {
            MissionApi.find(missionId)
        } catch (e: IOException) {
            null
        } catch (e: JSONException) {
            null
        }
        if (mission == null) routeError = "Mission introuvable."
    }

    // GPS every second while this screen is open
    DisposableEffect(hasPermission) {
        if (!hasPermission) return@DisposableEffect onDispose { }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = LocationListener { location ->
            here = LatLng(location.latitude, location.longitude)
            if (location.hasBearing() && location.speed > 1f) bearing = location.bearing
        }
        val provider = if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER
        else LocationManager.NETWORK_PROVIDER
        try {
            manager.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
            manager.getLastKnownLocation(provider)?.let { listener.onLocationChanged(it) }
        } catch (e: SecurityException) {
            hasPermission = false
        }
        onDispose { manager.removeUpdates(listener) }
    }

    // (Re)compute the road route from where the agent is (in its own coroutine, so it isn't cancelled)
    fun computeRoute(from: LatLng, target: Mission, announce: String?) {
        if (progress.routing) return
        progress.routing = true
        scope.launch {
            try {
                val newRoute = Osrm.navRoute(from, target.location)
                progress.reset(newRoute)
                route = newRoute
                stepIndex = 1.coerceAtMost(newRoute.steps.lastIndex)
                routeError = null
                say(announce ?: "Itinéraire vers ${target.title}. ${spokenDistance(newRoute.distanceMeters)}, environ ${durationLabel(newRoute.durationSeconds)}.")
            } catch (e: IOException) {
                routeError = "Itinéraire indisponible (pas d'internet ?)."
            } catch (e: JSONException) {
                routeError = "Aucun itinéraire trouvé."
            } finally {
                progress.routing = false
            }
        }
    }

    // ===== At each GPS position: arrival, off route, next maneuver, voice =====
    LaunchedEffect(here, route, mission) {
        val h = here ?: return@LaunchedEffect
        val m = mission ?: return@LaunchedEffect
        if (arrived) return@LaunchedEffect
        val r = route
        if (r == null) {
            if (routeError == null) computeRoute(h, m, null)
            return@LaunchedEffect
        }

        // Arrived: inside the mission zone → voice + automatic check-in
        if (metersBetween(h, m.location) <= max(m.radiusMeters.toDouble(), 40.0)) {
            arrived = true
            say("Vous êtes arrivé. ${m.title}.")
            if (m.isOpen) {
                scope.launch {
                    try {
                        mission = MissionApi.setStatus(m.id, "ON_SITE", at = h, auto = true)
                    } catch (e: IOException) {
                        // already checked in by the GPS service, or offline
                    } catch (e: JSONException) {
                        // ignore
                    }
                }
            }
            return@LaunchedEffect
        }

        // Off the route for 3 positions in a row → new route
        val (closest, offDistance) = progress.closest(h)
        val now = System.currentTimeMillis()
        if (offDistance > OFF_ROUTE_METERS) {
            progress.offCount++
            if (progress.offCount >= 3 && now - progress.lastReroute > REROUTE_DELAY_MS) {
                progress.lastReroute = now
                progress.offCount = 0
                computeRoute(h, m, "Nouvel itinéraire.")
            }
        } else {
            progress.offCount = 0
        }

        // Next maneuver: skip the ones already passed
        val steps = r.steps
        var k = stepIndex.coerceAtMost(steps.lastIndex)
        while (k < steps.lastIndex &&
            (metersBetween(h, steps[k].location) < PASSED_METERS || closest > progress.stepRouteIndex[k] + 2)
        ) k++
        stepIndex = k
        val distance = metersBetween(h, steps[k].location)
        toManeuver = distance
        remaining = progress.remainingFrom(closest) + offDistance

        // Voice: once far ("Dans 200 mètres, …"), once near ("Tournez à droite")
        if (steps[k].type != "arrive") {
            if (distance in ANNOUNCE_NEAR_METERS..ANNOUNCE_FAR_METERS && progress.announcedFar.add(k)) {
                say("Dans ${roundedMeters(distance)} mètres, ${steps[k].instruction.replaceFirstChar { it.lowercase() }}")
            } else if (distance < ANNOUNCE_NEAR_METERS && progress.announcedNear.add(k)) {
                progress.announcedFar.add(k)
                say(steps[k].instruction)
            }
        }
    }

    // ===== Screen =====
    Box(Modifier.fillMaxSize().background(PageWhite)) {
        NavMap(mapView = mapView, here = here, bearing = bearing, route = route, mission = mission, follow = follow)

        // Right side: zoom + / − and "Recentrer"
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp)
        ) {
            MapButton(Icons.Outlined.Add, "Zoomer") { mapView.controller.zoomIn() }
            Spacer(Modifier.height(8.dp))
            MapButton(Icons.Outlined.Remove, "Dézoomer") { mapView.controller.zoomOut() }
            if (!follow) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    onClick = {
                        follow = true
                        mapView.controller.setZoom(18.0)
                        here?.let { mapView.controller.animateTo(GeoPoint(it.latitude, it.longitude)) }
                    },
                    color = BlueDeep,
                    shape = RoundedCornerShape(50),
                    shadowElevation = 6.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Icon(Icons.Outlined.Navigation, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Recentrer", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Top: instruction banner
        Column(
            Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(12.dp)
        ) {
            val r = route
            val m = mission
            when {
                !hasPermission -> Banner(BlueDeep) {
                    Text("La navigation a besoin de votre position.", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    SgOutlinedButton("Autoriser la localisation", color = Color.White, onClick = {
                        permissionLauncher.launch(LocationTracker.permissions)
                    })
                }
                arrived && m != null -> Banner(Raspberry) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Flag, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Vous êtes arrivé", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(m.title, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                r != null && r.steps.isNotEmpty() -> {
                    val step = r.steps[stepIndex.coerceAtMost(r.steps.lastIndex)]
                    Banner(BlueDeep) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ManeuverIcon(step)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(
                                    distanceLabel(roundedMeters(toManeuver).toDouble()),
                                    color = Color.White,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(step.instruction, color = Color.White, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                    r.steps.getOrNull(stepIndex + 1)?.let { next ->
                        Spacer(Modifier.height(6.dp))
                        Surface(color = BluePale, shape = RoundedCornerShape(8.dp)) {
                            Text(
                                "Puis : ${next.instruction.replaceFirstChar { it.lowercase() }}",
                                color = BlueDeep,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                routeError != null -> Banner(Raspberry) {
                    Text(routeError ?: "", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    val h = here
                    if (h != null && m != null) {
                        Spacer(Modifier.height(8.dp))
                        SgOutlinedButton("Réessayer", color = Color.White, onClick = {
                            routeError = null
                            computeRoute(h, m, null)
                        })
                    }
                }
                else -> Banner(BlueDeep) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            if (here == null) "Recherche du signal GPS…" else "Calcul de l'itinéraire…",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }
        }

        // Bottom: time / distance left, mute, quit
        Surface(
            color = PageWhite,
            shadowElevation = 10.dp,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(
                Modifier
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val r = route
                        when {
                            arrived -> {
                                Text("Arrivé ✓", style = MaterialTheme.typography.headlineSmall, color = BlueDeep)
                                CardLabel("Pointage automatique effectué")
                            }
                            r != null -> {
                                val speed = if (r.durationSeconds > 0) r.distanceMeters / r.durationSeconds else 8.0
                                val seconds = remaining / speed
                                val eta = LocalTime.now().plusSeconds(seconds.toLong()).format(DateTimeFormatter.ofPattern("HH:mm"))
                                Text(durationLabel(seconds), style = MaterialTheme.typography.headlineSmall, color = BlueDeep)
                                CardLabel("${distanceLabel(remaining)} · arrivée vers $eta")
                            }
                            else -> Text(mission?.title ?: "Navigation", style = MaterialTheme.typography.titleMedium, color = Ink)
                        }
                    }
                    IconButton(onClick = { muted = !muted }) {
                        Icon(
                            if (muted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription = if (muted) "Activer la voix" else "Couper la voix",
                            tint = BlueDeep
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (arrived) {
                    SgPrimaryButton("Voir la mission", Icons.Outlined.CheckCircle, onExit)
                } else {
                    SgOutlinedButton("Quitter la navigation", onExit, color = Raspberry)
                }
            }
        }
    }
}

@Composable
private fun MapButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = PageWhite, shape = RoundedCornerShape(10.dp), shadowElevation = 4.dp) {
        Icon(icon, contentDescription = label, tint = Ink, modifier = Modifier.padding(10.dp).size(22.dp))
    }
}

@Composable
private fun Banner(color: Color, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = color, shape = RoundedCornerShape(12.dp), shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

/** Arrow turned in the direction of the maneuver (flag at arrival, loop for roundabouts). */
@Composable
private fun ManeuverIcon(step: NavStep) {
    val size = Modifier.size(48.dp)
    when {
        step.type == "arrive" -> Icon(Icons.Outlined.Flag, contentDescription = null, tint = Color.White, modifier = size)
        step.type.contains("roundabout") || step.type.contains("rotary") ->
            Icon(Icons.Filled.Loop, contentDescription = null, tint = Color.White, modifier = size)
        else -> {
            val angle = when (step.modifier) {
                "uturn" -> 180f
                "sharp right" -> 135f
                "right" -> 90f
                "slight right" -> 45f
                "slight left" -> -45f
                "left" -> -90f
                "sharp left" -> -135f
                else -> 0f
            }
            Icon(Icons.Filled.ArrowUpward, contentDescription = null, tint = Color.White, modifier = size.rotate(angle))
        }
    }
}

// ===== Map that follows the agent, turned in the driving direction (when follow = true) =====
@Composable
private fun NavMap(mapView: MapView, here: LatLng?, bearing: Float, route: NavRoute?, mission: Mission?, follow: Boolean) {
    AndroidView(
        factory = { mapView },
        modifier = Modifier.fillMaxSize().clipToBounds(),
        update = { map ->
            map.overlays.clear()
            route?.points?.map { GeoPoint(it.latitude, it.longitude) }?.takeIf { it.size >= 2 }?.let { points ->
                map.overlays.add(Polyline(map).apply {
                    setPoints(points)
                    outlinePaint.color = android.graphics.Color.WHITE
                    outlinePaint.strokeWidth = 26f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                })
                map.overlays.add(Polyline(map).apply {
                    setPoints(points)
                    outlinePaint.color = Cornflower.toArgb()
                    outlinePaint.strokeWidth = 16f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                })
            }
            mission?.let { m ->
                val target = GeoPoint(m.latitude, m.longitude)
                map.overlays.add(Polygon(map).apply {
                    points = Polygon.pointsAsCircle(target, m.radiusMeters.toDouble())
                    fillPaint.color = android.graphics.Color.argb(35, 196, 43, 107)
                    outlinePaint.color = Raspberry.toArgb()
                    outlinePaint.strokeWidth = 3f
                })
                map.overlays.add(mapDot(map, target, Raspberry.toArgb(), 60))
            }
            here?.let { h ->
                val point = GeoPoint(h.latitude, h.longitude)
                map.overlays.add(mapDot(map, point, BlueDeep.toArgb(), 64))
                if (follow) {
                    map.controller.setCenter(point)
                    map.mapOrientation = -bearing
                }
            }
            map.invalidate()
        }
    )
}

// ===== Progress along the route (plain object: not shown on screen) =====
private class NavProgress {
    var routing = false
    var offCount = 0
    var lastReroute = 0L
    val announcedFar = mutableSetOf<Int>()
    val announcedNear = mutableSetOf<Int>()
    var points: List<LatLng> = emptyList()
    var stepRouteIndex: List<Int> = emptyList()
    private var cumulative: DoubleArray = DoubleArray(0)

    fun reset(route: NavRoute) {
        points = route.points
        announcedFar.clear()
        announcedNear.clear()
        offCount = 0
        cumulative = DoubleArray(points.size)
        for (i in 1 until points.size) cumulative[i] = cumulative[i - 1] + metersBetween(points[i - 1], points[i])
        // Index of the route point closest to each maneuver (searching forward)
        var from = 0
        stepRouteIndex = route.steps.map { step ->
            var best = from
            var bestDistance = Double.MAX_VALUE
            for (i in from until points.size) {
                val d = metersBetween(points[i], step.location)
                if (d < bestDistance) {
                    bestDistance = d
                    best = i
                }
            }
            from = best
            best
        }
    }

    /** Closest route point to the agent: (index, distance in meters). */
    fun closest(here: LatLng): Pair<Int, Double> {
        var best = 0
        var bestDistance = Double.MAX_VALUE
        points.forEachIndexed { i, p ->
            val d = metersBetween(here, p)
            if (d < bestDistance) {
                bestDistance = d
                best = i
            }
        }
        return best to (if (points.isEmpty()) 0.0 else bestDistance)
    }

    fun remainingFrom(index: Int): Double =
        if (cumulative.isEmpty()) 0.0 else cumulative.last() - cumulative[index.coerceIn(0, cumulative.lastIndex)]
}

// ===== French voice =====
private class Speaker(context: Context) : TextToSpeech.OnInitListener {
    private var ready = false
    private val tts = TextToSpeech(context.applicationContext, this)

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale.FRENCH
            ready = true
        }
    }

    fun say(text: String) {
        if (ready) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "smartgeo-navigation")
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}

private fun roundedMeters(meters: Double): Int =
    if (meters >= 100) ((meters / 50).roundToInt() * 50) else ((meters / 10).roundToInt() * 10).coerceAtLeast(10)

private fun spokenDistance(meters: Double): String =
    if (meters < 1000) "${roundedMeters(meters)} mètres"
    else String.format(Locale.FRENCH, "%.1f kilomètres", meters / 1000)
