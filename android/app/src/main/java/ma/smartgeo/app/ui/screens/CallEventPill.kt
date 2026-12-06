package ma.smartgeo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhoneDisabled
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ma.smartgeo.app.data.Message
import ma.smartgeo.app.ui.theme.GreyPale
import ma.smartgeo.app.ui.theme.Graphite
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Call history saved by the server as a message from the admin ("📹 Appel manqué"...):
// shown as a small centered grey line, like the web admin, not as a bubble.

private const val CALL_PREFIX = "📹"
private const val ADMIN_ACCOUNT_ID = 1L
private val NOT_ANSWERED = setOf("Appel refusé", "Appel manqué", "Appel annulé")
private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

/** A call history line (sent by the admin, text only, starting with 📹). */
fun isCallEvent(m: Message): Boolean =
    m.senderId == ADMIN_ACCOUNT_ID && m.fileUrl == null && m.content.startsWith(CALL_PREFIX)

@Composable
fun CallEventPill(m: Message) {
    val label = m.content.removePrefix(CALL_PREFIX).trim()
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .background(GreyPale, RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Icon(
                if (label in NOT_ANSWERED) Icons.Outlined.PhoneDisabled else Icons.Outlined.Videocam,
                contentDescription = null,
                tint = Graphite,
                modifier = Modifier.size(16.dp)
            )
            Text(label, style = MaterialTheme.typography.bodySmall, color = Graphite)
            Text(
                m.sentAt.atZone(ZoneId.systemDefault()).format(HOUR),
                style = MaterialTheme.typography.labelSmall,
                color = Graphite
            )
        }
    }
}
