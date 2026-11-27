package ma.smartgeo.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ma.smartgeo.app.R
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.ui.theme.BlueDeep
import ma.smartgeo.app.ui.theme.BlushBg
import ma.smartgeo.app.ui.theme.Cornflower
import ma.smartgeo.app.ui.theme.Graphite
import ma.smartgeo.app.ui.theme.Ink
import ma.smartgeo.app.ui.theme.PageWhite
import ma.smartgeo.app.ui.theme.RaspberryDeep
import ma.smartgeo.app.ui.theme.Silver
import ma.smartgeo.app.ui.theme.SmartGeoTheme

@Composable
fun LoginScreen(onLoggedIn: (String) -> Unit) {
    val scope = rememberCoroutineScope()

    // What the user types (Compose redraws the screen when these change)
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    // Same field style as the web: 8 dp corners, silver border, cornflower when focused
    val fieldShape = RoundedCornerShape(8.dp)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Cornflower,
        unfocusedBorderColor = Silver,
        focusedLabelColor = BlueDeep,
        cursorColor = BlueDeep
    )

    // Asks the repository (real server or fake data, see AppData)
    fun login() {
        if (username.isBlank() || password.isBlank()) {
            error = "Saisissez votre identifiant et votre mot de passe."
            return
        }
        loading = true
        error = null
        scope.launch {
            val user = AppData.repository.login(username.trim(), password)
            loading = false
            if (user != null) {
                onLoggedIn(user.name)
            } else {
                error = "Identifiant ou mot de passe incorrect (ou serveur injoignable)."
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageWhite)
            .systemBarsPadding()            // stay below the status bar
            .imePadding()                   // move up when the keyboard opens
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp)
    ) {
        // ===== Logo =====
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.ic_logo),
                contentDescription = null,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text("SmartGeo", style = MaterialTheme.typography.titleLarge, color = Ink)
        }

        Spacer(Modifier.height(48.dp))

        // ===== Title =====
        Text(
            text = "ESPACE UTILISATEUR",
            color = RaspberryDeep,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            modifier = Modifier
                .background(BlushBg, RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 5.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text("Bienvenue", style = MaterialTheme.typography.headlineLarge, color = Ink)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Connectez-vous pour partager votre position et échanger avec votre administrateur.",
            style = MaterialTheme.typography.bodyLarge,
            color = Graphite
        )

        Spacer(Modifier.height(32.dp))

        // ===== Fields =====
        OutlinedTextField(
            value = username,
            onValueChange = { username = it; error = null },
            label = { Text("Identifiant") },
            singleLine = true,
            shape = fieldShape,
            colors = fieldColors,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; error = null },
            label = { Text("Mot de passe") },
            singleLine = true,
            shape = fieldShape,
            colors = fieldColors,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            trailingIcon = {
                TextButton(onClick = { showPassword = !showPassword }) {
                    Text(if (showPassword) "Masquer" else "Afficher", color = BlueDeep)
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        // ===== Error message (blush, like on the web) =====
        error?.let {
            Spacer(Modifier.height(14.dp))
            Text(
                text = it,
                color = RaspberryDeep,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BlushBg, RoundedCornerShape(8.dp))
                    .padding(12.dp)
            )
        }

        Spacer(Modifier.height(24.dp))

        // ===== Button =====
        Button(
            onClick = { login() },
            enabled = !loading,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Cornflower, contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            if (loading) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            } else {
                Text("Se connecter", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }

        Spacer(Modifier.height(40.dp))

        // ===== Credit =====
        Text(
            text = "Conçu par Malak ZERHOUNI & Nour El Houda EL ABED · GINFO · S7 · UIC · SmartGeo 2026",
            style = MaterialTheme.typography.bodySmall,
            color = Graphite,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenPreview() {
    SmartGeoTheme { LoginScreen(onLoggedIn = {}) }
}