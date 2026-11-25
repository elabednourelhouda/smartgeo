package ma.smartgeo.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ma.smartgeo.app.data.SharingStatus
import ma.smartgeo.app.ui.theme.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ===== Text helpers =====
private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
fun formatTime(instant: Instant): String = timeFormatter.format(instant)

val DAY_LABELS = mapOf(
    "MON" to "Lun", "TUE" to "Mar", "WED" to "Mer", "THU" to "Jeu",
    "FRI" to "Ven", "SAT" to "Sam", "SUN" to "Dim"
)

fun frequencyLabel(seconds: Int): String =
    if (seconds >= 60) "toutes les ${seconds / 60} min" else "toutes les $seconds s"

fun requestStatusLabel(status: String): String = when (status) {
    "PENDING" -> "En attente"
    "DELIVERED" -> "Reçue par le téléphone"
    "TRANSMITTED" -> "Position transmise"
    "REFUSED" -> "Refusée"
    "EXPIRED" -> "Expirée"
    else -> status
}

// ===== Card: white, thin border, 8 dp corners (like .sg-card on the web) =====
// accent = optional colored bar on the left (like .sg-card-blue)
@Composable
fun SgCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    background: Color = PageWhite,
    borderColor: Color = Line,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        shape = shape,
        color = background,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            if (accent != null) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(accent))
            }
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), content = content)
        }
    }
}

// ===== Small rounded label (like .status on the web) =====
@Composable
fun StatusPill(text: String, background: Color, textColor: Color) {
    Text(
        text = text,
        color = textColor,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .background(background, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    )
}

// Sharing status with the same colors as the web map: blue / violet / grey
@Composable
fun SharingPill(status: SharingStatus) {
    when (status) {
        SharingStatus.SHARING -> StatusPill("Partage actif", BluePale, BlueDeep)
        SharingStatus.PAUSED -> StatusPill("En pause", VioletPale, VioletDeep)
        SharingStatus.STALE -> StatusPill("Position ancienne", GreyPale, Graphite)
    }
}

// Small grey caption above a value
@Composable
fun CardLabel(text: String, color: Color = Graphite) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}