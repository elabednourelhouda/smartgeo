package ma.smartgeo.app.ui.screens

import android.content.Context
import android.net.Uri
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
import androidx.compose.material.icons.outlined.AttachFile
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ma.smartgeo.app.data.AppData
import ma.smartgeo.app.data.Message
import ma.smartgeo.app.ui.theme.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val ADMIN_ID = 1L
private val REPLIES = listOf(
    "Bien reçu, merci.",
    "D'accord, merci pour l'information.",
    "Parfait, bon courage !",
    "Je regarde ça tout de suite."
)

// One line in the conversation: a day separator, a message, or "is typing…"
private sealed interface ChatRow {
    data class Day(val label: String) : ChatRow
    data class Msg(val message: Message) : ChatRow
    data object Typing : ChatRow
}

@Composable
fun MessagesScreen() {
    val repo = AppData.repository
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val messages = remember { mutableStateListOf<Message>() }
    var loaded by remember { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var attachment by remember { mutableStateOf<String?>(null) }   // name of the chosen file
    var adminTyping by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // 📎 Opens the phone's file picker (photos, PDF…)
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) attachment = fileNameOf(context, uri)
    }

    // Load the conversation once, and mark the admin's messages as read
    LaunchedEffect(Unit) {
        repo.markMessagesAsRead()
        messages.addAll(repo.getMessages())
        loaded = true
    }

    // Build the rows: day separators + messages (+ "typing…" at the end)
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
        if (adminTyping) add(ChatRow.Typing)
    }

    // Always scroll to the latest message
    LaunchedEffect(rows.size) {
        if (rows.isNotEmpty()) listState.animateScrollToItem(rows.lastIndex)
    }

    fun send() {
        val content = text.trim()
        val file = attachment
        if (content.isEmpty() && file == null) return   // nothing to send
        text = ""
        attachment = null
        scope.launch {
            val sent = repo.sendMessage(content, file)
            messages.add(sent)

            // ===== SIMULATION of the admin's answer (until Malak's backend + WebSocket) =====
            delay(1200)
            val index = messages.indexOfFirst { it.id == sent.id }
            if (index >= 0) messages[index] = messages[index].copy(readAt = Instant.now())   // ✓✓
            adminTyping = true
            delay(2000)
            adminTyping = false
            messages.add(
                Message(System.currentTimeMillis(), ADMIN_ID, sent.senderId, REPLIES.random(), null, Instant.now(), Instant.now())
            )
        }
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
            Column {
                Text("Administrateur", style = MaterialTheme.typography.titleSmall, color = Ink)
                Text("Votre responsable SmartGeo", style = MaterialTheme.typography.bodySmall, color = Graphite)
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
            if (!loaded) {
                CircularProgressIndicator(color = Cornflower, modifier = Modifier.align(Alignment.Center))
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(rows) { row ->
                        when (row) {
                            is ChatRow.Day -> DaySeparator(row.label)
                            is ChatRow.Msg -> Bubble(row.message)
                            ChatRow.Typing -> TypingBubble()
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = Line)

        // ===== Chosen file (before sending) =====
        attachment?.let { name ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(start = 12.dp, top = 8.dp)
                    .background(BluePale, RoundedCornerShape(50))
                    .padding(start = 12.dp, end = 4.dp)
            ) {
                Icon(Icons.Outlined.AttachFile, contentDescription = null, tint = BlueDeep, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(name, color = BlueDeep, style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = { attachment = null }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Retirer le fichier", tint = BlueDeep, modifier = Modifier.size(16.dp))
                }
            }
        }

        // ===== Message box: 📎 + text + send =====
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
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
            IconButton(
                onClick = { send() },
                modifier = Modifier
                    .size(52.dp)
                    .background(BlueDeep, RoundedCornerShape(8.dp))
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Envoyer", tint = Color.White)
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
            // Attachment chip
            m.fileUrl?.let { file ->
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

// ===== "L'administrateur écrit…" =====
@Composable
private fun TypingBubble() {
    Text(
        text = "L'administrateur écrit…",
        style = MaterialTheme.typography.bodySmall,
        fontStyle = FontStyle.Italic,
        color = Graphite,
        modifier = Modifier
            .border(1.dp, Line, RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp))
            .background(PageWhite, RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

// ===== Helpers =====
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
    } ?: "pièce-jointe"