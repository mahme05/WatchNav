package com.watchnav.com

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TurnAlertsTest {

    private val alerts = TurnAlerts()
    private fun alert(instruction: String, distance: String) =
        alerts.shouldAlert(NavDirection(instruction, distance, ""))

    @Test fun buzzesOnAnnouncementAndOnceWhenNear() = assertEquals(
        listOf(true, false, false, true, false, false),
        listOf("1.2 km", "800 m", "250 m", "200 m", "210 m", "50 m").map { alert("Turn left", it) }
    )

    @Test fun turnAnnouncedCloseBuzzesOnce() =
        assertEquals(listOf(true, false), listOf("150 m", "50 m").map { alert("Turn left", it) })

    @Test fun identicalTextForTheNextTurnStillBuzzes() =
        assertEquals(listOf(true, true), listOf("20 m", "600 m").map { alert("Turn left", it) })

    @Test fun newInstructionBuzzes() {
        alert("Turn left", "20 m")
        assertEquals(true, alert("Turn right", "20 m"))
    }

    @Test fun missingDistanceDoesNotRepeat() =
        assertEquals(listOf(true, false, false), listOf("500 m", "", "480 m").map { alert("Turn left", it) })

    @Test fun convertsUnits() {
        assertEquals(1500.0, TurnAlerts.metres("1,5 km")!!, 0.1)
        assertEquals(304.8, TurnAlerts.metres("1,000 ft")!!, 0.1)
        assertEquals(804.7, TurnAlerts.metres("0.5 mi")!!, 0.1)
        assertNull(TurnAlerts.metres(""))
    }
}
