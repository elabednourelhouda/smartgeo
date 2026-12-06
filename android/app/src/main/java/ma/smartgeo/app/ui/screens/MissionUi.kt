package ma.smartgeo.app.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import ma.smartgeo.app.data.LatLng
import ma.smartgeo.app.data.Mission
import ma.smartgeo.app.ui.theme.*
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.util.Locale
import kotlin.math.roundToInt

// ===== Shared look of missions (same colors as the web "Missions" page) =====

val OnTheWayBlue = Color(0xFF8FA4EE)
val CancelledGrey = Color(0xFFADB5BD)

fun missionColor(status: String): Color = when (status) {
    "TODO" -> Violet
    "ON_THE_WAY" -> OnTheWayBlue
    "ON_SITE" -> Cornflower
    "DONE" -> BlueDeep
    else -> CancelledGrey
}

fun missionStatusLabel(status: String): String = when (status) {
    "TODO" -> "À faire"
    "ON_THE_WAY" -> "En route"
    "ON_SITE" -> "Sur place"
    "DONE" -> "Terminée"
    else -> "Annulée"
}

fun distanceLabel(meters: Double): String =
    if (meters < 1000) "${meters.roundToInt()} m" else String.format(Locale.FRENCH, "%.1f km", meters / 1000)

fun durationLabel(seconds: Double): String {
    val minutes = (seconds / 60).roundToInt().coerceAtLeast(1)
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${String.format(Locale.FRENCH, "%02d", minutes % 60)}"
}

/** Round number in a colored circle (✓ when done, raspberry ring when late). */
@Composable
fun MissionNumber(number: Int, mission: Mission, size: Dp = 32.dp) {
    val ring = if (mission.late) Modifier.border(3.dp, Raspberry, CircleShape).padding(3.dp) else Modifier
    Box(
        Modifier
            .size(size)
            .then(ring)
            .background(missionColor(mission.status), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (mission.status == "DONE") {
            Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
        } else {
            Text("$number", color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.4f).sp)
        }
    }
}

@Composable
fun MissionStatusPill(mission: Mission) {
    when (mission.status) {
        "TODO" -> StatusPill("À faire", VioletPale, VioletDeep)
        "ON_THE_WAY" -> StatusPill("En route", BluePale, BlueDeep)
        "ON_SITE" -> StatusPill("Sur place", Cornflower, Color.White)
        "DONE" -> StatusPill("Terminée", BlueDeep, Color.White)
        else -> StatusPill("Annulée", GreyPale, StaleGrey)
    }
}

@Composable
fun LatePill() = StatusPill("En retard", Blush, RaspberryDeep)

@Composable
fun SgPrimaryButton(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = BlueDeep
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        modifier = modifier.fillMaxWidth().height(50.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SgOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = BlueDeep
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, color),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        modifier = modifier.fillMaxWidth().height(50.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Where the phone is right now (last GPS fix known by Android), or null. */
fun phoneLocation(context: Context): LatLng? {
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (!granted) return null
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    return try {
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { manager.getLastKnownLocation(it) }
            .maxByOrNull { it.time }
            ?.let { LatLng(it.latitude, it.longitude) }
    } catch (e: SecurityException) {
        null
    }
}

/** Opens Google Maps (or another navigation app) towards the mission. */
fun openInMapsApp(context: Context, mission: Mission) {
    val navigation = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${mission.latitude},${mission.longitude}&mode=d"))
    try {
        context.startActivity(navigation)
    } catch (e: ActivityNotFoundException) {
        val geo = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("geo:${mission.latitude},${mission.longitude}?q=${mission.latitude},${mission.longitude}(${Uri.encode(mission.title)})")
        )
        try {
            context.startActivity(geo)
        } catch (e2: ActivityNotFoundException) {
            Toast.makeText(context, "Aucune application de navigation installée.", Toast.LENGTH_LONG).show()
        }
    }
}

/** Round colored dot with a white border, for osmdroid maps. */
fun mapDot(map: MapView, point: GeoPoint, color: Int, sizePx: Int = 56): Marker = Marker(map).apply {
    position = point
    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    icon = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke(sizePx / 6, android.graphics.Color.WHITE)
        setSize(sizePx, sizePx)
    }
    setInfoWindow(null)
}
