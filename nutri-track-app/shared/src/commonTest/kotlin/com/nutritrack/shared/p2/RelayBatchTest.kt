package com.nutritrack.shared.p2

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The outbox sends in requests the server accepts (6 MiB, P2-DESIGN.md §3.2). */
class RelayBatchTest {
    @Test
    fun aSendStaysBelowTheServersRequestLimit() {
        val big = com.nutritrack.shared.p2.envelope.Envelopes.MAX_WIRE
        val batch = com.nutritrack.shared.p2.relay.RelayApi.fitting(List(50) { big }) { it }
        assertEquals(com.nutritrack.shared.p2.relay.RelayApi.MAX_SEND_BYTES / big, batch.size)
        // base64 (4/3) plus JSON overhead stays under 6 MiB.
        assertTrue(batch.sum() * 4 / 3 + 50 * 100 < 6 * 1024 * 1024)
        assertEquals(1, com.nutritrack.shared.p2.relay.RelayApi.fitting(listOf(10_000_000)) { it }.size)
        assertEquals(50, com.nutritrack.shared.p2.relay.RelayApi.fitting(List(50) { 1064 }) { it }.size)
    }
}
