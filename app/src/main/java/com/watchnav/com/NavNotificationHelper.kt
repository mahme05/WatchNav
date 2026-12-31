package com.watchnav.com

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object NavNotificationHelper {
    private const val CHANNEL_ID = "watchnav_alerts_v1"
    private const val CHANNEL_NAME = "WatchNav Alerts"
    private const val ALERT_NOTIFICATION_ID = 1002

    private val _currentDirection = MutableStateFlow<NavDirection?>(null)
    val currentDirection = _currentDirection.asStateFlow()

    private fun getNotificationManager(context: Context): NotificationManager {
        return context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    /** False when the user blocked WatchNav's notifications, so nothing can reach the watch. */
    fun canPost(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val channel = getNotificationManager(context).getNotificationChannel(CHANNEL_ID) ?: return true
        return channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getNotificationManager(context)
            // Check if channel already exists
            if (notificationManager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Active turn-by-turn alerts routed to your smartwatch"
                    enableLights(true)
                }
                notificationManager.createNotificationChannel(channel)
            }
        }
    }

    /**
     * Builds the notification object suited for smartwatch delivery.
     */
    fun buildNotification(context: Context, direction: NavDirection, alert: Boolean): Notification {
        createNotificationChannel(context)

        val title = if (direction.distance.isNotBlank()) {
            "${direction.distance} → ${direction.instruction}"
        } else {
            direction.instruction
        }

        // Prepend action to street name if available
        val displayStreet = listOf(direction.action, direction.street)
            .filter { it.isNotBlank() }
            .joinToString(": ")

        // Truncate street name to 40 characters
        val text = displayStreet.take(40)

        // Return builder matching user specification
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_navigation)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(false)             // MUST be false so wearable companions forward it
            .setOnlyAlertOnce(!alert)      // Distance updates refresh the text without buzzing
            .setCategory(NotificationCompat.CATEGORY_MESSAGE) // CATEGORY_MESSAGE is highly prioritized by smartwatch links
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
    }

    /**
     * Posts a navigation notification, silently when [alert] is false. Also updates the in-app state flow for UI monitoring.
     */
    fun post(context: Context, direction: NavDirection, alert: Boolean = true) {
        _currentDirection.value = direction
        val notificationManager = getNotificationManager(context)
        val notification = buildNotification(context, direction, alert)
        notificationManager.notify(ALERT_NOTIFICATION_ID, notification)
    }

    /**
     * Cancels the active persistent navigation notification and clears UI state.
     */
    fun cancel(context: Context) {
        _currentDirection.value = null
        getNotificationManager(context).cancel(ALERT_NOTIFICATION_ID)
    }
}
