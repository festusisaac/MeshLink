package app.meshlink

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.meshlink.model.MeshMessage
import app.meshlink.model.MessageType

/** Builds and posts MeshLink's notifications. */
internal object MeshNotifications {

    const val RELAY_NOTIFICATION_ID = 1

    private const val RELAY_CHANNEL = "relay"
    private const val MESSAGES_CHANNEL = "messages"
    private const val OPEN_APP_REQUEST = 0
    private const val STOP_REQUEST = 1

    /** Creates the notification channels (Android 8+). Safe to call repeatedly. */
    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = ContextCompat.getSystemService(context, NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(RELAY_CHANNEL, "Relaying", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while MeshLink relays messages in the background"
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(MESSAGES_CHANNEL, "Alerts and messages", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "New alerts and direct messages for you"
            },
        )
    }

    /** The persistent "relaying" notification of the foreground service. */
    fun relaying(context: Context, nearbyCount: Int): Notification =
        NotificationCompat.Builder(context, RELAY_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_mesh)
            .setContentTitle("MeshLink is relaying messages")
            .setContentText("$nearbyCount nearby")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(context))
            .addAction(0, "Stop", stopIntent(context))
            .build()

    /** Updates the persistent notification's peer count. */
    fun updateRelaying(context: Context, nearbyCount: Int) {
        post(context, RELAY_NOTIFICATION_ID, relaying(context, nearbyCount))
    }

    /** Shows a notification for a newly arrived alert or direct message. */
    fun showIncoming(context: Context, message: MeshMessage) {
        val title = when (message.type) {
            MessageType.ALERT -> "${message.category?.label() ?: "Alert"} from ${message.senderName}"
            MessageType.DIRECT -> "Message from ${message.senderName}"
        }
        val notification = NotificationCompat.Builder(context, MESSAGES_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_mesh)
            .setContentTitle(title)
            .setContentText(message.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        post(context, message.id.hashCode(), notification)
    }

    /** Posts only if the user allows notifications (Android 13+ asks at runtime). */
    private fun post(context: Context, id: Int, notification: Notification) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ContextCompat.getSystemService(context, NotificationManager::class.java)?.notify(id, notification)
    }

    private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        OPEN_APP_REQUEST,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun stopIntent(context: Context): PendingIntent = PendingIntent.getService(
        context,
        STOP_REQUEST,
        Intent(context, MeshService::class.java).setAction(MeshService.ACTION_STOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun Enum<*>.label(): String = name.lowercase().replaceFirstChar { it.uppercase() }
}
