package ma.smartgeo.app.ui.screens

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ma.smartgeo.app.call.CallWatcher
import ma.smartgeo.app.call.WebRtcClient
import ma.smartgeo.app.data.ApiClient
import ma.smartgeo.app.data.CallApi
import ma.smartgeo.app.data.IncomingCall
import ma.smartgeo.app.ui.theme.*
import org.json.JSONException
import org.webrtc.PeerConnection.PeerConnectionState
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import java.io.IOException
import java.util.Locale

private const val STATUS_CHECK_MS = 2_000L
private const val VIDEO_WAIT_MS = 4_000L   // connected but still no image after 4 s: show the video area anyway
private const val NETWORK_PROBLEM =
    "Connexion vidéo impossible : le téléphone et le PC doivent être sur le même réseau Wi-Fi."

// The video call: big video of the admin, small video of the agent, 4 buttons.
// Everything (camera, micro, connection, renderers) is freed when the screen closes.
// The app checks the call every 2 s: when the admin hangs up, it goes back to the previous screen.
@Composable
fun VideoCallScreen(call: IncomingCall) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Created first, so it is freed last (after the renderers)
    val client = remember(call.id) { WebRtcClient(context) }
    DisposableEffect(client) { onDispose { client.release() } }

    val connection by client.connection.collectAsState()
    val admin by client.remoteMedia.collectAsState()   // admin's camera / micro (data channel)
    var micOn by remember { mutableStateOf(true) }
    var cameraOn by remember { mutableStateOf(true) }
    var connectedAt by remember { mutableStateOf<Long?>(null) }
    var adminVideoShown by remember { mutableStateOf(false) }   // first image of the admin drawn
    var ending by remember { mutableStateOf(false) }
    var localRenderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }

    CallWindowEffect()
    BackHandler { /* use the red button to hang up */ }

    fun hangUp(message: String?) {
        if (ending) return
        ending = true
        scope.launch {
            try {
                CallApi.end(call.id)
            } catch (e: IOException) {
                // already ended on the server
            }
            closeCall(context, message)
        }
    }

    // 1. Answer the admin's offer, 2. then check every 2 s whether the call is still running
    LaunchedEffect(call.id) {
        try {
            CallApi.answer(call.id, client.answer(call.offer))
            client.logStep("réponse envoyée au serveur")
        } catch (e: IOException) {
            val message = if (e is ApiClient.ApiException && e.code == 400) "Cet appel n'est plus disponible." else e.message
            hangUp(message ?: "Appel impossible.")
            return@LaunchedEffect
        }
        while (!ending) {
            delay(STATUS_CHECK_MS)
            val status = try {
                CallApi.status(call.id)
            } catch (e: IOException) {
                continue   // network hiccup: try again
            } catch (e: JSONException) {
                continue
            }
            if (status != "ACCEPTED" && !ending) {
                ending = true
                closeCall(context, "Appel terminé")
            }
        }
    }

    LaunchedEffect(connection) {
        when (connection) {
            PeerConnectionState.CONNECTED -> if (connectedAt == null) connectedAt = SystemClock.elapsedRealtime()
            PeerConnectionState.FAILED -> hangUp(NETWORK_PROBLEM)
            else -> Unit
        }
    }

    // Fallback: connected but still no image after a few seconds → stop showing "Connexion en cours…"
    LaunchedEffect(connectedAt) {
        if (connectedAt != null) {
            delay(VIDEO_WAIT_MS)
            adminVideoShown = true
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Ink)
    ) {
        // Admin's video, full screen
        AndroidView(
            factory = { ctx ->
                SurfaceViewRenderer(ctx).apply {
                    init(client.eglContext, object : RendererCommon.RendererEvents {
                        override fun onFirstFrameRendered() {   // renderer thread
                            client.logStep("première image de l'admin affichée")
                            post { adminVideoShown = true }
                        }

                        override fun onFrameResolutionChanged(width: Int, height: Int, rotation: Int) = Unit
                    })
                    setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                    setEnableHardwareScaler(true)
                    client.showRemoteVideo(this)
                }
            },
            onRelease = { it.release() },
            modifier = Modifier.fillMaxSize()
        )

        if (!adminVideoShown) {
            // Until the admin's first image: who + status, instead of a black screen
            AdminPlaceholder(icon = null, text = "Connexion en cours…")
        } else if (!admin.camera) {
            // Admin's camera off: initials instead of the last frozen image
            AdminPlaceholder(icon = Icons.Filled.VideocamOff, text = "Caméra coupée")
        }

        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                connectedAt?.let { CallClock(it) }
                if (connectedAt != null && !admin.mic) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .background(Raspberry, CircleShape)
                    ) {
                        Icon(
                            Icons.Filled.MicOff, contentDescription = "Micro de l'administrateur coupé",
                            tint = Color.White, modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                // Agent's own video, small, top right (mirrored with the front camera)
                AndroidView(
                    factory = { ctx ->
                        SurfaceViewRenderer(ctx).apply {
                            init(client.eglContext, null)
                            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                            setZOrderMediaOverlay(true)   // drawn above the big video
                            setMirror(client.frontCamera)
                            client.showLocalVideo(this)
                            localRenderer = this
                        }
                    },
                    onRelease = { it.release() },
                    modifier = Modifier
                        .size(width = 108.dp, height = 144.dp)
                        .border(2.dp, Color.White, RoundedCornerShape(4.dp))
                )
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                ToggleCallButton(
                    on = micOn, iconOn = Icons.Filled.Mic, iconOff = Icons.Filled.MicOff,
                    labelOn = "Couper le micro", labelOff = "Réactiver le micro"
                ) {
                    micOn = !micOn
                    client.setMicrophoneOn(micOn)
                }
                ToggleCallButton(
                    on = cameraOn, iconOn = Icons.Filled.Videocam, iconOff = Icons.Filled.VideocamOff,
                    labelOn = "Couper la caméra", labelOff = "Réactiver la caméra"
                ) {
                    cameraOn = !cameraOn
                    client.setCameraOn(cameraOn)
                }
                ToggleCallButton(
                    on = true, iconOn = Icons.Filled.Cameraswitch, iconOff = Icons.Filled.Cameraswitch,
                    labelOn = "Changer de caméra", labelOff = "Changer de caméra"
                ) {
                    client.switchCamera { front -> localRenderer?.post { localRenderer?.setMirror(front) } }
                }
                FilledIconButton(
                    onClick = { hangUp(null) },
                    enabled = !ending,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Raspberry, contentColor = Color.White),
                    modifier = Modifier.size(64.dp)
                ) {
                    Icon(Icons.Filled.CallEnd, contentDescription = "Raccrocher", modifier = Modifier.size(30.dp))
                }
            }
        }
    }
}

