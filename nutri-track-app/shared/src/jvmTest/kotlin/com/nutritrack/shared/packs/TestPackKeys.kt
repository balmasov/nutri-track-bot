package com.nutritrack.shared.packs

import com.nutritrack.shared.net.PackEntry
import com.nutritrack.shared.net.SignedPackManifest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

/**
 * Signing keys for tests, made anew for every run, and the signing the server does with its key (`PackSigner` of
 * the server): Ed25519 of the JDK over the context line and the exact bytes of the list. The app's own keys have
 * their private halves outside the repository, so no test can sign with them.
 */
class TestPackKeys private constructor(private val pair: KeyPair) {
    /** The public key as the app pins one: raw 32 bytes, base64url without padding. */
    val public: String = B64.encodeToString(pair.public.encoded.takeLast(32).toByteArray())

    /** The signature of [content], as [SignedPackManifest.signature] carries it; [context] is the line before it. */
    fun signature(content: ByteArray, context: String = PackSignature.CONTEXT): String {
        val signer = Signature.getInstance("Ed25519")
        signer.initSign(pair.private)
        signer.update(context.toByteArray(Charsets.US_ASCII))
        signer.update(content)
        return B64.encodeToString(signer.sign())
    }

    /** [content] with its signature, as the server and the release publish a pack list. */
    fun sign(content: ByteArray): SignedPackManifest = SignedPackManifest(B64.encodeToString(content), signature(content))

    /** The signed list of [packs], in the server's form: format 1, no addresses. */
    fun sign(generatedAt: String, packs: List<PackEntry>, format: Int = PackSignature.FORMAT): SignedPackManifest = sign(content(generatedAt, packs, format))

    companion object {
        private val B64 = Base64.getUrlEncoder().withoutPadding()
        private val json = Json { encodeDefaults = true }

        fun new(): TestPackKeys = TestPackKeys(KeyPairGenerator.getInstance("Ed25519").generateKeyPair())

        /** The key the test packs are signed with ([PackFixture.manifest]); tests accept it in place of the app's keys. */
        val server: TestPackKeys = new()

        /** A key the app under test does not accept. */
        val stranger: TestPackKeys = new()

        /** The bytes that are signed: every entry without its address. */
        fun content(generatedAt: String, packs: List<PackEntry>, format: Int = PackSignature.FORMAT): ByteArray {
            val entries = packs.map { JsonObject(json.encodeToJsonElement(PackEntry.serializer(), it).jsonObject - "path") }
            val list = JsonObject(mapOf("format" to JsonPrimitive(format), "generatedAt" to JsonPrimitive(generatedAt), "packs" to JsonArray(entries)))
            return list.toString().toByteArray()
        }

        fun toJson(signed: SignedPackManifest): String = json.encodeToString(SignedPackManifest.serializer(), signed)
    }
}
