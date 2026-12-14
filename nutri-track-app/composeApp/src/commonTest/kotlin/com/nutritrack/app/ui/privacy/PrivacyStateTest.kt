package com.nutritrack.app.ui.privacy

import com.nutritrack.shared.app.FoodMode
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PrivacyStateTest {
    @Test
    fun onlyOnlineModeWithAServerSendsAnything() {
        assertTrue(PrivacyState.sendsToServer(FoodMode.ONLINE, hasServer = true))
        assertFalse(PrivacyState.sendsToServer(FoodMode.OFFLINE_ONLY, hasServer = true))
        assertFalse(PrivacyState.sendsToServer(FoodMode.ONLINE, hasServer = false))
    }
}
