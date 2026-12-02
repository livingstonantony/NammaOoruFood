package dev.livin.nammaoorufood

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class OwnerFirebaseMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        if (MainActivity.isOwnerAppInForeground) return

        val orderId = message.data["orderId"]
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            orderId?.let { putExtra(EXTRA_ORDER_ID, it) }
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            orderId?.hashCode() ?: 0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, MainActivity.OWNER_PUSH_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(message.notification?.title ?: "New order received")
            .setContentText(message.notification?.body ?: "A customer has placed a new order.")
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val notificationId = orderId?.hashCode() ?: System.currentTimeMillis().toInt()
        getSystemService(NotificationManager::class.java).notify(notificationId, notification)
    }

    companion object {
        const val EXTRA_ORDER_ID = "orderId"
    }
}
