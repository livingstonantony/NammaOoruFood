package dev.livin.nammaoorufood

import android.os.Bundle
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

class MainActivity : ComponentActivity() {
    private val requestNotificationsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onStart() {
        super.onStart()
        if (BuildVariant == AppVariant.OWNER) {
            isOwnerAppInForeground = true
        }
    }

    override fun onStop() {
        if (BuildVariant == AppVariant.OWNER) {
            isOwnerAppInForeground = false
        }
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (BuildVariant == AppVariant.OWNER) {
            createNewOrdersChannel()
        } else {
            createCustomerOrderUpdatesChannel()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationsPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            App(BuildVariant)
        }
    }

    private fun createNewOrdersChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            OWNER_PUSH_CHANNEL_ID,
            "New orders",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Alerts when a customer places an order"
            setSound(
                Settings.System.DEFAULT_NOTIFICATION_URI,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun createCustomerOrderUpdatesChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CUSTOMER_ORDER_UPDATES_CHANNEL_ID,
            "Order updates",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Updates when the hotel changes your order status"
            setSound(
                Settings.System.DEFAULT_NOTIFICATION_URI,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val OWNER_PUSH_CHANNEL_ID = "new_orders_v2"
        const val CUSTOMER_ORDER_UPDATES_CHANNEL_ID = "customer_order_updates"

        @Volatile
        var isOwnerAppInForeground = false
            private set
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App(BuildVariant)
}