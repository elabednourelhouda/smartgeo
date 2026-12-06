package ma.smartgeo.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.LatLng
import ma.smartgeo.app.data.LocationRequest
import ma.smartgeo.app.data.Mission
import ma.smartgeo.app.data.MissionApi
import ma.smartgeo.app.data.SharingState
import ma.smartgeo.app.data.SharingStatus
import ma.smartgeo.app.data.metersBetween
import ma.smartgeo.app.ui.theme.*
import org.json.JSONException
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val ADMIN_ID = 1L               // messages from the administrator
private const val HOME_REFRESH_MS = 15_000L   // the day is refreshed every 15 s
private val Soft = Color(0xFFF1F2F6)          // neutral background (avatar, done missions)
private val DoneGrey = Color(0xFFADB5BD)

// ===== "Ma journée": the agent's work of the day =====
// Color rule: blue = actions / progress, raspberry = ONLY what needs attention, grey = the rest.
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
    var showDone by remember { mutableStateOf(false) }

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
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        // ===== Header =====
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(Soft, CircleShape), contentAlignment = Alignment.Center) {
                Text(initials(userName), style = MaterialTheme.typography.titleSmall, color = Ink)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(todayLabel(), style = MaterialTheme.typography.bodySmall, color = Graphite)
                Text("Bonjour ${userName.substringBefore(' ')}", style = MaterialTheme.typography.headlineSmall, color = Ink)
            }
            Box {
                IconButton(onClick = onOpenNotifications, modifier = Modifier.border(BorderStroke(1.dp, Line), CircleShape)) {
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

        // Sharing status: a dot + plain text (no pill)
        sharing?.let { s ->
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (color, label) = when (s.status) {
                    SharingStatus.SHARING -> Cornflower to "Partage actif"
                    SharingStatus.PAUSED -> Violet to "Partage en pause"
                    SharingStatus.STALE -> DoneGrey to "Position ancienne"
                }
                Box(Modifier.size(8.dp).background(color, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(
                    label + (s.lastPosition?.let { " · dernier envoi ${formatTime(it.recordedAt)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = Graphite
                )
            }
        }

        val list = missions
        if (list == null) {
            Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Cornflower)
            }
            return@Column
        }
        loadError?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = RaspberryDeep)
        }

        // ===== Progress of the day (no box) =====
        val active = list.filter { it.isActive }
        val done = active.count { it.status == "DONE" }
        val late = active.count { it.late }
        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$done", style = MaterialTheme.typography.headlineMedium, color = Ink, fontWeight = FontWeight.Bold)
            Text(
                " sur ${active.size} missions",
                style = MaterialTheme.typography.bodyLarge,
                color = Graphite,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Spacer(Modifier.weight(1f))
            if (late > 0) {
                Text(
                    "$late en retard",
                    style = MaterialTheme.typography.labelLarge,
                    color = Raspberry,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        ProgressBar(if (active.isEmpty()) 0f else done.toFloat() / active.size)

        // ===== The mission to focus on =====
        val current = MissionApi.current(list)
        if (current != null) {
            Spacer(Modifier.height(20.dp))
            CurrentMissionCard(
                mission = current,
                number = list.indexOf(current) + 1,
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
        } else if (active.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            SgCard(background = BluePale, borderColor = BluePale) {
                Text("Journée terminée 🎉", style = MaterialTheme.typography.titleMedium, color = BlueDeep)
                Text("Toutes vos missions sont faites. Bravo !", style = MaterialTheme.typography.bodySmall, color = BlueDeep)
            }
        }
        actionError?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = RaspberryDeep)
        }

        // ===== Upcoming missions =====
        val upcoming = list.filter { it.isOpen && it.id != current?.id }
        val finished = list.filter { !it.isOpen && it.status != "ON_SITE" }   // done + cancelled
        if (list.isEmpty()) {
            Spacer(Modifier.height(24.dp))
            Text("Aucune mission aujourd'hui", style = MaterialTheme.typography.titleSmall, color = Ink)
            Text("Votre administrateur ne vous a pas encore attribué de mission.", style = MaterialTheme.typography.bodySmall, color = Graphite)
        }
        if (upcoming.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            SectionLabel("À venir · ${upcoming.size}")
            Spacer(Modifier.height(4.dp))
            upcoming.forEachIndexed { i, m ->
                if (i > 0) HorizontalDivider(color = Line)
                MissionLine(m, list.indexOf(m) + 1) { onOpenMission(m.id) }
            }
        }

        // ===== Finished missions (folded) =====
        if (finished.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showDone = !showDone }
                    .padding(vertical = 6.dp)
            ) {
                SectionLabel("Terminées · ${finished.size}")
                Spacer(Modifier.weight(1f))
                Icon(
                    if (showDone) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = if (showDone) "Masquer" else "Afficher",
                    tint = Graphite
                )
            }
            if (showDone) {
                finished.forEachIndexed { i, m ->
                    if (i > 0) HorizontalDivider(color = Line)
                    MissionLine(m, list.indexOf(m) + 1) { onOpenMission(m.id) }
                }
            }
        }

        // ===== Messages + last request (one quiet line each) =====
        Spacer(Modifier.height(22.dp))
        HorizontalDivider(color = Line)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenMessages)
                .padding(vertical = 14.dp)
        ) {
            Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, tint = Graphite, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text("Messagerie", style = MaterialTheme.typography.bodyLarge, color = Ink, modifier = Modifier.weight(1f))
            if (unreadMessages > 0) {
                Box(
                    Modifier
                        .background(Raspberry, RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 1.dp)
                ) {
                    Text("$unreadMessages", color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.width(6.dp))
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = DoneGrey)
        }
        lastRequest?.let { r ->
            HorizontalDivider(color = Line)
            Text(
                "Dernière demande de position : ${formatTime(r.requestedAt)} · ${requestStatusLabel(r.status).lowercase()}",
                style = MaterialTheme.typography.bodySmall,
                color = Graphite,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        }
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
    // Raspberry edge only when late; blue otherwise
    SgCard(accent = if (mission.late) Raspberry else Cornflower, onClick = onOpen) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Graphite, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(10.dp))
        Row {
            NumberDot(number, mission, 38.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(mission.title, style = MaterialTheme.typography.titleMedium, color = Ink)
                val info = listOfNotNull(mission.plannedTime, mission.address.ifBlank { null }).joinToString(" · ")
                if (info.isNotBlank()) {
                    Text(info, style = MaterialTheme.typography.bodySmall, color = Graphite, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(missionStatusLabel(mission.status), style = MaterialTheme.typography.labelLarge, color = BlueDeep)
                    if (here != null && mission.isOpen) {
                        Text(" · à ${distanceLabel(metersBetween(here, mission.location))}", style = MaterialTheme.typography.labelLarge, color = Graphite)
                    }
                    if (mission.late) {
                        Text(" · En retard", style = MaterialTheme.typography.labelLarge, color = Raspberry)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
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

/** One mission in a list: number, title, time · place, and a quiet status on the right. */
@Composable
private fun MissionLine(mission: Mission, number: Int, onClick: () -> Unit) {
    val finished = !mission.isOpen && mission.status != "ON_SITE"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    ) {
        NumberDot(number, mission, 30.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                mission.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (finished) Graphite else Ink,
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
        when {
            mission.late -> Text("En retard", style = MaterialTheme.typography.labelMedium, color = Raspberry)
            mission.status == "CANCELLED" -> Text("Annulée", style = MaterialTheme.typography.labelMedium, color = DoneGrey)
            finished -> mission.completedAt?.let { Text(formatTime(it), style = MaterialTheme.typography.labelMedium, color = DoneGrey) }
            else -> Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = DoneGrey)
        }
    }
}

/** Number in a circle: grey ✓ when done, blue when in progress, outlined when to do, raspberry ring when late. */
@Composable
private fun NumberDot(number: Int, mission: Mission, size: Dp) {
    val inProgress = mission.status == "ON_THE_WAY" || mission.status == "ON_SITE"
    val ring = if (mission.late) Modifier.border(2.dp, Raspberry, CircleShape) else Modifier
    val fill = when {
        mission.status == "DONE" || mission.status == "CANCELLED" -> Modifier.background(Soft, CircleShape)
        inProgress -> Modifier.background(Cornflower, CircleShape)
        else -> Modifier.border(1.5.dp, Silver, CircleShape)
    }
    Box(Modifier.size(size).then(fill).then(ring), contentAlignment = Alignment.Center) {
        if (mission.status == "DONE") {
            Icon(Icons.Filled.Check, contentDescription = null, tint = Graphite, modifier = Modifier.size(size * 0.5f))
        } else {
            Text(
                "$number",
                color = if (inProgress) Color.White else Ink,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.4f).sp
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Graphite, letterSpacing = 0.8.sp)
}

@Composable
private fun ProgressBar(fraction: Float) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(Soft, RoundedCornerShape(3.dp))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(Cornflower, RoundedCornerShape(3.dp))
        )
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
