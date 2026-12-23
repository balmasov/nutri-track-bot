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

    @Test
    fun aLookupGoesToOpenFoodFactsOnlyOnlineAndWithTheSwitchOn() {
        fun state(online: Boolean, switch: Boolean?) = PrivacyState(sendsToServer = online, hasServer = true, backupState = "", requests = emptyList(), directLookup = switch)
        assertTrue(state(online = true, switch = true).directNow)
        assertFalse(state(online = true, switch = false).directNow)
        // Offline-only mode sends nothing anywhere, whatever the switch was left at.
        assertFalse(state(online = false, switch = true).directNow)
        // A build that never asks Open Food Facts has no switch.
        assertFalse(state(online = true, switch = null).directNow)
    }
}
