package com.nutritrack.shared.diary

import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.UserProfile
import com.nutritrack.shared.support.testCore
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileRepositoryTest {
    private val profiles = testCore(zone = TimeZone.of("America/Chicago")).profiles

    @Test
    fun defaultsFollowTheDevice() {
        val p = profiles.get()
        assertEquals(TimeZone.of("America/Chicago"), p.zone)
        assertEquals(DisplayUnit.G, p.displayUnit)
        assertNull(p.lang)
        assertEquals(UserProfile.FULL, p.trackingMode)
    }

    @Test
    fun settingsAreKept() {
        profiles.setDisplayUnit(DisplayUnit.OZ)
        profiles.setLanguage("ru")
        profiles.setTrackingMode(UserProfile.LITE)
        profiles.setZone("Europe/Moscow")
        val p = profiles.get()
        assertEquals(DisplayUnit.OZ, p.displayUnit)
        assertEquals("ru", p.language("en"))
        assertTrue(p.lite)
        assertEquals(TimeZone.of("Europe/Moscow"), p.zone)
        profiles.setZone(null)
        assertEquals(TimeZone.of("America/Chicago"), profiles.get().zone)
        assertEquals(DisplayUnit.OZ, profiles.get().displayUnit)
        assertFailsWith<IllegalArgumentException> { profiles.setZone("Mars/Olympus") }
        assertFailsWith<IllegalArgumentException> { profiles.setLanguage("de") }
    }
}
