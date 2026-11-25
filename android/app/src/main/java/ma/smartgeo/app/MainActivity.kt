package ma.smartgeo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import ma.smartgeo.app.ui.screens.LoginScreen
import ma.smartgeo.app.ui.theme.SmartGeoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SmartGeoTheme {
                // TEMPORARY: login screen, then a simple "Bienvenue" text.
                // Next step: real navigation between all the screens.
                var userName by remember { mutableStateOf<String?>(null) }

                if (userName == null) {
                    LoginScreen(onLoggedIn = { userName = it })
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Bienvenue, $userName !", style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
        }
    }
}