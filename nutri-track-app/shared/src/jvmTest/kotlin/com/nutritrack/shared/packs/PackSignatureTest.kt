package com.nutritrack.shared.packs

import com.nutritrack.shared.net.PackEntry
import com.nutritrack.shared.net.SignedPackManifest
import kotlinx.coroutines.test.runTest
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

/**
 * The signature of a pack list: what the app accepts and, above all, what it refuses. A list is taken only when it
 * is signed with a pinned key, whatever host it came from.
 */
class PackSignatureTest {
    private val keys = TestPackKeys.server
    private val signature = PackSignature(listOf(keys.public))
    private val entry = PackEntry(
        name = "generic", version = "2026-12-13.1", builtAt = "2026-12-13T03:11:40Z", size = 1384231,
        uncompressedSize = 5124096, sha256 = "9f2b6c1d0e8a47f35b6c9d2e1f0a8b7c6d5e4f3a2b1c0d9e8f7a6b5c4d3e2f1a",
        rowCounts = mapOf("food" to 14312L), licence = "CC0-1.0", minAppSchemaVersion = 1,
    )
    private val signed = keys.sign(PackFixture.GENERATED_AT, listOf(entry))

    private val url = Base64.getUrlEncoder().withoutPadding()
    private fun bytes(text: String): ByteArray = Base64.getUrlDecoder().decode(text)

    private suspend fun refused(signed: SignedPackManifest, by: PackSignature = signature): PackFailure =
        assertFailsWith<PackException> { by.open(signed) }.reason

    @Test
    fun aListSignedWithAnAcceptedKeyIsRead() = runTest {
        val list = signature.open(signed)
        assertEquals(1, list.format)
        assertEquals(PackFixture.GENERATED_AT, list.generatedAt)
        // What was signed has no address: the same list is valid on our server and on the mirror.
        assertEquals(listOf(entry.copy(path = "")), list.packs)
    }

    @Test
    fun aListTheServerSignedWithTheRealKeyIsAcceptedByTheKeysOfTheApp() = runTest {
        // The server signs with the JDK, the app checks with libsodium, and the keys are the ones built into the app.
        val list = PackSignature().open(ServerSignedManifest.SIGNED)
        assertEquals(ServerSignedManifest.GENERATED_AT, list.generatedAt)
        val generic = assertNotNull(list.packs.find { it.name == "generic" })
        assertEquals(ServerSignedManifest.GENERIC_VERSION, generic.version)
        assertEquals(ServerSignedManifest.GENERIC_SHA256, generic.sha256)
        assertEquals(13653L, generic.rowCounts["food"])
        assertEquals(listOf("generic", "branded"), list.packs.map { it.name })
        // And with the key alone, without the one that waits for a rotation.
        assertEquals(list, PackSignature(listOf(PackSigningKeys.CURRENT)).open(ServerSignedManifest.SIGNED))
        // The key of a rotation has signed nothing yet.
        assertEquals(PackFailure.NOT_VERIFIED, refused(ServerSignedManifest.SIGNED, PackSignature(listOf(PackSigningKeys.NEXT))))
    }

    @Test
    fun theAppsOwnKeysRefuseAListOfAnyOtherKey() = runTest {
        assertEquals(PackFailure.NOT_VERIFIED, refused(signed, PackSignature()))
        assertEquals(PackFailure.NOT_VERIFIED, refused(TestPackKeys.stranger.sign(PackFixture.GENERATED_AT, listOf(entry))))
    }

    @Test
    fun eitherPinnedKeyIsAccepted() = runTest {
        val next = TestPackKeys.new()
        val both = PackSignature(listOf(keys.public, next.public))
        assertEquals(listOf(entry.copy(path = "")), both.open(signed).packs)
        assertEquals(listOf(entry.copy(path = "")), both.open(next.sign(PackFixture.GENERATED_AT, listOf(entry))).packs)
    }

