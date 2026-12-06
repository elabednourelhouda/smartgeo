package ma.smartgeo.app.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.core.content.FileProvider
import androidx.compose.material.icons.outlined.PhotoCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Directions
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.LatLng
import ma.smartgeo.app.data.Mission
import ma.smartgeo.app.data.MissionApi
import ma.smartgeo.app.data.NavRoute
import ma.smartgeo.app.data.Osrm
import ma.smartgeo.app.ui.theme.*
import org.json.JSONException
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import java.io.IOException

// ===== One mission: map, details, and the buttons to move it forward =====
@Composable
fun MissionScreen(missionId: Long, onBack: () -> Unit, onNavigate: (Long) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mission by remember { mutableStateOf<Mission?>(null) }
    var number by remember { mutableIntStateOf(0) }
    var notFound by remember { mutableStateOf(false) }
    var here by remember { mutableStateOf<LatLng?>(null) }
    var route by remember { mutableStateOf<NavRoute?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showFinish by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            val list = MissionApi.today()
            val found = list.firstOrNull { it.id == missionId }
            mission = found
            number = list.indexOfFirst { it.id == missionId } + 1
            notFound = found == null
            error = null
        } catch (e: IOException) {
            error = e.message ?: "Serveur injoignable."
        } catch (e: JSONException) {
            error = "Réponse du serveur illisible."
        }
    }

    LaunchedEffect(missionId) {
        load()
        here = phoneLocation(context)
            ?: AppData.repository.getSharingState().lastPosition?.let { LatLng(it.latitude, it.longitude) }
        val m = mission
        val h = here
        if (m != null && h != null && m.isOpen) {
            route = try {
                Osrm.navRoute(h, m.location)
            } catch (e: IOException) {
                null
            } catch (e: JSONException) {
                null
            }
        }
    }

    fun act(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            error = null
            try {
                block()
                load()
            } catch (e: IOException) {
                error = e.message ?: "Action impossible."
            } catch (e: JSONException) {
                error = "Réponse du serveur illisible."
            }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar(if (number > 0) "Mission $number" else "Mission", onBack = onBack)

        val m = mission
        if (m == null) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                when {
                    notFound -> Text("Cette mission n'existe plus (supprimée par l'administrateur).", color = Graphite)
                    error != null -> Text(error ?: "", color = RaspberryDeep)
                    else -> CircularProgressIndicator(color = Cornflower)
                }
            }
            return@Column
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(240.dp)
        ) {
            MissionMap(m, here, route)
        }
        HorizontalDivider(color = Line)

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MissionNumber(number, m, 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.title, style = MaterialTheme.typography.titleLarge, color = Ink)
                    m.plannedTime?.let { CardLabel("Prévue à $it") }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MissionStatusPill(m)
                if (m.late) {
                    Spacer(Modifier.width(6.dp))
                    LatePill()
                }
            }

            Spacer(Modifier.height(14.dp))
            if (m.address.isNotBlank()) InfoLine(Icons.Outlined.Place, m.address)
            route?.let { InfoLine(Icons.Outlined.Directions, "${distanceLabel(it.distanceMeters)} · ${durationLabel(it.durationSeconds)} en voiture") }
            m.startedAt?.let { InfoLine(Icons.Outlined.DirectionsCar, "Parti à ${formatTime(it)}") }
            m.arrivedAt?.let {
                InfoLine(Icons.Outlined.MyLocation, "Arrivé à ${formatTime(it)} · " + if (m.autoCheckIn) "pointage automatique (GPS)" else "pointage manuel")
            }
            m.completedAt?.let { InfoLine(Icons.Outlined.CheckCircle, "Terminée à ${formatTime(it)}") }
            if (m.proofUrl != null) InfoLine(Icons.Outlined.PhotoCamera, "Photo de preuve envoyée à l'administrateur")

            if (m.description.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                CardLabel("À faire sur place")
                Text(m.description, style = MaterialTheme.typography.bodyMedium, color = Ink)
            }
            m.report?.let {
                Spacer(Modifier.height(12.dp))
                SgCard(background = GreyPale) {
                    CardLabel("Compte rendu")
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Ink)
                }
            }
            error?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = RaspberryDeep)
            }

            // ===== Actions =====
            Spacer(Modifier.height(18.dp))
            when (m.status) {
                "TODO" -> {
                    SgPrimaryButton("Démarrer l'itinéraire", Icons.Outlined.Navigation, enabled = !busy, onClick = {
                        act {
                            MissionApi.setStatus(m.id, "ON_THE_WAY", phoneLocation(context) ?: here)
                            onNavigate(m.id)
                        }
                    })
                    Spacer(Modifier.height(8.dp))
                    SgOutlinedButton("Je suis déjà sur place", enabled = !busy, onClick = {
                        act { MissionApi.setStatus(m.id, "ON_SITE", phoneLocation(context) ?: here) }
                    })
                }
                "ON_THE_WAY" -> {
                    SgPrimaryButton("Reprendre la navigation", Icons.Outlined.Navigation, enabled = !busy, onClick = { onNavigate(m.id) })
                    Spacer(Modifier.height(8.dp))
                    SgOutlinedButton("Je suis arrivé", enabled = !busy, onClick = {
                        act { MissionApi.setStatus(m.id, "ON_SITE", phoneLocation(context) ?: here) }
                    })
                }
                "ON_SITE" -> SgPrimaryButton("Terminer la mission", Icons.Outlined.CheckCircle, enabled = !busy, onClick = { showFinish = true })
                "DONE" -> SgCard(background = BluePale, borderColor = BluePale) {
                    Text("Mission terminée ✓", style = MaterialTheme.typography.titleSmall, color = BlueDeep)
                }
                else -> SgCard(background = GreyPale) {
                    Text("Mission annulée par l'administrateur.", style = MaterialTheme.typography.titleSmall, color = Graphite)
                }
            }
            if (m.isOpen) {
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { openInMapsApp(context, m) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Map, contentDescription = null, tint = BlueDeep, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ouvrir dans Google Maps", color = BlueDeep)
                }
            }
        }
    }

    val m = mission
    if (showFinish && m != null) {
        FinishDialog(
            onDismiss = { showFinish = false },
            onConfirm = { report, photo ->
                showFinish = false
                act {
                    // 1. the photo proof (the agent is still "Sur place"), 2. the mission is done
                    if (photo != null) MissionApi.uploadProof(m.id, photo)
                    MissionApi.setStatus(m.id, "DONE", phoneLocation(context) ?: here, report = report)
                }
            }
        )
    }
}

