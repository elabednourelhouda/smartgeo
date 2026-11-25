package ma.smartgeo.app.ui.screens

import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.Schedule
import ma.smartgeo.app.ui.theme.*

private val DAY_ORDER = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
private val FREQUENCIES = listOf(15, 30, 60, 120, 300)   // seconds

@Composable
fun ScheduleScreen(onBack: () -> Unit) {
    val repo = AppData.repository
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var loaded by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(true) }
    var start by remember { mutableStateOf("08:00") }
    var end by remember { mutableStateOf("18:00") }
    var days by remember { mutableStateOf(setOf<String>()) }
    var frequency by remember { mutableIntStateOf(30) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    // Load the current schedule
    LaunchedEffect(Unit) {
        val s = repo.getSchedule()
        enabled = s.enabled
        start = s.startTime
        end = s.endTime
        days = s.days.toSet()
        frequency = s.frequency
        loaded = true
    }

    // Opens the phone's clock to choose a time ("HH:mm")
    fun pickTime(current: String, onPicked: (String) -> Unit) {
        val (h, m) = current.split(":").map { it.toInt() }
        TimePickerDialog(context, { _, hour, minute ->
            onPicked("%02d:%02d".format(hour, minute))
            error = null
            saved = false
        }, h, m, true).show()
    }

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar("Programmation", onBack)

        if (!loaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Cornflower)
            }
            return@Column
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            // ===== Info (transparency for the user, as required by the cahier des charges) =====
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(BluePale, RoundedCornerShape(8.dp))
                    .padding(14.dp)
            ) {
                Icon(Icons.Outlined.Info, contentDescription = null, tint = BlueDeep, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Pendant ces périodes, votre position est envoyée automatiquement et une notification reste visible. " +
                            "Vous pouvez suspendre le partage à tout moment depuis l'onglet Position.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BlueDeep
                )
            }

            Spacer(Modifier.height(20.dp))

            // ===== On / off =====
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Suivi programmé", style = MaterialTheme.typography.titleSmall, color = Ink)
                    Text(
                        if (enabled) "Activé" else "Désactivé",
                        style = MaterialTheme.typography.bodySmall,
                        color = Graphite
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it; error = null; saved = false },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = BlueDeep,
                        checkedThumbColor = Color.White,
                        uncheckedTrackColor = GreyPale,
                        uncheckedBorderColor = Silver,
                        uncheckedThumbColor = Graphite
                    )
                )
            }

            SectionTitle("Horaires")
            Row {
                TimeBox("Début", start, Modifier.weight(1f)) { pickTime(start) { start = it } }
                Spacer(Modifier.width(12.dp))
                TimeBox("Fin", end, Modifier.weight(1f)) { pickTime(end) { end = it } }
            }

            SectionTitle("Jours actifs")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DAY_ORDER.forEach { code ->
                    val selected = code in days
                    Text(
                        text = DAY_LABELS[code] ?: code,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) Color.White else Graphite,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .background(if (selected) BlueDeep else PageWhite, RoundedCornerShape(50))
                            .border(1.dp, if (selected) BlueDeep else Silver, RoundedCornerShape(50))
                            .clickable {
                                days = if (selected) days - code else days + code
                                error = null
                                saved = false
                            }
                            .padding(vertical = 8.dp)
                    )
                }
            }

            SectionTitle("Fréquence d'envoi")
            FREQUENCIES.forEach { seconds ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = frequency == seconds,
                            onClick = { frequency = seconds; saved = false },
                            role = Role.RadioButton
                        )
                        .padding(vertical = 2.dp)
                ) {
                    RadioButton(
                        selected = frequency == seconds,
                        onClick = null,
                        colors = RadioButtonDefaults.colors(selectedColor = BlueDeep, unselectedColor = Silver)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        frequencyLabel(seconds).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink
                    )
                }
            }
            Text(
                "Une fréquence élevée donne un trajet plus précis, mais consomme plus de batterie.",
                style = MaterialTheme.typography.bodySmall,
                color = Graphite,
                modifier = Modifier.padding(top = 4.dp)
            )

            // ===== Messages =====
            error?.let {
                Spacer(Modifier.height(16.dp))
                Text(
                    it,
                    color = RaspberryDeep,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BlushBg, RoundedCornerShape(8.dp))
                        .padding(12.dp)
                )
            }
            if (saved) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Programmation enregistrée.",
                    color = BlueDeep,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BluePale, RoundedCornerShape(8.dp))
                        .padding(12.dp)
                )
            }

            Spacer(Modifier.height(20.dp))

            // ===== Save =====
            Button(
                onClick = {
                    when {
                        enabled && start >= end -> error = "L'heure de fin doit être après l'heure de début."
                        enabled && days.isEmpty() -> error = "Choisissez au moins un jour."
                        else -> scope.launch {
                            saving = true
                            // Later (Malak): PUT /api/schedules/{id}
                            repo.updateSchedule(
                                Schedule(
                                    startTime = start,
                                    endTime = end,
                                    days = DAY_ORDER.filter { it in days },
                                    frequency = frequency,
                                    enabled = enabled
                                )
                            )
                            saving = false
                            saved = true
                        }
                    }
                },
                enabled = !saving,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BlueDeep, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(if (saving) "Enregistrement…" else "Enregistrer", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Spacer(Modifier.height(24.dp))
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = BlueDeep)
    Spacer(Modifier.height(10.dp))
}

// A tappable box showing a time, opens the clock picker
@Composable
private fun TimeBox(label: String, time: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .border(BorderStroke(1.dp, Silver), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Graphite)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(time, style = MaterialTheme.typography.titleLarge, color = Ink, modifier = Modifier.weight(1f))
            Icon(Icons.Outlined.Schedule, contentDescription = null, tint = BlueDeep, modifier = Modifier.size(20.dp))
        }
    }
}