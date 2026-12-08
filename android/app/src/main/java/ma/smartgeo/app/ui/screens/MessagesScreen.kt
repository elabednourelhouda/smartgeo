package ma.smartgeo.app.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ma.smartgeo.app.data.ApiClient
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.Message
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import ma.smartgeo.app.ui.theme.*
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val ADMIN_ID = 1L
private const val REFRESH_MS = 10_000L                 // check for new messages every 10 s
private const val MAX_FILE_BYTES = 8 * 1024 * 1024     // same limit as the server (8 MB)
private const val MAX_VOICE_MS = 120_000               // voice messages: 2 minutes max
private val AUDIO = Regex("\\.(m4a|aac|mp3|ogg|webm)$", RegexOption.IGNORE_CASE)

// One line in the conversation: a day separator or a message
private sealed interface ChatRow {
    data class Day(val label: String) : ChatRow
    data class Msg(val message: Message) : ChatRow
}

// The file chosen with 📎, not sent yet
private class PickedFile(val uri: Uri, val name: String)

@Composable
fun MessagesScreen() {
    val repo = AppData.repository
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val messages = remember { mutableStateListOf<Message>() }
    var loaded by remember { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var attachment by remember { mutableStateOf<PickedFile?>(null) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    // Voice message being recorded
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var voiceFile by remember { mutableStateOf<File?>(null) }
    var recordStart by remember { mutableLongStateOf(0L) }
    var recordSeconds by remember { mutableIntStateOf(0) }
    var adminPhone by remember { mutableStateOf<String?>(null) }

    // 📎 Opens the phone's file picker (photos, PDF…)
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) attachment = PickedFile(uri, fileNameOf(context, uri))
    }

    // Admin's phone number, for the "Appeler" button
    LaunchedEffect(Unit) {
        adminPhone = try {
            JSONObject(ApiClient.get("/api/contact")).optString("phone").ifBlank { null }
        } catch (e: IOException) {
            null
        } catch (e: JSONException) {
            null
        }
    }

    // Recording timer
    LaunchedEffect(recorder) {
        while (recorder != null) {
            recordSeconds = ((System.currentTimeMillis() - recordStart) / 1000).toInt()
            delay(250)
        }
    }

    // Leaving the screen while recording: stop and throw away
    DisposableEffect(Unit) {
        onDispose {
            recorder?.let { r ->
                try {
                    r.stop()
                } catch (e: RuntimeException) {
                    // nothing recorded yet
                }
                r.release()
            }
        }
    }

    // Load the conversation, mark the admin's messages as read, then check for new ones every 10 s
    LaunchedEffect(Unit) {
        repo.markMessagesAsRead()
        messages.addAll(repo.getMessages())
        loaded = true
        while (true) {
            delay(REFRESH_MS)
            val fresh = repo.getMessages()
            if (fresh.isNotEmpty() && fresh != messages.toList()) {
                messages.clear()
                messages.addAll(fresh)
                repo.markMessagesAsRead()
            }
        }
    }

    // Build the rows: day separators + messages
    val zone = ZoneId.systemDefault()
    val rows = buildList {
        var lastDay: LocalDate? = null
        messages.forEach { m ->
            val day = m.sentAt.atZone(zone).toLocalDate()
            if (day != lastDay) {
                add(ChatRow.Day(dayLabel(day)))
                lastDay = day
            }
            add(ChatRow.Msg(m))
        }
    }

    // Always scroll to the latest message
    LaunchedEffect(rows.size) {
        if (rows.isNotEmpty()) listState.animateScrollToItem(rows.lastIndex)
    }

    fun send() {
        val content = text.trim()
        val file = attachment
        if ((content.isEmpty() && file == null) || sending) return   // nothing to send
        sending = true
        error = null
        scope.launch {
            try {
                // Read the file's content (on a background thread)
                val bytes = file?.let { readBytes(context, it.uri) }
                if (bytes != null && bytes.size > MAX_FILE_BYTES) {
                    error = "Fichier trop volumineux (8 Mo maximum)."
                } else {
                    val sent = repo.sendMessage(content, file?.name, bytes)
                    messages.add(sent)
                    text = ""
                    attachment = null
                }
            } catch (e: IOException) {
                error = e.message ?: "Envoi impossible. Vérifiez la connexion."
            } finally {
                sending = false
            }
        }
    }

    // ===== Voice messages: tap 🎙 to record, tap ➤ to send (or ✕ to cancel) =====
    fun startRecording() {
        val file = File(context.cacheDir, "vocal-${System.currentTimeMillis()}.m4a")
        val r = newRecorder(context)
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(44_100)
            r.setMaxDuration(MAX_VOICE_MS)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
            voiceFile = file
            recordStart = System.currentTimeMillis()
            recordSeconds = 0
            recorder = r
            error = null
        } catch (e: IOException) {
            r.release()
            error = "Micro indisponible."
        } catch (e: IllegalStateException) {
            r.release()
            error = "Micro indisponible."
        }
    }

    fun stopRecording(sendIt: Boolean) {
        val r = recorder ?: return
        recorder = null
        val recorded = try {
            r.stop()
            true
        } catch (e: RuntimeException) {
            false   // too short: nothing usable
        }
        r.release()
        val file = voiceFile
        voiceFile = null
        if (!sendIt || !recorded || file == null) {
            file?.delete()
            if (sendIt && !recorded) error = "Message vocal trop court."
            return
        }
        sending = true
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                messages.add(repo.sendMessage("", "message-vocal.m4a", bytes))
            } catch (e: IOException) {
                error = e.message ?: "Envoi impossible. Vérifiez la connexion."
            } finally {
                file.delete()
                sending = false
            }
        }
    }

    val askMicrophone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else error = "Autorisez le micro pour envoyer un message vocal."
    }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()   // the message box moves up above the keyboard
    ) {
        // ===== Header: the administrator =====
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .background(BluePale, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("AD", color = BlueDeep, style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Administrateur", style = MaterialTheme.typography.titleSmall, color = Ink)
                Text(adminPhone ?: "Votre responsable SmartGeo", style = MaterialTheme.typography.bodySmall, color = Graphite)
            }
            // 📞 Real phone call (opens the dialer with the number)
            IconButton(
                onClick = { adminPhone?.let { callNumber(context, it) } },
                enabled = adminPhone != null,
                modifier = Modifier.background(BlushBg, CircleShape)
            ) {
                Icon(Icons.Outlined.Call, contentDescription = "Appeler l'administrateur", tint = Raspberry)
            }
        }
        HorizontalDivider(color = Line)

        // ===== The conversation =====
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFFFCFCFD))
        ) {
            when {
                !loaded -> CircularProgressIndicator(color = Cornflower, modifier = Modifier.align(Alignment.Center))
                messages.isEmpty() -> Text(
                    "Aucun message pour l'instant.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Graphite,
                    modifier = Modifier.align(Alignment.Center)
                )
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(rows) { row ->
                        when (row) {
                            is ChatRow.Day -> DaySeparator(row.label)
                            is ChatRow.Msg -> if (isCallEvent(row.message)) CallEventPill(row.message) else Bubble(row.message)
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = Line)

        // ===== Error (if sending failed) =====
        error?.let {
            Text(
                it,
                color = RaspberryDeep,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp)
            )
        }

        // ===== Chosen file (before sending) =====
        attachment?.let { picked ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(start = 12.dp, top = 8.dp)
                    .background(BluePale, RoundedCornerShape(50))
                    .padding(start = 12.dp, end = 4.dp)
            ) {
                Icon(Icons.Outlined.AttachFile, contentDescription = null, tint = BlueDeep, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(picked.name, color = BlueDeep, style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = { attachment = null }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Retirer le fichier", tint = BlueDeep, modifier = Modifier.size(16.dp))
                }
            }
        }

        // ===== Message box: 📎 + text + 🎙 / send — or the recording bar =====
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (recorder != null) {
                IconButton(
                    onClick = { stopRecording(sendIt = false) },
                    modifier = Modifier
                        .size(52.dp)
                        .border(1.dp, Silver, RoundedCornerShape(8.dp))
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Annuler l'enregistrement", tint = Graphite)
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .background(BlushBg, RoundedCornerShape(8.dp))
                        .border(1.dp, Blush, RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp)
                ) {
                    Box(Modifier.size(10.dp).background(Raspberry, CircleShape))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Enregistrement… ${recordSeconds / 60}:${(recordSeconds % 60).toString().padStart(2, '0')}",
                        color = RaspberryDeep,
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = { stopRecording(sendIt = true) },
                    modifier = Modifier
                        .size(52.dp)
                        .background(BlueDeep, RoundedCornerShape(8.dp))
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Envoyer le message vocal", tint = Color.White)
                }
            } else {
                IconButton(
                    onClick = { pickFile.launch("*/*") },
                    modifier = Modifier
                        .size(52.dp)
                        .border(1.dp, Silver, RoundedCornerShape(8.dp))
                ) {
                    Icon(Icons.Outlined.AttachFile, contentDescription = "Joindre un fichier", tint = Graphite)
                }
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("Écrire un message…") },
                    maxLines = 4,
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Cornflower,
                        unfocusedBorderColor = Silver,
                        cursorColor = BlueDeep
                    ),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                val nothingTyped = text.isBlank() && attachment == null
                IconButton(
                    onClick = {
                        if (nothingTyped) askMicrophone.launch(Manifest.permission.RECORD_AUDIO) else send()
                    },
                    enabled = !sending,
                    modifier = Modifier
                        .size(52.dp)
                        .background(if (nothingTyped) Raspberry else BlueDeep, RoundedCornerShape(8.dp))
                ) {
                    when {
                        sending -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        nothingTyped -> Icon(Icons.Outlined.Mic, contentDescription = "Message vocal", tint = Color.White)
                        else -> Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Envoyer", tint = Color.White)
                    }
                }
            }
        }
    }
}

