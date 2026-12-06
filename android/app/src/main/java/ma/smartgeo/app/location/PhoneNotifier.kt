package ma.smartgeo.app.location

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ma.smartgeo.app.MainActivity
import ma.smartgeo.app.data.Message

// Phone notifications for new messages and position requests (no Firebase:
// the app checks the server regularly and notifies when something new arrives).
object PhoneNotifier {

    private const val CHANNEL_ID = "events"
    private const val PREFS = "notifier"
    private const val KEY_LAST_MESSAGE = "lastMessageId"
    private const val ADMIN_ID = 1L
    private const val MESSAGE_NOTIFICATION_ID = 1001
    private const val REQUEST_NOTIFICATION_ID = 1002
    private const val CHECK_IN_NOTIFICATION_ID = 1003

    /** Notifies the newest unread message from the admin that was not notified yet. */
    fun onMessages(context: Context, messages: List<Message>) {
        val newest = messages.maxOfOrNull { it.id } ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_MESSAGE, -1L)
        prefs.edit().putLong(KEY_LAST_MESSAGE, maxOf(newest, last)).apply()
        if (last == -1L) return   // first check: don't notify old messages

        messages.lastOrNull { it.senderId == ADMIN_ID && it.id > last && it.readAt == null }?.let {
            show(context, MESSAGE_NOTIFICATION_ID, "Nouveau message de l'administrateur", it.content.ifBlank { "Pièce jointe" })
        }
    }

    /** Informs the user about a position request and what the app did. */
    fun onRequestAnswered(context: Context, status: String) {
        val text = when (status) {
            "TRANSMITTED" -> "L'administrateur a demandé votre position : elle a été transmise."
            "REFUSED" -> "L'administrateur a demandé votre position : refusée, votre partage est en pause."
            else -> "L'administrateur demande votre position."
        }
        show(context, REQUEST_NOTIFICATION_ID, "Demande de position", text)
    }

    /** The GPS checked the agent in at a mission (automatic check-in). */
    fun onCheckIn(context: Context, missionTitle: String) {
        show(context, CHECK_IN_NOTIFICATION_ID, "📍 Vous êtes sur place", "Pointage automatique : $missionTitle")
    }

    private fun show(context: Context, id: Int, title: String, text: String) {
        // Android 13+: only if the user allowed notifications
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Messages et demandes", NotificationManager.IMPORTANCE_DEFAULT)
        )
        // Tapping the notification opens the app
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // notifications not allowed: nothing to do
        }
    }
}