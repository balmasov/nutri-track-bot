package com.nutritrack.shared.packs

import com.nutritrack.shared.net.SignedPackList
import com.nutritrack.shared.net.SignedPackManifest
import com.nutritrack.shared.p2.B64
import com.nutritrack.shared.p2.Sodium
import com.nutritrack.shared.p2.identity.KeyDerivation
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Checks the signature of a pack list ([SignedPackManifest]) and reads the list from the bytes that were signed.
 *
 * Whatever host a pack comes from, our server or the mirror, the app takes it only when this check passes and the
 * file has the SHA-256 of the signed list. So a host that is taken over, or anything between it and the phone, can
 * keep a pack back or hand out an older one that was signed once, and nothing else: it cannot make a pack.
 *
 * The signature is over the line `nutritrack-pack-manifest-v1` with its line feed, followed by the bytes of the
 * document. The line keeps a signature of this key from being valid for anything but a pack list.
 *
 * @param keys the public keys that are accepted, base64url ([PackSigningKeys.PINNED]; tests use their own)
 */
class PackSignature(keys: List<String> = PackSigningKeys.PINNED) {
    private val keys: List<ByteArray> = keys.map { B64.decode(it) }.onEach { require(it.size == KEY_BYTES) { "An Ed25519 public key has $KEY_BYTES bytes" } }
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * @return the list that was signed
     * @throws PackException [PackFailure.NOT_VERIFIED] when the signature is not one of an accepted key, or what was
     *   signed is not a pack list; [PackFailure.NEEDS_NEWER_APP] when the list is in a format of a later app
     */
    suspend fun open(signed: SignedPackManifest): SignedPackList {
        val content: ByteArray
        val signature: ByteArray
        try {
            content = B64.decode(signed.manifest)
            signature = B64.decode(signed.signature)
        } catch (e: IllegalArgumentException) {
            throw PackException(PackFailure.NOT_VERIFIED, "The signed pack list is not base64url", e)
        }
        Sodium.ready()
        val message = CONTEXT.encodeToByteArray() + content
        if (signature.size != SIGNATURE_BYTES || keys.none { KeyDerivation.verify(signature, message, it) }) {
            throw PackException(PackFailure.NOT_VERIFIED, "The pack list is not signed with a key this app accepts")
        }
        // From here on the bytes are ours: a list that cannot be read is a list of a later version.
        val list = try {
            json.decodeFromString(SignedPackList.serializer(), content.decodeToString())
        } catch (e: SerializationException) {
            throw PackException(PackFailure.NEEDS_NEWER_APP, "The signed pack list is not in a format this app reads", e)
        } catch (e: IllegalArgumentException) {
            throw PackException(PackFailure.NEEDS_NEWER_APP, "The signed pack list is not in a format this app reads", e)
        }
        if (list.format != FORMAT) throw PackException(PackFailure.NEEDS_NEWER_APP, "The signed pack list has format ${list.format}")
        return list
    }

    companion object {
        const val CONTEXT = "nutritrack-pack-manifest-v1\n"
        const val FORMAT = 1
        private const val KEY_BYTES = 32
        private const val SIGNATURE_BYTES = 64
    }
}