/** Covers the admin's video: while connecting, or while the admin's camera is off. */
@Composable
private fun AdminPlaceholder(icon: ImageVector?, text: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(96.dp)
                .background(Cornflower, CircleShape)
        ) {
            Text("AD", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        Text("Administrateur", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon?.let {
                Icon(it, contentDescription = null, tint = Silver, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(text, color = Silver)
        }
    }
}

/** Call duration, like the web admin (mm:ss). */
@Composable
private fun CallClock(startedAt: Long) {
    var seconds by remember { mutableLongStateOf(0L) }
    LaunchedEffect(startedAt) {
        while (true) {
            seconds = (SystemClock.elapsedRealtime() - startedAt) / 1000
            delay(1000)
        }
    }
    Text(
        String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60),
        color = Color.White,
        modifier = Modifier
            .background(Ink.copy(alpha = 0.6f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    )
}

@Composable
private fun ToggleCallButton(
    on: Boolean, iconOn: ImageVector, iconOff: ImageVector,
    labelOn: String, labelOff: String, onClick: () -> Unit
) {
    FilledIconButton(
        onClick = onClick,
        shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (on) Color.White.copy(alpha = 0.2f) else Color.White,
            contentColor = if (on) Color.White else Raspberry
        ),
        modifier = Modifier.size(56.dp)
    ) {
        Icon(if (on) iconOn else iconOff, contentDescription = if (on) labelOn else labelOff)
    }
}

/** Back to the previous screen, with a short message if needed. */
private fun closeCall(context: Context, message: String?) {
    message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    CallWatcher.close(context)
}