// ===== "Aujourd'hui" pill =====
@Composable
private fun DaySeparator(label: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Graphite,
            modifier = Modifier
                .border(1.dp, Line, RoundedCornerShape(50))
                .background(PageWhite, RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 3.dp)
        )
    }
}

// ===== One message bubble =====
@Composable
private fun Bubble(m: Message) {
    val mine = m.senderId != ADMIN_ID
    val shape = if (mine) RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp) else RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp)
    val textColor = if (mine) Color.White else Ink
    val metaColor = if (mine) Color(0xFFD6DEFF) else Graphite

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start
    ) {
        Column(
            Modifier
                .widthIn(max = 290.dp)
                .then(
                    if (mine) Modifier.background(BlueDeep, shape)
                    else Modifier.border(1.dp, Line, shape).background(PageWhite, shape)
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            // Voice message: play / pause
            val voice = m.fileUrl?.takeIf { AUDIO.containsMatchIn(it) }
            if (voice != null) {
                VoiceMessage(voice, mine)
                if (m.content.isNotEmpty()) Spacer(Modifier.height(6.dp))
            }

            // Attachment chip
            m.fileUrl?.takeIf { voice == null }?.let { file ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(if (mine) Color.White.copy(alpha = 0.15f) else BlushBg, RoundedCornerShape(8.dp))
                        .padding(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.Description,
                        contentDescription = null,
                        tint = if (mine) Color.White else RaspberryDeep,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        file.substringAfterLast('/'),
                        color = if (mine) Color.White else RaspberryDeep,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                if (m.content.isNotEmpty()) Spacer(Modifier.height(6.dp))
            }

            if (m.content.isNotEmpty()) {
                Text(m.content, color = textColor, style = MaterialTheme.typography.bodyMedium)
            }

            // Time + ✓ / ✓✓
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text(formatTime(m.sentAt), style = MaterialTheme.typography.bodySmall, color = metaColor)
                if (mine) {
                    Spacer(Modifier.width(4.dp))
                    val read = m.readAt != null
                    Icon(
                        if (read) Icons.Outlined.DoneAll else Icons.Outlined.Done,
                        contentDescription = if (read) "Lu" else "Envoyé",
                        tint = if (read) Color.White else metaColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

// ===== Voice message player (downloads the file once, with the login token) =====
@Composable
private fun VoiceMessage(url: String, mine: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(url) {
        onDispose {
            player?.release()
            player = null
        }
    }

    fun toggle() {
        val current = player
        if (current != null) {
            if (current.isPlaying) current.pause() else current.start()
            playing = current.isPlaying
            return
        }
        loading = true
        scope.launch {
            try {
                val bytes = ApiClient.getBytes(url)
                val file = withContext(Dispatchers.IO) {
                    File(context.cacheDir, "lecture-${url.hashCode()}.${url.substringAfterLast('.')}").apply { writeBytes(bytes) }
                }
                val mp = MediaPlayer()
                mp.setDataSource(file.absolutePath)
                mp.setOnCompletionListener {
                    playing = false
                    it.seekTo(0)
                }
                mp.prepare()
                mp.start()
                player = mp
                playing = true
            } catch (e: IOException) {
                failed = true
            } catch (e: IllegalStateException) {
                failed = true
            }
            loading = false
        }
    }

    val tint = if (mine) Color.White else RaspberryDeep
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(if (mine) Color.White.copy(alpha = 0.15f) else BlushBg, RoundedCornerShape(8.dp))
            .padding(end = 12.dp)
    ) {
        IconButton(onClick = { toggle() }, enabled = !loading && !failed) {
            when {
                loading -> CircularProgressIndicator(color = tint, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                playing -> Icon(Icons.Filled.Pause, contentDescription = "Pause", tint = tint)
                else -> Icon(Icons.Filled.PlayArrow, contentDescription = "Écouter", tint = tint)
            }
        }
        Icon(Icons.Outlined.Mic, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(if (failed) "Lecture impossible" else "Message vocal", color = tint, style = MaterialTheme.typography.labelMedium)
    }
}

// ===== Helpers =====
private fun newRecorder(context: Context): MediaRecorder =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context)
    else @Suppress("DEPRECATION") MediaRecorder()

/** Opens the phone app with the number ready (the agent presses "call" himself). */
private fun callNumber(context: Context, phone: String) {
    val number = phone.filter { it.isDigit() || it == '+' }
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
    } catch (e: ActivityNotFoundException) {
        // no phone app (rare on a tablet): nothing to open
    }
}

private fun dayLabel(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> "Aujourd'hui"
        today.minusDays(1) -> "Hier"
        else -> day.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH))
    }
}

// Gets the real name of the picked file (e.g. "rapport.pdf")
private fun fileNameOf(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    } ?: "piece-jointe"

// Reads the picked file's content, on a background thread
private suspend fun readBytes(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IOException("Impossible de lire le fichier.")
}