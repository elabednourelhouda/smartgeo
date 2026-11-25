package ma.smartgeo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.ui.theme.*

@Composable
fun PasswordScreen(onBack: () -> Unit) {
    val repo = AppData.repository
    val scope = rememberCoroutineScope()

    var current by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    // Any typing hides the previous message
    fun clearMessages() { error = null; success = false }

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar("Modifier le mot de passe", onBack)

        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Text(
                "Votre nouveau mot de passe doit contenir au moins 8 caractères.",
                style = MaterialTheme.typography.bodyMedium,
                color = Graphite
            )
            Spacer(Modifier.height(20.dp))

            PasswordField("Mot de passe actuel", current) { current = it; clearMessages() }
            Spacer(Modifier.height(14.dp))
            PasswordField("Nouveau mot de passe", newPassword) { newPassword = it; clearMessages() }
            Spacer(Modifier.height(14.dp))
            PasswordField("Confirmer le nouveau mot de passe", confirm) { confirm = it; clearMessages() }

            error?.let {
                Spacer(Modifier.height(16.dp))
                Text(
                    it,
                    color = RaspberryDeep,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BlushBg, RoundedCornerShape(8.dp))
                        .padding(12.dp)
                )
            }
            if (success) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Mot de passe modifié.",
                    color = BlueDeep,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BluePale, RoundedCornerShape(8.dp))
                        .padding(12.dp)
                )
            }

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = {
                    when {
                        current.isBlank() || newPassword.isBlank() || confirm.isBlank() ->
                            error = "Remplissez les trois champs."
                        newPassword.length < 8 ->
                            error = "Le nouveau mot de passe doit contenir au moins 8 caractères."
                        newPassword != confirm ->
                            error = "Les deux nouveaux mots de passe ne sont pas identiques."
                        newPassword == current ->
                            error = "Le nouveau mot de passe doit être différent de l'actuel."
                        else -> scope.launch {
                            saving = true
                            // Later (Malak): a password-change route on the server
                            val ok = repo.changePassword(current, newPassword)
                            saving = false
                            if (ok) {
                                success = true
                                current = ""; newPassword = ""; confirm = ""
                            } else {
                                error = "Le mot de passe actuel est incorrect."
                            }
                        }
                    }
                },
                enabled = !saving,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BlueDeep, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(if (saving) "Enregistrement…" else "Enregistrer", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun PasswordField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        shape = RoundedCornerShape(8.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Cornflower,
            unfocusedBorderColor = Silver,
            focusedLabelColor = BlueDeep,
            cursorColor = BlueDeep
        ),
        modifier = Modifier.fillMaxWidth()
    )
}