@Composable
private fun InfoLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Icon(icon, contentDescription = null, tint = BlueDeep, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Ink)
    }
}

@Composable
private fun FinishDialog(onDismiss: () -> Unit, onConfirm: (String, ByteArray?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<ByteArray?>(null) }        // JPEG ready to send
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var preparing by remember { mutableStateOf(false) }

    // Android's camera app takes the photo and writes it into our private cache (FileProvider)
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = photoUri
        if (ok && uri != null) {
            preparing = true
            scope.launch {
                val bitmap = withContext(Dispatchers.IO) { loadScaled(context, uri) }
                preview = bitmap
                photo = bitmap?.let { withContext(Dispatchers.IO) { toJpeg(it) } }
                preparing = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PageWhite,
        title = { Text("Terminer la mission", color = Ink) },
        text = {
            Column {
                Text("Photo de preuve (PV, travail fait…) :", style = MaterialTheme.typography.bodyMedium, color = Graphite)
                Spacer(Modifier.height(8.dp))
                val bitmap = preview
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Photo de preuve",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, Line, RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.height(6.dp))
                }
                SgOutlinedButton(
                    text = when {
                        preparing -> "Préparation de la photo…"
                        bitmap == null -> "📷 Prendre une photo"
                        else -> "📷 Reprendre la photo"
                    },
                    enabled = !preparing,
                    onClick = {
                        val uri = newPhotoUri(context)
                        photoUri = uri
                        camera.launch(uri)
                    }
                )
                Spacer(Modifier.height(14.dp))
                Text("Compte rendu (facultatif) :", style = MaterialTheme.typography.bodyMedium, color = Graphite)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = report,
                    onValueChange = { if (it.length <= 1000) report = it },
                    placeholder = { Text("Ex. Travaux contrôlés, PV signé.") },
                    minLines = 3,
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Cornflower, unfocusedBorderColor = Silver, cursorColor = BlueDeep),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !preparing, onClick = { onConfirm(report.trim(), photo) }) {
                Text(if (photo != null) "Envoyer et terminer" else "Terminer", color = BlueDeep)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler", color = Graphite) }
        }
    )
}

