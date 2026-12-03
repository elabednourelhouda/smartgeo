package ma.smartgeo.app.ui.screens

import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.Position
import ma.smartgeo.app.data.Schedule
import ma.smartgeo.app.data.SharingState
import ma.smartgeo.app.data.SharingStatus
import ma.smartgeo.app.location.LocationTracker
import ma.smartgeo.app.ui.theme.*
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon

private const val REFRESH_MS = 10_000L   // refresh the map every 10 s

@Composable
fun PositionScreen(onOpenAddress: () -> Unit) {
    val repo = AppData.repository
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var sharing by remember { mutableStateOf<SharingState?>(null) }
    var schedule by remember { mutableStateOf<Schedule?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun frequency() = schedule?.frequency ?: 30

    // Resume = tell the server + start the GPS service
    fun resume() {
        scope.launch {
            busy = true
            error = null
            sharing = repo.setSharing(true)
            LocationTracker.start(context, frequency())
            busy = false
        }
    }

    // The user answers the permission popup
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (LocationTracker.hasLocationPermission(context)) {
            resume()
        } else {
            error = "Sans l'autorisation de localisation, votre position ne peut pas être partagée."
        }
    }

    fun setSharing(active: Boolean) {
        if (active) {
            if (LocationTracker.hasLocationPermission(context)) resume()
            else askPermission.launch(LocationTracker.permissions)
        } else {
            // Pause = stop the GPS right away, then tell the server
            LocationTracker.stop(context)
            scope.launch {
                busy = true
                sharing = repo.setSharing(false)
                busy = false
            }
        }
    }

    // Load, (re)start the GPS if sharing is on, then refresh every 10 s
    LaunchedEffect(Unit) {
        sharing = repo.getSharingState()
        schedule = repo.getSchedule()
        if (sharing?.status != SharingStatus.PAUSED && LocationTracker.hasLocationPermission(context)) {
            LocationTracker.start(context, frequency())
        }
        while (true) {
            delay(REFRESH_MS)
            sharing = repo.getSharingState()
        }
    }

    Column(Modifier.fillMaxSize()) {
        // ===== Map (+ search bar on top) =====
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            OsmMap(
                position = sharing?.lastPosition,
                active = sharing?.status == SharingStatus.SHARING,
                modifier = Modifier.fillMaxSize()
            )

            // Search bar: opens "Aller à une adresse"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(14.dp)
                    .fillMaxWidth()
                    .shadow(4.dp, RoundedCornerShape(8.dp))
                    .background(PageWhite, RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenAddress)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = Graphite)
                Spacer(Modifier.width(10.dp))
                Text("Aller à une adresse…", style = MaterialTheme.typography.bodyMedium, color = Graphite)
            }
        }

        HorizontalDivider(color = Line)

        // ===== Sharing panel =====
        Column(Modifier.padding(20.dp)) {
            val s = sharing
            if (s == null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Cornflower)
                }
                return@Column
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when (s.status) {
                            SharingStatus.SHARING -> "Partage actif"
                            SharingStatus.PAUSED -> "Partage suspendu"
                            SharingStatus.STALE -> "Position ancienne"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink
                    )
                    Text(
                        when (s.status) {
                            SharingStatus.SHARING -> {
                                val accuracy = s.lastPosition?.accuracy?.toInt()?.let { "Précision $it m · " } ?: ""
                                accuracy + "envoi " + frequencyLabel(frequency())
                            }
                            SharingStatus.PAUSED -> "Votre position n'est plus envoyée."
                            SharingStatus.STALE -> "Aucune position récente. Appuyez sur « Reprendre » pour partager."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Graphite
                    )
                }
                SharingPill(s.status)
            }

            error?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = RaspberryDeep)
            }

            Spacer(Modifier.height(16.dp))

            if (s.status == SharingStatus.SHARING) {
                // Raspberry outline: the user can always stop sharing
                OutlinedButton(
                    onClick = { setSharing(false) },
                    enabled = !busy,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Raspberry),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RaspberryDeep),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Suspendre le partage", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Button(
                    onClick = { setSharing(true) },
                    enabled = !busy,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BlueDeep, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Reprendre le partage", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

// ===== OpenStreetMap map (osmdroid), shown inside Compose =====
@Composable
private fun OsmMap(position: Position?, active: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current

    // Create the map only once
    val mapView = remember {
        // OpenStreetMap asks every app to identify itself
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)   // pinch to zoom
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
            controller.setZoom(16.0)
            controller.setCenter(GeoPoint(33.5731, -7.5898))   // Casablanca by default
        }
    }
    DisposableEffect(Unit) { onDispose { mapView.onDetach() } }

    AndroidView(
        factory = { mapView },
        modifier = modifier.clipToBounds(),
        update = { map ->
            map.overlays.clear()
            if (position != null) {
                val point = GeoPoint(position.latitude, position.longitude)
                val dotColor = if (active) Cornflower else Violet   // blue = sharing, violet = paused (like the web)

                // Light circle = GPS accuracy
                val accuracyCircle = Polygon(map).apply {
                    points = Polygon.pointsAsCircle(point, position.accuracy.toDouble().coerceAtLeast(25.0))
                    fillPaint.color = dotColor.copy(alpha = 0.18f).toArgb()
                    outlinePaint.color = dotColor.copy(alpha = 0.4f).toArgb()
                    outlinePaint.strokeWidth = 2f
                }
                map.overlays.add(accuracyCircle)

                // The dot: colored circle with a white outline
                val marker = Marker(map).apply {
                    this.position = point
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = dotDrawable(dotColor.toArgb())
                    setInfoWindow(null)
                }
                map.overlays.add(marker)
                map.controller.animateTo(point)
            }
            map.invalidate()
        }
    )
}

private fun dotDrawable(color: Int): Drawable = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(color)
    setStroke(10, android.graphics.Color.WHITE)
    setSize(60, 60)
}