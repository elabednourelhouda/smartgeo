package ma.smartgeo.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ma.smartgeo.app.call.CallWatcher
import ma.smartgeo.app.call.Ringer
import ma.smartgeo.app.call.WebRtcClient
import ma.smartgeo.app.data.CallApi
import ma.smartgeo.app.data.IncomingCall
import ma.smartgeo.app.ui.theme.*
import java.io.IOException

private val CALL_PERMISSIONS = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)

// "L'administrateur vous appelle": full screen, ringtone + vibration, Accepter / Refuser.
// Camera and micro permissions are asked when the agent accepts; refused = the call is refused politely.
@Composable
fun IncomingCallScreen(call: IncomingCall) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    CallWindowEffect()
    DisposableEffect(Unit) {
        val ringer = Ringer(context)
        ringer.start()
        onDispose { ringer.stop() }
    }
    // While it rings: load WebRTC (no camera, no micro) so "Accepter" starts faster
    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) { WebRtcClient.warmUp(context) }
    }
    BackHandler { /* like a real phone: the agent must choose Accepter or Refuser */ }

    fun refuse(message: String?) {
        busy = true
        scope.launch {
            try {
                CallApi.refuse(call.id)
            } catch (e: IOException) {
                // already missed or cancelled: nothing to refuse
            }
            message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            CallWatcher.close(context)
        }
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) {
            CallWatcher.accepted(call)
        } else {
            refuse("Appel refusé : autorisez la caméra et le micro pour répondre aux appels vidéo.")
        }
    }

    IncomingCallContent(
        enabled = !busy,
        onAccept = {
            busy = true
            if (hasCallPermissions(context)) CallWatcher.accepted(call) else permissions.launch(CALL_PERMISSIONS)
        },
        onRefuse = { refuse(null) }
    )
}

private fun hasCallPermissions(context: Context): Boolean = CALL_PERMISSIONS.all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

@Composable
private fun IncomingCallContent(enabled: Boolean, onAccept: () -> Unit, onRefuse: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "ring").animateFloat(
        initialValue = 1f, targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulse"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BlueDeep, Ink)))
            .systemBarsPadding()
            .padding(horizontal = 24.dp, vertical = 48.dp)
    ) {
        Text("Appel vidéo SmartGeo", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.weight(1f))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(120.dp)
                .scale(pulse)
                .background(Cornflower, CircleShape)
        ) {
            Text("AD", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "L'administrateur vous appelle",
            color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.weight(1.4f))
        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
            RoundCallButton("Refuser", Icons.Filled.CallEnd, Raspberry, enabled, onRefuse)
            RoundCallButton("Accepter", Icons.Filled.Videocam, Cornflower, enabled, onAccept)
        }
    }
}

@Composable
internal fun RoundCallButton(label: String, icon: ImageVector, color: Color, enabled: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(
            onClick = onClick,
            enabled = enabled,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = color, contentColor = Color.White,
                disabledContainerColor = color.copy(alpha = 0.5f), disabledContentColor = Color.White
            ),
            modifier = Modifier.size(72.dp)
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.bodyLarge)
    }
}

@Preview
@Composable
private fun IncomingCallPreview() {
    SmartGeoTheme { IncomingCallContent(enabled = true, onAccept = {}, onRefuse = {}) }
}
