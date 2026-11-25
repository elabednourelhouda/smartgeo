package ma.smartgeo.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.LocationRequest
import ma.smartgeo.app.data.Schedule
import ma.smartgeo.app.data.SharingState
import ma.smartgeo.app.ui.theme.*

private const val ADMIN_ID = 1L   // messages from the administrator (same as the web mocks)

@Composable
fun HomeScreen(
    userName: String,
    onOpenNotifications: () -> Unit,
    onOpenMessages: () -> Unit
) {
    val repo = AppData.repository

    // Data shown on the screen (null = still loading)
    var sharing by remember { mutableStateOf<SharingState?>(null) }
    var schedule by remember { mutableStateOf<Schedule?>(null) }
    var unreadMessages by remember { mutableIntStateOf(0) }
    var lastRequest by remember { mutableStateOf<LocationRequest?>(null) }
    var unreadNotifications by remember { mutableIntStateOf(0) }

    // Load everything once when the screen opens
    LaunchedEffect(Unit) {
        sharing = repo.getSharingState()
        schedule = repo.getSchedule()
        unreadMessages = repo.getMessages().count { it.senderId == ADMIN_ID && it.readAt == null }
        lastRequest = repo.getLastLocationRequest()
        unreadNotifications = repo.getNotifications().count { !it.read }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        // ===== Header: greeting + bell =====
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Bonjour,", style = MaterialTheme.typography.bodyMedium, color = Graphite)
                Text(userName, style = MaterialTheme.typography.headlineSmall, color = Ink)
            }
            Box {
                IconButton(
                    onClick = onOpenNotifications,
                    modifier = Modifier.border(BorderStroke(1.dp, Line), CircleShape)
                ) {
                    Icon(Icons.Outlined.Notifications, contentDescription = "Notifications", tint = Ink)
                }
                // Raspberry dot when there are unread notifications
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

        Spacer(Modifier.height(20.dp))

        // While loading: a small cornflower spinner
        val currentSharing = sharing
        if (currentSharing == null) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Cornflower)
            }
            return@Column
        }

        // ===== 1. Sharing status (blue edge on the left) =====
        SgCard(accent = Cornflower) {
            CardLabel("Partage de position")
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SharingPill(currentSharing.status)
                Spacer(Modifier.weight(1f))
                currentSharing.lastPosition?.let {
                    CardLabel("Dernier envoi ${formatTime(it.recordedAt)}")
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // ===== 2. Tracking schedule =====
        schedule?.let { s ->
            SgCard {
                CardLabel("Suivi programmé")
                Spacer(Modifier.height(4.dp))
                if (s.enabled) {
                    Text("${s.startTime} – ${s.endTime}", style = MaterialTheme.typography.titleMedium, color = Ink)
                    CardLabel(s.days.joinToString(" ") { DAY_LABELS[it] ?: it } + " · " + frequencyLabel(s.frequency))
                } else {
                    Text("Désactivé", style = MaterialTheme.typography.titleMedium, color = Graphite)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // ===== 3. Unread messages (blush card, opens the Messages tab) =====
        SgCard(background = BlushBg, borderColor = Blush, onClick = onOpenMessages) {
            CardLabel("Messages non lus", color = RaspberryDeep)
            Text(
                text = unreadMessages.toString(),
                color = RaspberryDeep,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )
            CardLabel("Appuyez pour ouvrir la conversation", color = RaspberryDeep)
        }

        Spacer(Modifier.height(12.dp))

        // ===== 4. Last location request from the administrator =====
        lastRequest?.let { r ->
            SgCard {
                CardLabel("Dernière demande de position")
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Demandée à ${formatTime(r.requestedAt)} · ${requestStatusLabel(r.status)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    SmartGeoTheme { HomeScreen(userName = "Ali Benali", onOpenNotifications = {}, onOpenMessages = {}) }
}