/** Empty file in the app's private cache, shared with the camera app through the FileProvider. */
private fun newPhotoUri(context: Context): Uri {
    val folder = File(context.cacheDir, "photos").apply { mkdirs() }
    val file = File(folder, "preuve-${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

/** Reads the photo, turned the right way up, at most 1280 px wide/high (smaller upload). */
private fun loadScaled(context: Context, uri: Uri): Bitmap? = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > MAX_PHOTO_PX) {
                val ratio = MAX_PHOTO_PX.toFloat() / longest
                decoder.setTargetSize((info.size.width * ratio).toInt(), (info.size.height * ratio).toInt())
            }
        }
    } else {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
            BitmapFactory.decodeStream(input, null, options)
        }
    }
} catch (e: IOException) {
    null
}

private fun toJpeg(bitmap: Bitmap): ByteArray =
    ByteArrayOutputStream().use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
        out.toByteArray()
    }

private const val MAX_PHOTO_PX = 1280

// ===== Map: check-in zone + mission point (raspberry) + me (cornflower) + route =====
@Composable
private fun MissionMap(mission: Mission, here: LatLng?, route: NavRoute?) {
    val context = LocalContext.current
    val mapView = remember {
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(16.0)
            controller.setCenter(GeoPoint(mission.latitude, mission.longitude))
        }
    }
    DisposableEffect(Unit) { onDispose { mapView.onDetach() } }

    AndroidView(
        factory = { mapView },
        modifier = Modifier.fillMaxSize().clipToBounds(),
        update = { map ->
            map.overlays.clear()
            val target = GeoPoint(mission.latitude, mission.longitude)
            val color = missionColor(mission.status).toArgb()

            map.overlays.add(Polygon(map).apply {
                points = Polygon.pointsAsCircle(target, mission.radiusMeters.toDouble())
                fillPaint.color = android.graphics.Color.argb(30, android.graphics.Color.red(color), android.graphics.Color.green(color), android.graphics.Color.blue(color))
                outlinePaint.color = color
                outlinePaint.strokeWidth = 3f
            })
            val routePoints = route?.points?.map { GeoPoint(it.latitude, it.longitude) } ?: emptyList()
            if (routePoints.size >= 2) {
                map.overlays.add(Polyline(map).apply {
                    setPoints(routePoints)
                    outlinePaint.color = android.graphics.Color.WHITE
                    outlinePaint.strokeWidth = 18f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                })
                map.overlays.add(Polyline(map).apply {
                    setPoints(routePoints)
                    outlinePaint.color = Cornflower.toArgb()
                    outlinePaint.strokeWidth = 10f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                })
            }
            val me = here?.let { GeoPoint(it.latitude, it.longitude) }
            me?.let { map.overlays.add(mapDot(map, it, Cornflower.toArgb(), 48)) }
            map.overlays.add(mapDot(map, target, Raspberry.toArgb(), 60))

            val all = routePoints + listOfNotNull(me) + target
            if (mission.isOpen && all.size >= 2) {
                // Not there yet: show the whole way
                map.post { map.zoomToBoundingBox(BoundingBox.fromGeoPoints(all), false, 90) }
            } else {
                // On site / done: the mission and its zone
                map.controller.setZoom(17.0)
                map.controller.setCenter(target)
            }
            map.invalidate()
        }
    )
}
