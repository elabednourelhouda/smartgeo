package ma.smartgeo.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.LatLng
import ma.smartgeo.app.data.LocationRequest
import ma.smartgeo.app.data.Mission
import ma.smartgeo.app.data.MissionApi
import ma.smartgeo.app.data.SharingState
import ma.smartgeo.app.data.metersBetween
import ma.smartgeo.app.ui.theme.*
import org.json.JSONException
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val ADMIN_ID = 1L               // messages from the administrator
private const val HOME_REFRESH_MS = 15_000L   // the day is refreshed every 15 s

// ===== "Ma journée": the agent's work of the day =====
@Composable
fun HomeScreen(
    userName: String,
    onOpenNotifications: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenMission: (Long) -> Unit,
    onNavigate: (Long) -> Unit
) {
    val repo = AppData.repository
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var missions by remember { mutableStateOf<List<Mission>?>(null) }   // null = still loading
    var loadError by remember { mutableStateOf<String?>(null) }
    var sharing by remember { mutableStateOf<SharingState?>(null) }
    var unreadMessages by remember { mutableIntStateOf(0) }
    var lastRequest by remember { mutableStateOf<LocationRequest?>(null) }
    var unreadNotifications by remember { mutableIntStateOf(0) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }

    // Load the day, then refresh it regularly (restarted right away after an action)
    LaunchedEffect(reload) {
        while (true) {
            try {
                missions = MissionApi.today()
                loadError = null
            } catch (e: IOException) {
                loadError = e.message ?: "Serveur injoignable."
                if (missions == null) missions = emptyList()
            } catch (e: JSONException) {
                loadError = "Réponse du serveur illisible."
                if (missions == null) missions = emptyList()
            }
            sharing = repo.getSharingState()
            unreadMessages = repo.getMessages().count { it.senderId == ADMIN_ID && it.readAt == null }
            lastRequest = repo.getLastLocationRequest()
            unreadNotifications = repo.getNotifications().count { !it.read }
            delay(HOME_REFRESH_MS)
        }
    }

    fun act(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            actionError = null
            try {
                block()
                reload++
            } catch (e: IOException) {
                actionError = e.message ?: "Action impossible."
            } catch (e: JSONException) {
                actionError = "Réponse du serveur illisible."
            }
            busy = false
        }
    }

    // Where the agent is: the phone's GPS, else the last position received by the server
    fun here(): LatLng? = phoneLocation(context)
        ?: sharing?.lastPosition?.let { LatLng(it.latitude, it.longitude) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        // ===== Header: date + greeting + bell =====
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .background(Blush, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(initials(userName), style = MaterialTheme.typography.titleMedium, color = RaspberryDeep)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(todayLabel(), style = MaterialTheme.typography.labelMedium, color = Raspberry)
                Text("Bonjour ${userName.substringBefore(' ')}", style = MaterialTheme.typography.headlineSmall, color = Ink)
            }
            Box {
                IconButton(
                    onClick = onOpenNotifications,
                    modifier = Modifier.border(BorderStroke(1.dp, Line), CircleShape)
                ) {
                    Icon(Icons.Outlined.Notifications, contentDescription = "Notifications", tint = Ink)
                }
                if (unreadNotifications > 0) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 9.dp)
                            .size(10.dp)
                            .border(2.dp, PageWhite, CircleShape)
                            .background(Raspberry, CircleShape)
                    )
                }
            }
        }
        sharing?.let { s ->
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SharingPill(s.status)
                s.lastPosition?.let {
                    Spacer(Modifier.width(8.dp))
                    CardLabel("Dernier envoi ${formatTime(it.recordedAt)}")
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        val list = missions
        if (list == null) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Cornflower)
            }
            return@Column
        }
        loadError?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = RaspberryDeep)
            Spacer(Modifier.height(8.dp))
        }

        // ===== 1. Progress of the day =====
        val active = list.filter { it.isActive }
        val done = active.count { it.status == "DONE" }
        val late = active.count { it.late }
        SgCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    CardLabel("Missions du jour")
                    Text("$done / ${active.size}", style = MaterialTheme.typography.headlineSmall, color = BlueDeep)
                }
                when {
                    late > 0 -> StatusPill("$late en retard", Blush, RaspberryDeep)
                    active.isNotEmpty() && done == active.size -> StatusPill("Journée terminée ✓", BluePale, BlueDeep)
                }
            }
            Spacer(Modifier.height(10.dp))
            ProgressBar(if (active.isEmpty()) 0f else done.toFloat() / active.size)
        }

        // ===== 2. The mission to focus on =====
        val current = MissionApi.current(list)
        if (current != null) {
            Spacer(Modifier.height(12.dp))
            val number = list.indexOf(current) + 1
            CurrentMissionCard(
                mission = current,
                number = number,
                here = here(),
                busy = busy,
                onOpen = { onOpenMission(current.id) },
                onNavigate = {
                    act {
                        if (current.status == "TODO") MissionApi.setStatus(current.id, "ON_THE_WAY", here())
                        onNavigate(current.id)
                    }
                },
                onArrived = { act { MissionApi.setStatus(current.id, "ON_SITE", here()) } }
            )
        }
        actionError?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = RaspberryDeep)
        }

        // ===== 3. All my missions =====
        Spacer(Modifier.height(20.dp))
        SectionTitle("Mes missions")
        Spacer(Modifier.height(8.dp))
        if (list.isEmpty()) {
            SgCard {
                Text("Aucune mission aujourd'hui", style = MaterialTheme.typography.titleSmall, color = Ink)
                CardLabel("Votre administrateur ne vous a pas encore attribué de mission.")
            }
        }
        list.forEachIndexed { i, m ->
            MissionRow(m, i + 1) { onOpenMission(m.id) }
            Spacer(Modifier.height(8.dp))
        }

        // ===== 4. Messages + last request (small) =====
        Spacer(Modifier.height(12.dp))
        SgCard(
            background = if (unreadMessages > 0) BlushBg else PageWhite,
            borderColor = if (unreadMessages > 0) Blush else Line,
            onClick = onOpenMessages
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.ChatBubbleOutline, contentDescription = null,
                    tint = if (unreadMessages > 0) RaspberryDeep else BlueDeep
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = when (unreadMessages) {
                        0 -> "Messagerie"
                        1 -> "1 message non lu"
                        else -> "$unreadMessages messages non lus"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (unreadMessages > 0) RaspberryDeep else Ink,
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Graphite)
            }
        }
        lastRequest?.let { r ->
            Spacer(Modifier.height(8.dp))
            SgCard {
                CardLabel("Dernière demande de position")
                Text(
                    "${formatTime(r.requestedAt)} · ${requestStatusLabel(r.status)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CurrentMissionCard(
    mission: Mission,
    number: Int,
    here: LatLng?,
    busy: Boolean,
    onOpen: () -> Unit,
    onNavigate: () -> Unit,
    onArrived: () -> Unit
) {
    val label = when (mission.status) {
        "ON_SITE" -> "VOUS ÊTES SUR PLACE"
        "ON_THE_WAY" -> "MISSION EN COURS"
        else -> "PROCHAINE MISSION"
    }
    SgCard(accent = Raspberry, background = BlushBg, borderColor = Blush, onClick = onOpen) {
        CardLabel(label, color = RaspberryDeep)
        Spacer(Modifier.height(8.dp))
        Row {
            MissionNumber(number, mission, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(mission.title, style = MaterialTheme.typography.titleMedium, color = Ink)
                val info = listOfNotNull(mission.plannedTime, mission.address.ifBlank { null }).joinToString(" · ")
                if (info.isNotBlank()) CardLabel(info)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MissionStatusPill(mission)
                    if (mission.late) {
                        Spacer(Modifier.width(6.dp))
                        LatePill()
                    }
                    if (here != null && mission.isOpen) {
                        Spacer(Modifier.width(8.dp))
                        CardLabel("à ${distanceLabel(metersBetween(here, mission.location))}")
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        when (mission.status) {
            "ON_SITE" -> SgPrimaryButton("Terminer la mission", Icons.Outlined.CheckCircle, onOpen, enabled = !busy)
            "ON_THE_WAY" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SgPrimaryButton("Naviguer", Icons.Outlined.Navigation, onNavigate, Modifier.weight(1f), enabled = !busy)
                SgOutlinedButton("Je suis arrivé", onArrived, Modifier.weight(1f), enabled = !busy)
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SgPrimaryButton("Y aller", Icons.Outlined.Navigation, onNavigate, Modifier.weight(1f), enabled = !busy)
                SgOutlinedButton("Détails", onOpen, Modifier.weight(1f), enabled = !busy)
            }
        }
    }
}

@Composable
private fun MissionRow(mission: Mission, number: Int, onClick: () -> Unit) {
    val cancelled = mission.status == "CANCELLED"
    SgCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MissionNumber(number, mission)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    mission.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (cancelled) Graphite else Ink,
                    textDecoration = if (cancelled) TextDecoration.LineThrough else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOfNotNull(mission.plannedTime, mission.address.ifBlank { null }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Graphite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            if (mission.late) LatePill() else MissionStatusPill(mission)
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(BluePale, RoundedCornerShape(3.dp))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(Cornflower, RoundedCornerShape(3.dp))
        )
    }
}

/** Section title with a small raspberry mark (like the logo's pin). */
@Composable
private fun SectionTitle(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 4.dp, height = 18.dp)
                .background(Raspberry, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = Ink)
    }
}

private fun initials(name: String): String =
    name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "?" }

private fun todayLabel(): String =
    LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH))
        .replaceFirstChar { it.uppercase() }

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    SmartGeoTheme {
        HomeScreen(userName = "Ali Benali", onOpenNotifications = {}, onOpenMessages = {}, onOpenMission = {}, onNavigate = {})
    }
}
