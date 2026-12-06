package ma.smartgeo.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.User
import ma.smartgeo.app.ui.theme.*

@Composable
fun ProfileScreen(onOpen: (SubPage) -> Unit, onLogout: () -> Unit) {
    var user by remember { mutableStateOf<User?>(null) }
    LaunchedEffect(Unit) { user = AppData.repository.getCurrentUser() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        // ===== Header: avatar + name + username + phone =====
        val u = user
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp)
        ) {
            Box(
                Modifier
                    .size(84.dp)
                    .background(BluePale, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(u?.let { initialsOf(it.name) } ?: "", style = MaterialTheme.typography.headlineSmall, color = BlueDeep)
            }
            Spacer(Modifier.height(12.dp))
            Text(u?.name ?: "…", style = MaterialTheme.typography.titleLarge, color = Ink)
            if (u != null) {
                Text("@${u.username}", style = MaterialTheme.typography.bodyMedium, color = Graphite)
                Text(u.phone, style = MaterialTheme.typography.bodyMedium, color = Graphite)
            }
        }
        HorizontalDivider(color = Line)

        // ===== Menu =====
        MenuRow(Icons.Outlined.History, "Mon historique", "Mes trajets et mes arrêts de la journée") { onOpen(SubPage.HISTORY) }
        MenuRow(Icons.Outlined.CalendarMonth, "Programmation", "Heures, jours et fréquence du suivi") { onOpen(SubPage.SCHEDULE) }
        MenuRow(Icons.Outlined.Notifications, "Notifications", "Demandes de position et messages") { onOpen(SubPage.NOTIFICATIONS) }
        MenuRow(Icons.Outlined.Settings, "Paramètres", "Réponses automatiques, alertes") { onOpen(SubPage.SETTINGS) }
        MenuRow(Icons.Outlined.Lock, "Modifier le mot de passe", null) { onOpen(SubPage.PASSWORD) }

        Spacer(Modifier.height(24.dp))

        // ===== Logout: raspberry outline, like on the web =====
        OutlinedButton(
            onClick = onLogout,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, Raspberry),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = RaspberryDeep),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .height(52.dp)
        ) {
            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Déconnexion", style = MaterialTheme.typography.labelLarge)
        }

        Spacer(Modifier.height(16.dp))
        Text(
            "SmartGeo · version 1.0",
            style = MaterialTheme.typography.bodySmall,
            color = Graphite,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        )
    }
}

// One line of the menu: icon in a pale blue square + title (+ subtitle) + arrow
@Composable
private fun MenuRow(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Box(
            Modifier
                .size(42.dp)
                .background(BluePale, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = BlueDeep, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Ink)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Graphite) }
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Graphite)
    }
    HorizontalDivider(color = Line, modifier = Modifier.padding(start = 76.dp))
}

private fun initialsOf(name: String): String =
    name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }

@Preview(showBackground = true)
@Composable
private fun ProfileScreenPreview() {
    SmartGeoTheme { ProfileScreen(onOpen = {}, onLogout = {}) }
}