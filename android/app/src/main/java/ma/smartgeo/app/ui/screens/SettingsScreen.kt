package ma.smartgeo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.AppSettings
import ma.smartgeo.app.ui.theme.*

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val repo = AppData.repository
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf<AppSettings?>(null) }

    LaunchedEffect(Unit) { settings = repo.getSettings() }

    // Every change is saved right away (later, Malak can keep it on the phone or on the server)
    fun update(newSettings: AppSettings) {
        settings = newSettings
        scope.launch { repo.saveSettings(newSettings) }
    }

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar("Paramètres", onBack)

        val s = settings
        if (s == null) {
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
            SettingsSection("Demandes de position")
            SettingSwitch(
                title = "Répondre automatiquement",
                description = "Quand l'administrateur demande votre position, elle est envoyée sans confirmation. " +
                        "Si le partage est suspendu, rien n'est jamais envoyé.",
                checked = s.autoAnswerRequests,
                onChange = { update(s.copy(autoAnswerRequests = it)) }
            )

            SettingsSection("Notifications")
            SettingSwitch(
                title = "Nouveaux messages",
                description = "Être averti quand l'administrateur vous écrit.",
                checked = s.messageNotifications,
                onChange = { update(s.copy(messageNotifications = it)) }
            )
            SettingSwitch(
                title = "Demandes de position",
                description = "Être averti quand l'administrateur demande votre position.",
                checked = s.requestNotifications,
                onChange = { update(s.copy(requestNotifications = it)) }
            )

            SettingsSection("Confidentialité")
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(BluePale, RoundedCornerShape(8.dp))
                    .padding(14.dp)
            ) {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = BlueDeep, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Votre position n'est partagée qu'avec votre administrateur, pendant les périodes de suivi " +
                            "ou quand vous acceptez une demande. Vous pouvez suspendre le partage à tout moment.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BlueDeep
                )
            }

            SettingsSection("À propos")
            Text("SmartGeo · version 1.0", style = MaterialTheme.typography.bodyMedium, color = Ink)
            Text("Application de géolocalisation et de communication", style = MaterialTheme.typography.bodySmall, color = Graphite)
        }
    }
}

@Composable
private fun SettingsSection(title: String) {
    Spacer(Modifier.height(20.dp))
    Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = BlueDeep)
    Spacer(Modifier.height(8.dp))
}

// A line with a title, a description and an on/off switch
@Composable
private fun SettingSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Ink)
            Text(description, style = MaterialTheme.typography.bodySmall, color = Graphite)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = BlueDeep,
                checkedThumbColor = Color.White,
                uncheckedTrackColor = GreyPale,
                uncheckedBorderColor = Silver,
                uncheckedThumbColor = Graphite
            )
        )
    }
    HorizontalDivider(color = Line)
}