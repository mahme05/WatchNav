package com.watchnav.com

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.watchnav.com.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DashboardTest {

    @get:Rule val rule = createComposeRule()

    private val ok = SetupStatus(hasAccess = true, canPost = true, hasNavApp = true, hasNothingX = true)
    private val turn = NavDirection("Turn left", "200 m", "Main Street", "Left")
    private val clicks = mutableListOf<String>()

    private fun show(
        setup: SetupStatus = ok,
        isOn: Boolean = true,
        connected: Boolean = true,
        direction: NavDirection? = null,
        update: UpdateState = UpdateState.Idle
    ) = rule.setContent {
        MyApplicationTheme {
            DashboardContent(
                isOn, connected, setup, direction,
                onToggle = { clicks += "toggle $it" },
                onOpenAccess = { clicks += "access" },
                onAllowNotifications = { clicks += "notifications" },
                onReconnect = { clicks += "reconnect" },
                onSendTest = { clicks += "test" },
                onClearTest = { clicks += "clear" },
                update = update,
                onUpdate = { clicks += "update" }
            )
        }
    }

    private fun tap(label: String) = rule.onNodeWithText(label).performScrollTo().performClick()

    @Test fun mostBlockingProblemWins() {
        val none = SetupStatus(hasAccess = false, canPost = false, hasNavApp = false, hasNothingX = false)
        assertEquals(DashboardStatus.OFF, dashboardStatus(false, false, none, turn))
        assertEquals(DashboardStatus.BLOCKED, dashboardStatus(true, false, none, turn))
        assertEquals(DashboardStatus.NEEDS_ACCESS, dashboardStatus(true, false, none.copy(canPost = true), null))
        assertEquals(DashboardStatus.DISCONNECTED, dashboardStatus(true, false, ok, null))
        assertEquals(DashboardStatus.NO_NAV_APP, dashboardStatus(true, true, ok.copy(hasNavApp = false), null))
        assertEquals(DashboardStatus.READY, dashboardStatus(true, true, ok, null))
        assertEquals(DashboardStatus.LIVE, dashboardStatus(true, true, ok, turn))
    }

    @Test fun missingAccessOffersTheFix() {
        show(ok.copy(hasAccess = false))
        tap("Open notification access")
        assertEquals(listOf("access"), clicks)
    }

    @Test fun blockedNotificationsOfferTheFix() {
        show(ok.copy(canPost = false))
        tap("Allow notifications")
        assertEquals(listOf("notifications"), clicks)
    }

    @Test fun lostConnectionOffersReconnect() {
        show(connected = false)
        tap("Reconnect")
        assertEquals(listOf("reconnect"), clicks)
    }

    @Test fun offHidesTheTestAndCanBeTurnedOn() {
        show(isOn = false)
        rule.onNodeWithText("Send a test direction").assertDoesNotExist()
        rule.onNodeWithTag("bridge_switch").performClick()
        assertEquals(listOf("toggle true"), clicks)
    }

    @Test fun realDirectionCannotBeClearedAsATest() {
        show(direction = turn)
        rule.onNodeWithText("Turn left").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Clear test direction").assertDoesNotExist()
    }

    @Test fun testDirectionCanBeCleared() {
        show(direction = TEST_DIRECTION)
        tap("Clear test direction")
        assertEquals(listOf("clear"), clicks)
    }

    @Test fun availableUpdateCanBeInstalled() {
        show(update = UpdateState.Available(Release("1.0.13", "", "")))
        tap("Update")
        assertEquals(listOf("update"), clicks)
    }

    @Test fun downloadCannotBeStartedTwice() {
        show(update = UpdateState.Downloading(Release("1.0.13", "", ""), 40))
        rule.onNodeWithText("40%").assertExists()
        rule.onNodeWithText("Update").assertDoesNotExist()
    }

    @Test fun watchStepsExpand() {
        show()
        tap("Watch and battery settings")
        rule.onNodeWithText("In Nothing X", substring = true).assertExists()
    }
}
