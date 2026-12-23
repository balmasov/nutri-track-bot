package com.nutritrack.app.ui.coach

import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.privacy_coach_off
import com.nutritrack.app.resources.privacy_coach_on
import com.nutritrack.app.resources.privacy_coach_paused
import com.nutritrack.app.resources.privacy_coach_student
import kotlin.test.Test
import kotlin.test.assertEquals

class PrivacyCoachLineTest {
    @Test
    fun saysWhatPassesThroughTheServer() {
        assertEquals(Res.string.privacy_coach_off, privacyCoachLine(coaches = false, hasCoach = false, offlineOnly = false))
        assertEquals(Res.string.privacy_coach_on, privacyCoachLine(coaches = true, hasCoach = false, offlineOnly = false))
        assertEquals(Res.string.privacy_coach_on, privacyCoachLine(coaches = true, hasCoach = true, offlineOnly = false))
        assertEquals(Res.string.privacy_coach_student, privacyCoachLine(coaches = false, hasCoach = true, offlineOnly = false))
    }

    @Test
    fun nothingPassesInOfflineOnlyMode() {
        assertEquals(Res.string.privacy_coach_paused, privacyCoachLine(coaches = true, hasCoach = false, offlineOnly = true))
        assertEquals(Res.string.privacy_coach_paused, privacyCoachLine(coaches = false, hasCoach = true, offlineOnly = true))
        assertEquals(Res.string.privacy_coach_off, privacyCoachLine(coaches = false, hasCoach = false, offlineOnly = true))
    }
}
