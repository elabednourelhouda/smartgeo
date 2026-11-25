package ma.smartgeo.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ma.smartgeo.app.ui.theme.*

// The 4 tabs of the bottom bar: French label + icon
enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Accueil", Icons.Outlined.Home),
    POSITION("Position", Icons.Outlined.Place),
    MESSAGES("Messages", Icons.Outlined.ChatBubbleOutline),
    PROFILE("Profil", Icons.Outlined.Person)
}

// Secondary pages, opened full screen with a back arrow
enum class SubPage(val title: String) {
    NOTIFICATIONS("Notifications"),
    SCHEDULE("Programmation"),
    SETTINGS("Paramètres"),
    ADDRESS("Aller à une adresse")
}

@Composable
fun MainScreen(userName: String, onLogout: () -> Unit) {
    var currentTab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var subPage by rememberSaveable { mutableStateOf<SubPage?>(null) }

    // Phone "back" button: close the secondary page first, then go back to Accueil
    BackHandler(enabled = subPage != null) { subPage = null }
    BackHandler(enabled = subPage == null && currentTab != Tab.HOME) { currentTab = Tab.HOME }

    // ===== A secondary page is open: show it full screen (no bottom bar) =====
    val openPage = subPage
    if (openPage != null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(PageWhite)
                .systemBarsPadding()
        ) {
            when (openPage) {
                SubPage.NOTIFICATIONS -> NotificationsScreen(onBack = { subPage = null })
                // TEMPORARY: the other pages come in the next steps
                else -> SubPagePlaceholder(openPage.title, onBack = { subPage = null })
            }
        }
        return
    }

    // ===== Normal case: current tab + bottom bar =====
    Scaffold(
        containerColor = PageWhite,
        bottomBar = {
            Column {
                HorizontalDivider(color = Line)
                NavigationBar(containerColor = PageWhite, tonalElevation = 0.dp) {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = { currentTab = tab },
                            icon = {
                                if (tab == Tab.MESSAGES) {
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
            when (currentTab) {
                Tab.HOME -> HomeScreen(
                    userName = userName,
                    onOpenNotifications = { subPage = SubPage.NOTIFICATIONS },
                    onOpenMessages = { currentTab = Tab.MESSAGES }
                )
                // TEMPORARY pages: we'll replace them one by one with the real screens
                Tab.POSITION -> PlaceholderScreen("Position", "La carte et le partage de position viendront ici.")
                Tab.MESSAGES -> PlaceholderScreen("Messages", "La conversation avec l'administrateur viendra ici.")
                Tab.PROFILE -> PlaceholderScreen("Profil", "Les informations du compte viendront ici.", onLogout)
            }
        }
    }
}

// ===== Top bar of secondary pages: ← back arrow + title =====
@Composable
fun SubPageTopBar(title: String, onBack: () -> Unit) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Retour", tint = Ink)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, color = Ink)
        }
        HorizontalDivider(color = Line)
    }
}

@Composable
private fun SubPagePlaceholder(title: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        SubPageTopBar(title, onBack)
        Text(
            "Cette page viendra bientôt.",
            style = MaterialTheme.typography.bodyLarge,
            color = Graphite,
            modifier = Modifier.padding(24.dp)
        )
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