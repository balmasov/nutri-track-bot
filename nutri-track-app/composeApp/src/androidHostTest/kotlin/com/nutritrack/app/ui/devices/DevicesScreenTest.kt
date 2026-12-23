package com.nutritrack.app.ui.devices

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.nutritrack.app.core.DeviceSync
import com.nutritrack.app.core.P2Status
import com.nutritrack.app.ui.more.MoreRowsState
import com.nutritrack.app.ui.more.MoreScreen
import com.nutritrack.app.ui.privacy.PrivacyScreen
import com.nutritrack.app.ui.privacy.PrivacyState
import com.nutritrack.app.ui.privacy.privacyRowState
import com.nutritrack.app.ui.theme.NutriTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

/** "Devices and sync" (UX 6.5): the two ways to start, the list, the notes and what each button does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DevicesScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val done = mutableListOf<String>()

    private fun show(state: DevicesState) = compose.setContent {
        NutriTheme {
            DevicesScreen(
                state, onBack = {}, onShowCode = { done += "code" }, onLink = { done += "link" },
                onRename = { id, name -> done += "rename $id $name" }, onRemove = { done += "remove ${it.id}" },
                onStop = { done += "stop" }, onDismissRemoved = { done += "removed read" }, onDismissLost = { done += "lost read" },
                onFoodDatabases = { done += "food" }, onCoach = { done += "coach" },
            )
        }
    }

    private fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    @Test
    fun offItOffersOneWayForEachPhone() {
        show(DevicesState())
        click("Show a code on this phone")
        click("Link a phone")
        assertEquals(listOf("code", "link"), done)
        compose.onNodeWithText("Stop syncing this phone").assertDoesNotExist()
    }

    @Test
    fun theListShowsEachPhoneAndItsState() {
        show(DevicesState(SAMPLE_DEVICES, ownName = "Phone"))
        compose.onNodeWithText("Called “Phone” on your other phones").assertExists()
        compose.onNodeWithText("Linked on Dec 5", substring = true).assertExists()
        compose.onNodeWithText("Last update received: Dec 22, 2:05 PM", substring = true).assertExists()
        compose.onNodeWithText("No longer reachable", substring = true).assertExists()
        compose.onNodeWithText("Show a code on this phone").assertDoesNotExist()
        click("Link another phone")
        assertEquals(listOf("link"), done)
    }

    @Test
    fun removingAsksFirstAndSaysThatThePhoneKeepsWhatItHas() {
        show(DevicesState(SAMPLE_DEVICES))
        compose.onNodeWithContentDescription("Remove Tablet").performScrollTo().performClick()
        compose.onNodeWithText("Remove “Tablet”?").assertExists()
        compose.onNodeWithText("What is already on it stays there", substring = true).assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList(), done)
        compose.onNodeWithContentDescription("Remove Tablet").performScrollTo().performClick()
        compose.onNode(hasText("Remove") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf("remove 1"), done)
    }

    @Test
    fun aPhoneIsRenamedButNeverToNothing() {
        show(DevicesState(SAMPLE_DEVICES))
        compose.onNodeWithContentDescription("Rename Tablet").performScrollTo().performClick()
        compose.onNodeWithText("Name").performTextReplacement("  ")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Name").performTextReplacement(" Big tablet ")
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf("rename 1 Big tablet"), done)
    }

    @Test
    fun stoppingAsksFirst() {
        show(DevicesState(SAMPLE_DEVICES))
        click("Stop syncing this phone")
        compose.onNodeWithText("This phone’s ID and waiting messages are deleted", substring = true).assertExists()
        compose.onNodeWithText("Stop").performClick()
        assertEquals(listOf("stop"), done)
    }

    @Test
    fun withCoachFeaturesStoppingSaysThatTheyGoOn() {
        show(DevicesState(SAMPLE_DEVICES, coaching = true))
        click("Stop syncing this phone")
        compose.onNodeWithText("The connection with your coach or students goes on", substring = true).assertExists()
    }

    @Test
    fun aRemovedPhoneSaysSoUntilItIsRead() {
        show(DevicesState(removedOn = "Dec 22"))
        compose.onNodeWithText("This phone was removed from your devices").assertExists()
        compose.onNodeWithText("Since Dec 22 it no longer syncs", substring = true).assertExists()
        click("Got it")
        assertEquals(listOf("removed read"), done)
        // It can be linked again.
        compose.onNodeWithText("Show a code on this phone").assertIsEnabled()
    }

    @Test
    fun afterARestoreItAsksToLinkAgain() {
        show(DevicesState(linkLost = true))
        compose.onNodeWithText("nothing is doubled", substring = true).assertExists()
        click("Got it")
        assertEquals(listOf("lost read"), done)
    }

    @Test
    fun offlineOnlyBlocksLinkingAndShowsTheWayOut() {
        show(DevicesState(offlineOnly = true))
        compose.onNodeWithText("Offline-only mode is on: nothing is synced", substring = true).assertExists()
        compose.onNodeWithText("Show a code on this phone").assertIsNotEnabled()
        compose.onNodeWithText("Link a phone").assertIsNotEnabled()
    }

    @Test
    fun aProblemOfTheCoachIdentityLeadsThere() {
        show(DevicesState(problem = DeviceSync.Problem.MOVED))
        compose.onNodeWithText("Phones can’t be linked right now").assertExists()
        compose.onNodeWithText("Link a phone").assertIsNotEnabled()
        click("Coach and sharing")
        assertEquals(listOf("coach"), done)
    }

    @Test
    fun aProblemOfTheSyncItselfSaysWhatHelps() {
        show(DevicesState(SAMPLE_DEVICES, problem = DeviceSync.Problem.KEYS))
        compose.onNodeWithText("Sync is paused").assertExists()
        compose.onNodeWithText("The keys of this phone can’t be read right now", substring = true).assertExists()
        compose.onNodeWithText("Coach and sharing").assertDoesNotExist()
        compose.onNodeWithText("Stop syncing this phone").assertIsEnabled()
    }

    @Test
    fun withFivePhonesNoMoreCanBeLinked() {
        show(DevicesState(SAMPLE_DEVICES, canAdd = false))
        compose.onNodeWithText("Link another phone").assertDoesNotExist()
        compose.onNodeWithText("You can have up to 5 phones together.").assertExists()
    }

    @Test
    fun theServerIsExplainedBeforeAnythingIsTurnedOn() {
        compose.setContent { NutriTheme { TurnOnSyncScreen(onTurnOn = { done += "on" }, onNotNow = { done += "not now" }) } }
        compose.onNodeWithText("Until you turn it on, nothing is sent for it.", substring = true).assertExists()
        compose.onNodeWithText("when two phones use the same keys", substring = true).assertExists()
        compose.onNodeWithText("the names of your phones", substring = true).assertExists()
        click("Not now")
        click("Turn on")
        assertEquals(listOf("not now", "on"), done)
    }

    @Test
    fun moreAndPrivacyShowTheRealState() {
        val off = P2Status.NONE.copy(hasServer = true)
        compose.setContent {
            NutriTheme {
                Column {
                    for ((name, status) in listOf(
                        "off" to off,
                        "removed" to off.copy(sync = DeviceSync(removedAt = 1)),
                        "lost" to off.copy(sync = DeviceSync(linkLost = true)),
                        // Paused by the coach identity while nothing is linked: that is not the sync's problem.
                        "not linked" to off.copy(sync = DeviceSync(problem = DeviceSync.Problem.MOVED)),
                    )) {
                        Text("$name: ${devicesRow(status).text}")
                        Text("privacy $name: ${privacySyncState(status)}")
                    }
                    Text("only sync: " + privacyRowState(sendsToServer = true, sync = true))
                    Text("both: " + privacyRowState(sendsToServer = true, relay = true, sync = true))
                }
            }
        }
        compose.onNodeWithText("off: Off").assertExists()
        compose.onNodeWithText("privacy off: Off").assertExists()
        compose.onNodeWithText("removed: This phone was removed from your devices").assertExists()
        compose.onNodeWithText("lost: Link your phones again").assertExists()
        compose.onNodeWithText("not linked: Off").assertExists()
        compose.onNodeWithText("only sync: Food search and encrypted messages between your phones: the NutriTrack server only").assertExists()
        compose.onNodeWithText("both: Food search and encrypted messages: the NutriTrack server only").assertExists()
    }

    @Test
    fun theMoreRowOpensTheScreen() {
        compose.setContent {
            NutriTheme {
                MoreScreen(
                    MoreRowsState(null, "", false, "", "0.1", devices = DevicesRow("Linked phones: 2", false)),
                    onGoals = {}, onBackup = {}, onFoodDatabases = {}, onAbout = {},
                    onDevices = { done += "devices" },
                )
            }
        }
        compose.onNodeWithText("Linked phones: 2").assertExists()
        click("Devices and sync")
        assertEquals(listOf("devices"), done)
    }

    @Test
    fun privacySaysThatMessagesGoBetweenThePhones() {
        compose.setContent {
            NutriTheme {
                PrivacyScreen(
                    PrivacyState(
                        sendsToServer = true, hasServer = true, backupState = "", requests = emptyList(),
                        sync = "On: encrypted messages between your phones pass through our server", phonesLinked = true,
                    ),
                    onBack = {}, onFoodDatabases = {}, onBackup = {}, onClearLog = {}, onDevices = { done += "devices" },
                )
            }
        }
        compose.onNodeWithText("and the encrypted messages between your own phones go to the NutriTrack server", substring = true).assertExists()
        compose.onNodeWithText("Your diary is on your linked phones", substring = true).assertExists()
        click("Sync between my devices")
        assertEquals(listOf("devices"), done)
    }
}
