package com.watchnav.com

import android.app.Notification
import android.os.Looper
import android.os.Process
import android.service.notification.StatusBarNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavListenerServiceTest {

    private val service = Robolectric.setupService(NavListenerService::class.java)
    private val shown get() = NavNotificationHelper.currentDirection.value?.instruction

    @Before fun reset() {
        BridgeState.setEnabled(service, true)
        NavNotificationHelper.cancel(service)
    }

    private fun maps(id: Int, title: String, category: String? = Notification.CATEGORY_NAVIGATION): StatusBarNotification {
        val notification = Notification.Builder(service, "c").setContentTitle(title).setCategory(category).build()
        @Suppress("DEPRECATION")
        return StatusBarNotification(
            "com.google.android.apps.maps", "com.google.android.apps.maps", id, null,
            1, 1, 0, notification, Process.myUserHandle(), id.toLong()
        )
    }

    private fun connect() {
        service.onListenerConnected()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun picksUpTripAlreadyInProgress() {
        shadowOf(service).addActiveNotification(maps(1, "Turn left"))
        connect()
        assertEquals("Turn left", shown)
    }

    @Test fun masterSwitchClearsAndResumes() {
        shadowOf(service).addActiveNotification(maps(1, "Turn left"))
        connect()
        BridgeState.setEnabled(service, false)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(shown)
        BridgeState.setEnabled(service, true)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Turn left", shown)
    }

    @Test fun onlyTheActiveNotificationClearsGuidance() {
        connect()
        service.onNotificationPosted(maps(1, "Turn left"))
        service.onNotificationRemoved(maps(2, "Rate your visit", category = null))
        assertEquals("Turn left", shown)
        service.onNotificationRemoved(maps(1, "Turn left"))
        assertNull(shown)
    }

    @Test fun arrivalClearsGuidance() {
        connect()
        service.onNotificationPosted(maps(1, "Turn left"))
        service.onNotificationPosted(maps(1, "You have arrived"))
        assertNull(shown)
    }
}
