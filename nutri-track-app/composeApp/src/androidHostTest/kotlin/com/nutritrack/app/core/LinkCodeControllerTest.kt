package com.nutritrack.app.core

import com.nutritrack.shared.p2.P2Devices
import com.nutritrack.shared.p2.RelayProblem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/** The code of a new phone lives from opening its screen until it is left, and nothing stays behind (P2-DESIGN.md §7.2). */
class LinkCodeControllerTest {
    private class Phone : NewPhoneLink {
        var made = 0
        var hidden = 0
        var left = 0
        var reached = true
        var linked: String? = null
        var answer: () -> P2Devices.Code = { P2Devices.Code.Ready("code $made", expiresAt = 1000) }
        var gate: CompletableDeferred<Unit>? = null

        /** What happens while a poll runs. */
        var whilePolling: () -> Unit = {}

        override suspend fun showCode(): P2Devices.Code {
            made++
            gate?.await()
            return answer()
        }

        override suspend fun poll(): Boolean = reached.also { whilePolling() }
        override suspend fun linkedWith() = linked
        override fun hideCode() { hidden++ }
        override suspend fun leave() { left++ }
    }

    private val phone = Phone()
    private var now = 0L
    private var changes = 0
    private val controller = LinkCodeController(phone, CoroutineScope(Dispatchers.Unconfined), { now }) { changes++ }
    private val state get() = controller.state.value

    @Test
    fun aRotationKeepsTheCodeAndLeavingEndsIt() {
        controller.open()
        assertEquals(LinkCodeUi.Ready("code 1", 1000), state)
        controller.open()
        assertEquals(1, phone.made)

        controller.close()
        assertEquals(1, phone.left)
        assertEquals(LinkCodeUi.Making, state)
        controller.close()
        assertEquals(1, phone.left)

        controller.open()
        assertEquals(LinkCodeUi.Ready("code 2", 1000), state)
    }

    @Test
    fun aCodeThatIsReadyAfterTheScreenWasLeftIsNotShown() {
        phone.gate = CompletableDeferred()
        controller.open()
        assertEquals(LinkCodeUi.Making, state)
        controller.close()
        phone.gate!!.complete(Unit)
        assertEquals(LinkCodeUi.Making, state)
        assertEquals(1, phone.left)
    }

    @Test
    fun theOtherPhoneIsFoundByAPollAndNamed() = runBlocking {
        controller.open()
        controller.poll()
        assertEquals(LinkCodeUi.Ready("code 1", 1000), state)
        phone.whilePolling = { phone.linked = "Phone" }
        controller.poll()
        assertEquals(LinkCodeUi.Linked("Phone"), state)
        assertEquals(1, changes)
    }

    /** The last answer counts: a phone that scanned in the last second is linked, not told that the code expired. */
    @Test
    fun afterFiveMinutesTheCodeExpiresUnlessItWasJustUsed() = runBlocking {
        controller.open()
        now = 1000
        controller.poll()
        assertEquals(LinkCodeUi.Expired, state)
        assertEquals(1, phone.hidden)

        now = 0
        controller.newCode()
        assertEquals(LinkCodeUi.Ready("code 2", 1000), state)
        now = 1000
        phone.whilePolling = { phone.linked = "Phone" }
        controller.poll()
        assertEquals(LinkCodeUi.Linked("Phone"), state)
    }

    @Test
    fun aLostConnectionIsSaidAndGoesAway() = runBlocking {
        controller.open()
        phone.reached = false
        controller.poll()
        assertEquals(LinkCodeUi.Ready("code 1", 1000, connected = false), state)
        phone.reached = true
        controller.poll()
        assertEquals(LinkCodeUi.Ready("code 1", 1000), state)
    }

    @Test
    fun aPollThatEndsAfterTheScreenWasLeftChangesNothing() = runBlocking {
        controller.open()
        phone.whilePolling = { controller.close() }
        controller.poll()
        assertEquals(LinkCodeUi.Making, state)
        assertEquals(0, phone.hidden)
    }

    @Test
    fun everyReasonForNoCodeReachesTheScreen() {
        phone.answer = { P2Devices.Code.Failed(RelayProblem.OFFLINE_ONLY) }
        controller.open()
        assertEquals(LinkCodeUi.Failed(RelayProblem.OFFLINE_ONLY), state)
        // The phone could not store the keys.
        phone.answer = { error("keystore") }
        controller.newCode()
        assertEquals(LinkCodeUi.Failed(RelayProblem.REFUSED), state)
    }
}
