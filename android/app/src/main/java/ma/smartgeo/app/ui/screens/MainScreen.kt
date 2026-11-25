package ma.smartgeo.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ma.smartgeo.app.ui.theme.BlueDeep
import ma.smartgeo.app.ui.theme.BluePale
import ma.smartgeo.app.ui.theme.Graphite
import ma.smartgeo.app.ui.theme.Ink
import ma.smartgeo.app.ui.theme.Line
import ma.smartgeo.app.ui.theme.PageWhite
import ma.smartgeo.app.ui.theme.Raspberry
import ma.smartgeo.app.ui.theme.RaspberryDeep
import ma.smartgeo.app.ui.theme.SmartGeoTheme

// The 4 tabs of the bottom bar: French label + icon
enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Accueil", Icons.Outlined.Home),
    POSITION("Position", Icons.Outlined.Place),
    MESSAGES("Messages", Icons.Outlined.ChatBubbleOutline),
    PROFILE("Profil", Icons.Outlined.Person)
}

@Composable
fun MainScreen(userName: String, onLogout: () -> Unit) {
    // Which tab is open (kept even if the phone rotates)
    var currentTab by rememberSaveable { mutableStateOf(Tab.HOME) }

    // Phone "back" button: from another tab, go back to Accueil first
    BackHandler(enabled = currentTab != Tab.HOME) { currentTab = Tab.HOME }

    Scaffold(
        containerColor = PageWhite,
        bottomBar = {
            Column {
                HorizontalDivider(color = Line)   // thin line, like the web sidebar border
                NavigationBar(containerColor = PageWhite, tonalElevation = 0.dp) {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = { currentTab = tab },
                            icon = {
                                if (tab == Tab.MESSAGES) {
                                    // Raspberry badge with the number of unread messages (fake for now)
                                    BadgedBox(badge = {
                                        Badge(containerColor = Raspberry, contentColor = Color.White) { Text("2") }
                                    }) {
                                        Icon(tab.icon, contentDescription = null)
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = null)
                                }
                            },
                            label = { Text(tab.label) },
                            // Same as the web: pale blue pill + deep blue for the active tab
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = BlueDeep,
                                selectedTextColor = BlueDeep,
                                indicatorColor = BluePale,
                                unselectedIconColor = Graphite,
                                unselectedTextColor = Graphite
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // TEMPORARY pages: we'll replace them one by one with the real screens
            when (currentTab) {
                Tab.HOME -> HomeScreen(
                    userName = userName,
                    onOpenNotifications = { /* next step: Notifications screen */ },
                    onOpenMessages = { currentTab = Tab.MESSAGES }
                )
                Tab.POSITION -> PlaceholderScreen("Position", "La carte et le partage de position viendront ici.")
                Tab.MESSAGES -> PlaceholderScreen("Messages", "La conversation avec l'administrateur viendra ici.")
                Tab.PROFILE -> PlaceholderScreen("Profil", "Les informations du compte viendront ici.", onLogout)
            }
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, text: String, onLogout: (() -> Unit)? = null) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = Ink)
        Spacer(Modifier.height(8.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Graphite)

        // Only on Profil for now: a raspberry outlined logout button
        if (onLogout != null) {
            Spacer(Modifier.height(24.dp))
            OutlinedButton(
                onClick = onLogout,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, Raspberry),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RaspberryDeep),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Déconnexion", fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MainScreenPreview() {
    SmartGeoTheme { MainScreen(userName = "Ali", onLogout = {}) }
}