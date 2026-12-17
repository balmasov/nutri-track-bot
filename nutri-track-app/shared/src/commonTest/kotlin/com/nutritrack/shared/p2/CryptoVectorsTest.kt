package com.nutritrack.shared.p2

import com.nutritrack.shared.p2.envelope.EnvelopeException
import com.nutritrack.shared.p2.envelope.Envelopes
import com.nutritrack.shared.p2.envelope.InvitePayload
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.envelope.Plain
import com.nutritrack.shared.p2.identity.KeyDerivation
import com.nutritrack.shared.p2.identity.PublicKeys
import com.nutritrack.shared.p2.invite.InviteToken
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Test vectors of the key schedule, the envelope and the invite (P2-DESIGN.md §2). The expected values were computed
 * once with this code and libsodium and are frozen here: a change of a context string, of the encoding or of the
 * library's behaviour changes every key and every device id, and must fail here first.
 */
class CryptoVectorsTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private val seedA = ByteArray(16) { it.toByte() }
    private val seedB = ByteArray(16) { (0xf0 + it).toByte() }

    @Test
    fun keysAndDeviceIdFromAFixedSeed() = runTest {
        Sodium.ready()
        val keys = KeyDerivation.fromSeed(seedA)
        assertEquals(SIGN_PK_A, hex(keys.signPublic))
        assertEquals(BOX_PK_A, hex(keys.boxPublic))
        assertEquals(DEVICE_ID_A, keys.deviceId)
        assertTrue(KeyDerivation.isDeviceId(keys.deviceId))
        assertEquals(26, keys.deviceId.length)
        // The same seed always gives the same keys; another seed others.
        assertContentEquals(keys.signPublic, KeyDerivation.fromSeed(seedA.copyOf()).signPublic)
        assertNotEquals(keys.deviceId, KeyDerivation.fromSeed(seedB).deviceId)
        // The phrase of the seed gives the seed back.
        assertEquals("abandon amount liar amount expire adjust cage candy arch gather drum buyer", keys.phrase.joinToString(" "))
    }

    @Test
    fun anEnvelopeWithAFixedNonce() = runTest {
        Sodium.ready()
        val a = KeyDerivation.fromSeed(seedA)
        val b = KeyDerivation.fromSeed(seedB)
        val plain = Plain(type = MessageType.PLAN_RECEIVED, from = a.deviceId, to = b.deviceId, id = "00000000-0000-4000-8000-000000000000",
            sent = 1_765_900_000_000, body = buildJsonObject { put("planId", JsonPrimitive("p")); put("version", JsonPrimitive(1)) })
        val wire = Envelopes.seal(plain, a, b.public, nonce = ByteArray(24) { 7 })
        // Ed25519 is deterministic and the nonce is fixed, so the whole envelope is.
        assertEquals(ENVELOPE_SHA256, hex(Sodium.sha256(wire)))
        assertEquals(1024 + 40, wire.size)
        assertEquals(plain, Envelopes.open(wire, a.deviceId, a.public, b))
    }

    @Test
    fun envelopesAreRefusedWhenAnythingIsOff() = runTest {
        Sodium.ready()
        val a = KeyDerivation.fromSeed(seedA)
        val b = KeyDerivation.fromSeed(seedB)
        val c = KeyDerivation.fromSeed(ByteArray(16) { 0x33 })
        val plain = Plain(type = "x", from = a.deviceId, to = b.deviceId, id = randomUuid(), sent = 1, body = buildJsonObject {})
        val wire = Envelopes.seal(plain, a, b.public)
        // Sizes are always 1 KiB steps plus nonce and MAC.
        assertEquals(40, wire.size % 1024)
        // Not for c.
        assertFailsWith<EnvelopeException> { Envelopes.open(wire, a.deviceId, a.public, c) }
        // Reported as coming from c, with c's keys: cannot open.
        assertFailsWith<EnvelopeException> { Envelopes.open(wire, c.deviceId, c.public, b) }
        // Keys that are not the reported device id.
        assertFailsWith<EnvelopeException> { Envelopes.open(wire, a.deviceId, c.public, b) }
        // A flipped bit.
        val broken = wire.copyOf().also { it[100] = (it[100].toInt() xor 1).toByte() }
        assertFailsWith<EnvelopeException> { Envelopes.open(broken, a.deviceId, a.public, b) }
        // A message a signed for b, boxed by c to b (a forwarded message) fails the `from` check.
        val forwarded = Plain(type = "x", from = a.deviceId, to = b.deviceId, id = randomUuid(), sent = 1, body = buildJsonObject {})
        assertFailsWith<IllegalArgumentException> { Envelopes.seal(forwarded, c, b.public) }
    }

    @Test
    fun largeMessagesAreRefusedBeforeSealing() = runTest {
        Sodium.ready()
        val a = KeyDerivation.fromSeed(seedA)
        val b = KeyDerivation.fromSeed(seedB)
        val big = buildJsonObject { put("x", JsonPrimitive("y".repeat(Envelopes.MAX_WIRE))) }
        assertFailsWith<EnvelopeException> {
            Envelopes.seal(Plain(type = "x", from = a.deviceId, to = b.deviceId, id = "i", sent = 1, body = big), a, b.public)
        }
        assertTrue(Envelopes.wireSize(Envelopes.MAX_PADDED - 65) <= Envelopes.MAX_WIRE)
        assertTrue(Envelopes.wireSize(Envelopes.MAX_PADDED) > Envelopes.MAX_WIRE)
    }

    @Test
    fun anInviteFromAFixedToken() = runTest {
        Sodium.ready()
        val token = InviteToken.fromText("AAAQEAYEAUDAOCAJBIFQYDIOB4")!!
        assertEquals("AAAQEAYEAUDAOCAJBIFQYDIOB4", token.text)
        assertEquals("nutritrack://invite/AAAQEAYEAUDAOCAJBIFQYDIOB4", token.link)
        assertEquals(INVITE_ID, token.inviteId)
        val coach = KeyDerivation.fromSeed(seedA)
        val payload = InvitePayload(coach = coach.deviceId, signKey = B64.encode(coach.signPublic), boxKey = B64.encode(coach.boxPublic),
            name = "Мария", created = 1)
        val sealed = token.sealPayload(payload, nonce = ByteArray(24) { 1 })
        assertEquals(payload, token.openPayload(sealed))
        // Another token cannot open it.
        assertNull(InviteToken.random().openPayload(sealed))
        val student = KeyDerivation.fromSeed(seedB).public
        assertEquals(PROOF, token.proof(student))
        assertNotEquals(token.proof(student), InviteToken.random().proof(student))
        assertNotEquals(token.proof(student), token.proof(PublicKeys(student.signKey, coach.boxPublic)))
    }

    @Test
    fun linksAreParsed() = runTest {
        Sodium.ready()
        val t = "AAAQEAYEAUDAOCAJBIFQYDIOB4"
        assertEquals(t, InviteToken.fromLink("nutritrack://invite/$t")?.text)
        assertEquals(t, InviteToken.fromLink("NUTRITRACK://invite/${t.lowercase()}/")?.text)
        assertEquals(t, InviteToken.fromLink("https://nutritrack.example/invite#$t")?.text)
        assertNull(InviteToken.fromLink("https://nutritrack.example/invite?$t"))
        assertNull(InviteToken.fromLink("nutritrack://invite/ABC"))
        assertNull(InviteToken.fromLink("nutritrack://invite/${t.dropLast(1)}1"))
        assertNull(InviteToken.fromLink("0012345678905"))
    }

    @Test
    fun base32AndUuids() = runTest {
        Sodium.ready()
        assertEquals("MZXW6YTBOI", B32.encode("foobar".encodeToByteArray()))
        assertContentEquals("foobar".encodeToByteArray(), B32.decode("mzxw6ytboi"))
        assertNull(B32.decode("MZXW6YTB0I"))
        val uuid = randomUuid()
        assertTrue(Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$").matches(uuid), uuid)
    }

    private companion object {
        const val SIGN_PK_A = "6c7dfb57a48d9082a7935cc2a2d2a9b343f86a44463afba5eab8a4bffb20d607"
        const val BOX_PK_A = "0df5a1d9309674f304b1644a28c8ef849ada5b50782df7b964bf8d05ca9b3829"
        const val DEVICE_ID_A = "M52F6Z3J4VWDPSHWCU6BPT6J5I"
        const val ENVELOPE_SHA256 = "b686e5057afe408f564535000473a55c42751f22dd81ddfc25f11f25e32006ed"
        const val INVITE_ID = "vkXLJgW_Nr695oSEGijw_UPGmFCj3OX-26aZKO46iZE"
        const val PROOF = "02CFEJI9mkJ0C9COOYll0Za1x9m2WPMq2PbkhpzCOSw"
    }
}
