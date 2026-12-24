package com.nutritrack.shared.contract

import com.nutritrack.shared.p2.B64
import com.nutritrack.shared.packs.PackSignature
import com.nutritrack.shared.packs.PackSigningKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * The keys the app pins are the keys the server may sign with: `signing-keys.txt` of the server has the one copy,
 * and the server refuses to sign with a key that is not in it. A rotation that changes one place and not the other
 * fails here (and a phone would refuse every pack).
 *
 * Skipped when the server part is not in the checkout (see [ServerFiles]).
 */
class PackSigningKeysTest {
    private fun serverKeys(): Map<String, String> = ServerFiles.signingKeys().readLines()
        .map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
        .associate { line -> line.split(Regex("\\s+")).let { it[0] to it[1] } }

    @Test
    fun theAppPinsTheKeysOfTheServersFile() {
        assertEquals(mapOf("current" to PackSigningKeys.CURRENT, "next" to PackSigningKeys.NEXT), serverKeys())
        assertEquals(listOf(PackSigningKeys.CURRENT, PackSigningKeys.NEXT), PackSigningKeys.PINNED)
    }

    @Test
    fun theyAreTwoEd25519PublicKeys() {
        for (key in PackSigningKeys.PINNED) assertEquals(32, B64.decode(key).size, key)
        assertNotEquals(PackSigningKeys.CURRENT, PackSigningKeys.NEXT)
        PackSignature() // takes them
    }
}
