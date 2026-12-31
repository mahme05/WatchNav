package com.watchnav.com

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdaterTest {

    private val sha = "a".repeat(64)
    private val base = "https://github.com/mahme05/WatchNav/releases/download"

    private fun json(version: String, sha256: String = sha) = """{"version":"$version","sha256":"$sha256"}"""

    @Test fun offersANewerRelease() = assertEquals(
        Release("1.0.13", "$base/v1.0.13/WatchNav-1.0.13.apk", sha),
        AppUpdater.parseNewer(json("1.0.13"), "1.0.12")
    )

    @Test fun comparesNumbersNotText() {
        assertEquals("1.0.100", AppUpdater.parseNewer(json("1.0.100"), "1.0.99")?.version)
        assertEquals("1.1", AppUpdater.parseNewer(json("1.1"), "1.0.99")?.version)
    }

    @Test fun ignoresSameAndOlderReleases() {
        assertNull(AppUpdater.parseNewer(json("1.0.12"), "1.0.12"))
        assertNull(AppUpdater.parseNewer(json("1.0.9"), "1.0.12"))
    }

    @Test fun rejectsMalformedFiles() {
        assertThrows(IllegalArgumentException::class.java) { AppUpdater.parseNewer(json("1.0.13", sha256 = ""), "1.0.12") }
        assertThrows(IllegalArgumentException::class.java) { AppUpdater.parseNewer(json("9.9/../../evil"), "1.0.12") }
    }
}
