package ma.smartgeo.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ma.smartgeo.app.data.AppData
import androidx.compose.ui.platform.LocalContext
import ma.smartgeo.app.data.ApiClient
import ma.smartgeo.app.location.LocationTracker
import ma.smartgeo.app.data.SharingStatus
import ma.smartgeo.app.location.RequestResponder
import ma.smartgeo.app.location.PhoneNotifier
import ma.smartgeo.app.ui.theme.*

private const val ADMIN_ID = 1L
private const val BADGE_REFRESH_MS = 10_000L

// The 4 tabs of the bottom bar: French label + icon
enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Ma journée", Icons.Outlined.Home),
    POSITION("Position", Icons.Outlined.Place),
    MESSAGES("Messages", Icons.Outlined.ChatBubbleOutline),
    PROFILE("Profil", Icons.Outlined.Person)
}

// Secondary pages, opened full screen with a back arrow
enum class SubPage(val title: String) {
    NOTIFICATIONS("Notifications"),
    SCHEDULE("Programmation"),
    SETTINGS("Paramètres"),
    PASSWORD("Modifier le mot de passe"),
    ADDRESS("Aller à une adresse"),
    HISTORY("Mon historique")
}

@Composable
fun MainScreen(userName: String, onLogout: () -> Unit) {
    var currentTab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var subPage by rememberSaveable { mutableStateOf<SubPage?>(null) }
    var unread by remember { mutableIntStateOf(0) }
    var missionId by rememberSaveable { mutableStateOf<Long?>(null) }      // mission opened full screen
    var navigationId by rememberSaveable { mutableStateOf<Long?>(null) }   // mission we are navigating to
    val context = LocalContext.current

    // Red badge on "Messages": real number of unread messages from the admin, refreshed every 10 s
    LaunchedEffect(Unit) {
        while (true) {
                        val messages = AppData.repository.getMessages()
            unread = messages.count { it.senderId == ADMIN_ID && it.readAt == null }
            PhoneNotifier.onMessages(context, messages)
            // Sharing paused: refuse the admin's position requests (the GPS service is off)
            if (AppData.repository.getSharingState().status == SharingStatus.PAUSED) {
                                RequestResponder.answerPending(sharingActive = false, autoAnswer = false, position = null)
                    .forEach { PhoneNotifier.onRequestAnswered(context, it) }
            }
            delay(BADGE_REFRESH_MS)
        }
    }

    // Phone "back" button: close the secondary page first, then go back to Accueil
    BackHandler(enabled = subPage != null) { subPage = null }
    BackHandler(enabled = subPage == null && currentTab != Tab.HOME) { currentTab = Tab.HOME }
    BackHandler(enabled = missionId != null && navigationId == null) { missionId = null }
    BackHandler(enabled = navigationId != null) { navigationId = null }

    // ===== Video call from the admin: full screen above everything (CallHost.kt) =====
    if (videoCallShown()) return

    // ===== Navigation to a mission: full screen =====
    val navTo = navigationId
    if (navTo != null) {
        NavigationScreen(missionId = navTo, onExit = {
            navigationId = null
            missionId = navTo   // back to the mission (to finish it)
        })
        return
    }

    // ===== One mission: full screen =====
    val openMission = missionId
    if (openMission != null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(PageWhite)
                .systemBarsPadding()
        ) {
            MissionScreen(
                missionId = openMission,
                onBack = { missionId = null },
                onNavigate = { id -> navigationId = id }
            )
        }
        return
    }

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
                SubPage.SCHEDULE -> ScheduleScreen(onBack = { subPage = null })
                SubPage.SETTINGS -> SettingsScreen(onBack = { subPage = null })
                SubPage.PASSWORD -> PasswordScreen(onBack = { subPage = null })
                SubPage.ADDRESS -> AddressScreen(onBack = { subPage = null })
                SubPage.HISTORY -> HistoryScreen(onBack = { subPage = null })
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
                            onClick = {
                                currentTab = tab
                                if (tab == Tab.MESSAGES) unread = 0   // opening Messages = reading
                            },
                            icon = {
                                if (tab == Tab.MESSAGES && unread > 0) {
                                    BadgedBox(badge = {
                                        Badge(containerColor = Raspberry, contentColor = Color.White) { Text("$unread") }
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
                .consumeWindowInsets(innerPadding)
        ) {
            when (currentTab) {
                Tab.HOME -> HomeScreen(
                    userName = userName,
                    onOpenNotifications = { subPage = SubPage.NOTIFICATIONS },
                    onOpenMessages = { currentTab = Tab.MESSAGES },
                    onOpenMission = { id -> missionId = id },
                    onNavigate = { id -> navigationId = id }
                )
                Tab.POSITION -> PositionScreen(onOpenAddress = { subPage = SubPage.ADDRESS })
                Tab.MESSAGES -> MessagesScreen()
                Tab.PROFILE -> ProfileScreen(
                    onOpen = { page -> subPage = page },
                    onLogout = {
                        LocationTracker.stop(context)   // logging out = the GPS stops
                        ApiClient.token = null
                        onLogout()
                    }
                )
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

@Preview(showBackground = true)
@Composable
private fun MainScreenPreview() {
    SmartGeoTheme { MainScreen(userName = "Ali", onLogout = {}) }
}