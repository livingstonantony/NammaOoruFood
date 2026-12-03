package dev.livin.nammaoorufood

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class CustomerFirebaseMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val orderId = message.data["orderId"]
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            orderId?.let { putExtra(EXTRA_ORDER_ID, it) }
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            message.data["status"]?.hashCode() ?: orderId?.hashCode() ?: 0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, MainActivity.CUSTOMER_ORDER_UPDATES_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(message.notification?.title ?: "Order update")
            .setContentText(message.notification?.body ?: "Your order status has changed.")
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val notificationId = "${orderId.orEmpty()}:${message.data["status"].orEmpty()}".hashCode()
        getSystemService(NotificationManager::class.java).notify(notificationId, notification)
    }

    companion object {
        const val EXTRA_ORDER_ID = "orderId"
    }
}
