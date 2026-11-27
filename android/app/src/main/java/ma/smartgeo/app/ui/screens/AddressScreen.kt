package ma.smartgeo.app.ui.screens

import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.Place
import ma.smartgeo.app.data.Position
import ma.smartgeo.app.data.Route
import ma.smartgeo.app.ui.theme.*
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.util.Locale
import androidx.compose.ui.draw.clipToBounds

@Composable
fun AddressScreen(onBack: () -> Unit) {
    val repo = AppData.repository
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>?>(null) }   // null = no search yet
    var searching by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Place?>(null) }
    var route by remember { mutableStateOf<Route?>(null) }
    var start by remember { mutableStateOf<Position?>(null) }

    LaunchedEffect(Unit) { start = repo.getSharingState().lastPosition }

    fun search() {
        if (query.isBlank()) return
        focus.clearFocus()   // close the keyboard
        scope.launch {
            searching = true
            results = repo.searchAddress(query.trim())
            searching = false
        }
    }

    fun choose(place: Place) {
        selected = place
        route = null
        scope.launch { route = repo.getRoute(place) }
    }

    fun backToResults() {
        selected = null
        route = null
    }

    // Phone "back" button on the route: go back to the results first
    BackHandler(enabled = selected != null) { backToResults() }

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar("Aller à une adresse", onBack = { if (selected != null) backToResults() else onBack() })

        val place = selected
        if (place == null) {
            // ===== 1. Search =====
            Column(
                Modifier
                    .fillMaxSize()
                    .imePadding()
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Adresse, lieu, quartier…") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search() }),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Cornflower,
                            unfocusedBorderColor = Silver,
                            cursorColor = BlueDeep
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = { search() },
                        modifier = Modifier
                            .size(56.dp)
                            .background(BlueDeep, RoundedCornerShape(8.dp))
                    ) {
                        Icon(Icons.Outlined.Search, contentDescription = "Rechercher", tint = Color.White)
                    }
                }

                Spacer(Modifier.height(16.dp))

                val list = results
                when {
                    searching -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Cornflower)
                    }
                    list == null -> Text(
                        "Tapez une adresse puis lancez la recherche.\nExemples : Twin Center, gare Casa Voyageurs, Mosquée Hassan II.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Graphite
                    )
                    list.isEmpty() -> Text(
                        "Aucune adresse trouvée. Essayez un autre nom.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Graphite
                    )
                    else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(list) { p -> PlaceRow(p) { choose(p) } }
                    }
                }
            }
        } else {
            // ===== 2. Route on the map =====
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                RouteMap(start = start, destination = place, route = route)
            }
            HorizontalDivider(color = Line)

            Column(Modifier.padding(20.dp)) {
                Text(place.name, style = MaterialTheme.typography.titleMedium, color = Ink)
                Text(place.address, style = MaterialTheme.typography.bodySmall, color = Graphite)
                Spacer(Modifier.height(14.dp))

                val r = route
                if (r == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = Cornflower, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Calcul de l'itinéraire…", style = MaterialTheme.typography.bodyMedium, color = Graphite)
                    }
                } else {
                    Row {
                        RouteStat("Distance", String.format(Locale.FRENCH, "%.1f km", r.distanceMeters / 1000), Modifier.weight(1f))
                        RouteStat("Durée estimée", "${(r.durationSeconds / 60).toInt().coerceAtLeast(1)} min", Modifier.weight(1f))
                        RouteStat("Mode", "Voiture", Modifier.weight(1f))
                    }
                }

                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = { backToResults() },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Cornflower),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BlueDeep),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Nouvelle recherche", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

// One search result: pin icon + name + address
@Composable
private fun PlaceRow(place: Place, onClick: () -> Unit) {
    SgCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .background(BlushBg, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Place, contentDescription = null, tint = RaspberryDeep)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(place.name, style = MaterialTheme.typography.titleSmall, color = Ink)
                Text(place.address, style = MaterialTheme.typography.bodySmall, color = Graphite)
            }
        }
    }
}

@Composable
private fun RouteStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Graphite)
        Text(value, style = MaterialTheme.typography.titleMedium, color = if (label == "Distance") BlueDeep else Ink)
    }
}

// ===== Map with the route: cornflower line + white outline, blue start, raspberry arrival (like the web) =====
@Composable
private fun RouteMap(start: Position?, destination: Place, route: Route?) {
    val context = LocalContext.current
    val mapView = remember {
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
            controller.setZoom(14.0)
            controller.setCenter(GeoPoint(destination.latitude, destination.longitude))
        }
    }
    DisposableEffect(Unit) { onDispose { mapView.onDetach() } }

    AndroidView(
        factory = { mapView },
        modifier = Modifier.fillMaxSize().clipToBounds(),
        update = { map ->
            map.overlays.clear()
            val dest = GeoPoint(destination.latitude, destination.longitude)
            val startPoint = start?.let { GeoPoint(it.latitude, it.longitude) }
            val routePoints = route?.points?.map { GeoPoint(it.latitude, it.longitude) } ?: emptyList()

            if (routePoints.size >= 2) {
                // White outline, then the cornflower line on top
                map.overlays.add(Polyline(map).apply {
                    setPoints(routePoints)
                    outlinePaint.color = android.graphics.Color.WHITE
                    outlinePaint.strokeWidth = 20f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                })
                map.overlays.add(Polyline(map).apply {
                    setPoints(routePoints)
                    outlinePaint.color = Cornflower.toArgb()
                    outlinePaint.strokeWidth = 11f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                })
            }
            startPoint?.let { map.overlays.add(dotMarker(map, it, Cornflower.toArgb())) }
            map.overlays.add(dotMarker(map, dest, Raspberry.toArgb()))

            // Zoom so the whole route is visible
            val all = routePoints + listOfNotNull(startPoint) + dest
            if (all.size >= 2) {
                map.post { map.zoomToBoundingBox(BoundingBox.fromGeoPoints(all), true, 120) }
            }
            map.invalidate()
        }
    )
}

private fun dotMarker(map: MapView, point: GeoPoint, color: Int): Marker = Marker(map).apply {
    position = point
    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    icon = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke(10, android.graphics.Color.WHITE)
        setSize(60, 60)
    }
    setInfoWindow(null)
}