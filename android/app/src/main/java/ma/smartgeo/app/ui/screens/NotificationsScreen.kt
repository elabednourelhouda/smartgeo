package ma.smartgeo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.AppNotification
import ma.smartgeo.app.ui.theme.*
import java.time.Duration
import java.time.Instant

@Composable
fun NotificationsScreen(onBack: () -> Unit) {
    var notifications by remember { mutableStateOf<List<AppNotification>?>(null) }
    LaunchedEffect(Unit) { notifications = AppData.repository.getNotifications() }

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar("Notifications", onBack)

        val list = notifications
        when {
            // Loading
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Cornflower)
            }
            // Nothing yet
            list.isEmpty() -> Text(
                "Aucune notification pour le moment.",
                style = MaterialTheme.typography.bodyLarge,
                color = Graphite,
                modifier = Modifier.padding(24.dp)
            )
            // The list (LazyColumn = a scrollable list that only draws what's visible)
            else -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(list, key = { it.id }) { n -> NotificationRow(n) }
            }
        }
    }
}

@Composable
private fun NotificationRow(n: AppNotification) {
    // Unread = pale blue card, like the active link on the web
    SgCard(
        background = if (n.read) PageWhite else BluePale,
        borderColor = if (n.read) Line else Color(0xFFD3DEFF)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            // Round icon depending on the kind of notification
            Box(
                Modifier
                    .size(38.dp)
                    .background(if (n.read) BluePale else PageWhite, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(iconFor(n.title), contentDescription = null, tint = BlueDeep, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(n.title, style = MaterialTheme.typography.titleSmall, color = Ink)
                Spacer(Modifier.height(2.dp))
                Text(n.text, style = MaterialTheme.typography.bodyMedium, color = Graphite)
                Spacer(Modifier.height(4.dp))
                Text(timeAgo(n.time), style = MaterialTheme.typography.bodySmall, color = Graphite)
            }
            // Small raspberry dot = not read yet
            if (!n.read) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .size(8.dp)
                        .background(Raspberry, CircleShape)
                )
            }
        }
    }
}

private fun iconFor(title: String): ImageVector = when {
    title.contains("message", ignoreCase = true) -> Icons.Outlined.ChatBubbleOutline
    title.contains("position", ignoreCase = true) -> Icons.Outlined.MyLocation
    title.contains("suivi", ignoreCase = true) -> Icons.Outlined.Schedule
    else -> Icons.Outlined.Notifications
}

// "il y a 5 min", "il y a 2 h", …
private fun timeAgo(time: Instant): String {
    val minutes = Duration.between(time, Instant.now()).toMinutes()
    return when {
        minutes < 1 -> "À l'instant"
        minutes < 60 -> "Il y a $minutes min"
        minutes < 24 * 60 -> "Il y a ${minutes / 60} h"
        else -> "Il y a ${minutes / (24 * 60)} j"
    }
}