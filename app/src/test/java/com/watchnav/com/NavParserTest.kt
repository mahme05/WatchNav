package com.watchnav.com

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NavParserTest {

    private fun nav(vararg fields: String?) =
        NavParser.parse(fields.toList(), isNavigation = true, isLive = true)

    private fun uncategorised(vararg fields: String?, live: Boolean = true) =
        NavParser.parse(fields.toList(), isNavigation = false, isLive = live)

    @Test fun distanceTitleKeepsTurnFromText() = assertEquals(
        NavDirection("Turn left onto Main Street", "200 m", "Main Street", "Left"),
        nav(" 200 m ", "Turn left onto Main Street")
    )

    @Test fun distancePrefixIsRemovedFromInstruction() = assertEquals(
        NavDirection("Turn right", "300 m", "Grand Ave", "Right"),
        nav("In 300 m, Turn right", "Grand Ave · 12 min · 5.4 km")
    )

    @Test fun distanceSuffixIsRemovedFromInstruction() = assertEquals(
        NavDirection("Turn slightly left", "1,5 km", "", "Slight Left"),
        nav("Turn slightly left in 1,5 km")
    )

    @Test fun readsExpandedTextWithoutCategory() = assertEquals(
        NavDirection("Turn right onto Main Street", "200 m", "Main Street", "Right"),
        uncategorised("200 m", "Main Street", "Turn right onto Main Street", "Arrival 9:15 AM")
    )

    @Test fun nonBreakingSpaceInDistance() =
        assertEquals("200 m", nav("200\u00A0m", "Main Street")?.distance)

    @Test fun tripTotalsAreNotTheTurnDistance() {
        assertEquals("", nav("Turn left", "12 min · 5.4 km · 10:32 ETA")?.distance)
        assertEquals("", nav("Turn left", "12 min")?.distance)
    }

    @Test fun streetNameDoesNotDecideTheTurn() {
        assertEquals("", nav("Continue onto Left Bank Rd")?.action)
        assertEquals("", nav("200 m", "Left Bank Rd")?.action)
        assertEquals("Right", nav("Turn right onto Left Bank Rd")?.action)
    }

    @Test fun nextStepPreviewIsNotTheCurrentStep() {
        val direction = nav("200 m", "Main Street", "Then turn right")
        assertEquals("Main Street", direction?.instruction)
        assertEquals("", direction?.action)
    }

    // Texts below were captured from Google Maps on a real phone.
    @Test fun startingPlaceholderIsNotADirection() = assertNull(nav("Starting navigation…"))

    @Test fun headTowardsKeepsTheStreet() = assertEquals(
        NavDirection("Head towards Street 303", "", "Street 303", ""),
        nav("Head towards Street 303")
    )

    @Test fun arrivalEndsGuidance() = assertNull(nav("You have arrived", "Home"))

    @Test fun rejectsUnrelatedNotifications() {
        assertNull(uncategorised("Your timeline", "See your visits"))
        assertNull(uncategorised("Turn on location"))
        assertNull(uncategorised("Your trip to work: 25 min"))
        assertNull(uncategorised("Turn left", "200 m", live = false))
        assertNull(nav(null, " "))
    }

    @Test fun acceptsLiveDistanceOnlyGuidance() =
        assertNotNull(uncategorised("300 m", "Main Street"))
}