    @Test
    fun aListThatWasChangedIsRefused() = runTest {
        val content = bytes(signed.manifest)
        // Every single byte of the list is covered: another checksum, another size, another version, one bit.
        val text = content.decodeToString()
        for (changed in listOf(
            text.replace(entry.sha256, "0".repeat(64)),
            text.replace("\"size\":1384231", "\"size\":1384232"),
            text.replace("2026-12-13.1", "2026-12-13.2"),
            text.replace("\"minAppSchemaVersion\":1", "\"minAppSchemaVersion\":0"),
            "$text ",
            text.dropLast(1),
            "",
        )) {
            assertEquals(PackFailure.NOT_VERIFIED, refused(signed.copy(manifest = url.encodeToString(changed.toByteArray()))), changed.take(60))
        }
        for (at in listOf(0, content.size / 2, content.size - 1)) {
            val flipped = content.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }
            assertEquals(PackFailure.NOT_VERIFIED, refused(signed.copy(manifest = url.encodeToString(flipped))), "byte $at")
        }
    }

    @Test
    fun aSignatureThatWasChangedIsRefused() = runTest {
        val bytes = bytes(signed.signature)
        assertEquals(64, bytes.size)
        for (at in listOf(0, 31, 32, 63)) {
            val flipped = bytes.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }
            assertEquals(PackFailure.NOT_VERIFIED, refused(signed.copy(signature = url.encodeToString(flipped))), "byte $at")
        }
        for (other in listOf(
            "", "AAAA", url.encodeToString(ByteArray(64)), url.encodeToString(bytes.copyOf(63)), url.encodeToString(bytes + 0),
            signed.signature + "=", // padded: not the form that is published
            // One character that is not in the alphabet. Always the first one: the keys are new at every run, and
            // a signature need not have any given letter to replace.
            "not base64url!", "*" + signed.signature.drop(1),
        )) {
            assertEquals(PackFailure.NOT_VERIFIED, refused(signed.copy(signature = other)), other.take(20))
        }
        assertEquals(PackFailure.NOT_VERIFIED, refused(signed.copy(manifest = "not base64url!")))
    }

    @Test
    fun aSignatureOfTheSameKeyOverSomethingElseIsNotASignatureOfAPackList() = runTest {
        val content = TestPackKeys.content(PackFixture.GENERATED_AT, listOf(entry))
        // The bytes alone, without the line that says what they are; and under the line of another kind of document.
        for (context in listOf("", "nutritrack-pack-manifest-v2\n", "nutritrack-pack-manifest-v1", "nutritrack-relay-login-v1\n")) {
            val other = SignedPackManifest(url.encodeToString(content), keys.signature(content, context))
            assertEquals(PackFailure.NOT_VERIFIED, refused(other), context)
        }
        // A list signed for one moment is not valid as the signature of another list.
        val later = keys.sign("2026-12-20T03:00:00Z", listOf(entry.copy(version = "2026-12-20.1")))
        assertEquals(PackFailure.NOT_VERIFIED, refused(signed.copy(signature = later.signature)))
        assertEquals(PackFailure.NOT_VERIFIED, refused(later.copy(manifest = signed.manifest)))
    }

    @Test
    fun aSignedListOfALaterFormatNeedsANewerApp() = runTest {
        // Signed by us, so it is ours, and this app cannot read it: that is a message for the user, not a forgery.
        assertEquals(PackFailure.NEEDS_NEWER_APP, refused(keys.sign(PackFixture.GENERATED_AT, listOf(entry), format = 2)))
        assertEquals(PackFailure.NEEDS_NEWER_APP, refused(keys.sign(PackFixture.GENERATED_AT, listOf(entry), format = 0)))
        for (content in listOf("[]", "{}", "{\"format\":\"one\"}", "not json", "{\"format\":1,\"packs\":[{\"name\":\"generic\"}]}")) {
            assertEquals(PackFailure.NEEDS_NEWER_APP, refused(keys.sign(content.toByteArray())), content)
        }
        // The same documents without a valid signature are refused as not ours, before they are read.
        assertEquals(PackFailure.NOT_VERIFIED, refused(TestPackKeys.stranger.sign("not json".toByteArray())))
    }

    @Test
    fun fieldsALaterServerAddsAreIgnored() = runTest {
        val content = """{"format":1,"generatedAt":"2027-01-03T03:00:00Z","expires":"2027-02-03T03:00:00Z","packs":[
            {"name":"generic","version":"2027-01-03.1","size":10,"sha256":"${"a".repeat(64)}","mirrors":["x"]},
            {"name":"recipes_pack_of_2028","version":"2027-01-03.1","size":20,"sha256":"${"b".repeat(64)}"}]}"""
        val list = signature.open(keys.sign(content.toByteArray()))
        assertEquals("2027-01-03T03:00:00Z", list.generatedAt)
        assertEquals(listOf("generic", "recipes_pack_of_2028"), list.packs.map { it.name })
        assertEquals(10, list.packs.first().size)
        assertEquals("", list.packs.first().path)
    }

    @Test
    fun aKeyThatIsNotAKeyIsAProgrammingError() {
        assertFailsWith<IllegalArgumentException> { PackSignature(listOf("AAAA")) }
        assertFailsWith<IllegalArgumentException> { PackSignature(listOf("not base64url!")) }
    }
}
