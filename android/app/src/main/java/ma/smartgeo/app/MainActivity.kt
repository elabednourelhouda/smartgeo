package ma.smartgeo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ma.smartgeo.app.data.ApiClient
import ma.smartgeo.app.ui.screens.LoginScreen
import ma.smartgeo.app.ui.screens.MainScreen
import ma.smartgeo.app.ui.theme.SmartGeoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ApiClient.loadServer(this)   // server address chosen on the login screen (default: cable)
        setContent {
            SmartGeoTheme {
                // null = not logged in -> login screen; otherwise -> the app with its 4 tabs
                var userName by remember { mutableStateOf<String?>(null) }

                val name = userName
                if (name == null) {
                    LoginScreen(onLoggedIn = { userName = it })
                } else {
                    MainScreen(userName = name, onLogout = { userName = null })
                }
            }
        }
    }
}