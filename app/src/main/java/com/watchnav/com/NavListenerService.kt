package com.watchnav.com

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class NavListenerService : NotificationListenerService() {

    companion object {
        private const val TAG = "NavListenerService"
        private const val WAZE_PACKAGE = "com.waze"
        private val MAPS_PACKAGES = setOf("com.google.android.apps.maps", WAZE_PACKAGE)

        private val _isServiceConnected = MutableStateFlow(false)
        val isServiceConnected = _isServiceConnected.asStateFlow()

        /** Asks the system to bind the listener again after it was dropped. */
        fun requestReconnect(context: Context) {
            try {
                requestRebind(ComponentName(context, NavListenerService::class.java))
            } catch (e: SecurityException) {
                Log.w(TAG, "Rebind denied: ${e.message}")
            }
        }
    }

    // Key of the notification currently providing guidance; null when none is.
    private var activeKey: String? = null

    private var lastDirection: NavDirection? = null
    private val turnAlerts = TurnAlerts()

    private var scope: CoroutineScope? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isServiceConnected.value = true

        BridgeState.isEnabledNow(this) // load the persisted value before observing it

        // Emits the current value first, so this also picks up a trip already in
        // progress on connect. After that it follows the master switch immediately,
        // instead of waiting for the next Maps notification.
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = newScope
        newScope.launch {
            BridgeState.isEnabled.collect { enabled ->
                if (enabled) recoverGuidance() else tearDownBridge()
            }
        }

        Log.d(TAG, "Notification listener connected.")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isServiceConnected.value = false
        scope?.cancel()
        scope = null
        if (activeKey != null) tearDownBridge()
        Log.d(TAG, "Notification listener disconnected.")
    }

    /** Clears the watch alert and forgets the current trip. */
    private fun tearDownBridge() {
        activeKey = null
        NavNotificationHelper.cancel(this)
        lastDirection = null
        turnAlerts.reset()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val packageName = sbn.packageName
        if (!MAPS_PACKAGES.contains(packageName)) return

        // Master switch off — ignore Maps entirely.
        if (!BridgeState.isEnabledNow(this)) {
            Log.d(TAG, "Bridge disabled by user — ignoring $packageName notification.")
            return
        }

        val direction = parse(sbn)
        if (direction != null) {
            publish(sbn.key, direction)
        } else if (sbn.key == activeKey) {
            // Guidance ended or the trip arrived; another notification may still have it.
            recoverGuidance(excludedKey = sbn.key)
        }
    }

    private fun parse(sbn: StatusBarNotification): NavDirection? {
        val notification = sbn.notification
        val isNavigation = notification.category == Notification.CATEGORY_NAVIGATION
        val isGroupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        if (isGroupSummary && !isNavigation) return null

        return try {
            val extras = notification.extras ?: return null
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty()
            NavParser.parse(
                fields = listOf(
                    Notification.EXTRA_TITLE,
                    Notification.EXTRA_TITLE_BIG,
                    Notification.EXTRA_TEXT,
                    Notification.EXTRA_BIG_TEXT
                ).map { extras.getCharSequence(it)?.toString() } + lines.map { it?.toString() },
                isNavigation = isNavigation,
                // Waze was never required to be ongoing here, so keep accepting it.
                isLive = sbn.isOngoing || sbn.packageName == WAZE_PACKAGE
            )
        } catch (e: RuntimeException) {
            // Extras come from another app and can fail to unparcel.
            Log.w(TAG, "Unreadable notification from ${sbn.packageName}: ${e.message}")
            null
        }
    }

    /** Uses the newest guidance still on screen, or clears the watch if ours is gone. */
    private fun recoverGuidance(excludedKey: String? = null) {
        val notifications = try {
            activeNotifications.orEmpty()
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot read active notifications: ${e.message}")
            emptyArray()
        }
        val found = notifications
            .filter { it.packageName in MAPS_PACKAGES && it.key != excludedKey }
            .sortedByDescending { it.postTime }
            .firstNotNullOfOrNull { sbn -> parse(sbn)?.let { sbn.key to it } }

        if (found != null) publish(found.first, found.second)
        else if (activeKey != null) tearDownBridge()
    }

    private fun publish(key: String, direction: NavDirection) {
        activeKey = key

        if (direction == lastDirection) return
        lastDirection = direction

        val alert = turnAlerts.shouldAlert(direction)
        // Directions reveal where the user is going, so keep them out of release logs.
        if (BuildConfig.DEBUG) Log.d(TAG, "Parsed (alert=$alert): $direction")
        NavNotificationHelper.post(this, direction, alert)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn == null) return

        if (sbn.key == activeKey) {
            Log.d(TAG, "Navigation notification removed for ${sbn.packageName}.")
            recoverGuidance(excludedKey = sbn.key)
        }
    }
}
