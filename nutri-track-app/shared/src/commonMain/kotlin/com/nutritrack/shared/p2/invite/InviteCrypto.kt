package com.nutritrack.shared.p2.invite

import com.ionspin.kotlin.crypto.kdf.Kdf
import com.ionspin.kotlin.crypto.secretbox.SecretBox
import com.nutritrack.shared.p2.B32
import com.nutritrack.shared.p2.B64
import com.nutritrack.shared.p2.Sodium
import com.nutritrack.shared.p2.envelope.Envelopes
import com.nutritrack.shared.p2.envelope.InvitePayload
import com.nutritrack.shared.p2.identity.KeyDerivation
import com.nutritrack.shared.p2.identity.PublicKeys

/**
 * An invite token and everything derived from it (§2.3). The token exists only on the coach's phone, in the QR code
 * and in the link; the server knows [inviteId] = `b64(SHA-256(T))` and the encrypted payload. Needs [Sodium.ready].
 */
@OptIn(ExperimentalUnsignedTypes::class)
class InviteToken private constructor(val bytes: ByteArray) {
    /** 26 base32 characters, the part after `nutritrack://invite/`. */
    val text: String get() = B32.encode(bytes)

    val inviteId: String by lazy { B64.encode(Sodium.sha256(bytes)) }

    private val master by lazy { Sodium.blake2b(bytes, 32).asUByteArray() }
    private val payloadKey by lazy { Kdf.deriveFromKey(1u, 32, PAYLOAD_CONTEXT, master) }
    private val proofKey by lazy { Kdf.deriveFromKey(2u, 32, PROOF_CONTEXT, master).asByteArray() }

    val link: String get() = "$SCHEME_PREFIX$text"

    fun sealPayload(payload: InvitePayload, nonce: ByteArray = Sodium.random(NONCE_BYTES)): ByteArray {
        val json = Envelopes.JSON.encodeToString(InvitePayload.serializer(), payload).encodeToByteArray()
        return nonce + SecretBox.easy(json.asUByteArray(), nonce.asUByteArray(), payloadKey).asByteArray()
    }

    /**
     * @return null when the payload does not open with this token, is not an invite, or its coach id is not the id
     *   of its signing key (`b32(BLAKE2b(signKey))[0..16]`, §2.1), so an id and keys that do not belong together
     *   never reach the accept screen or a contact row
     */
    fun openPayload(sealed: ByteArray): InvitePayload? {
        if (sealed.size <= NONCE_BYTES) return null
        return try {
            val json = SecretBox.openEasy(
                sealed.copyOfRange(NONCE_BYTES, sealed.size).asUByteArray(),
                sealed.copyOfRange(0, NONCE_BYTES).asUByteArray(),
                payloadKey,
            ).asByteArray().decodeToString()
            Envelopes.JSON.decodeFromString(InvitePayload.serializer(), json)
                .takeIf { KeyDerivation.isDeviceId(it.coach) && it.keys()?.deviceId == it.coach }
        } catch (e: Exception) {
            null
        }
    }

    /** `BLAKE2b-256(studentDeviceId || signKey || boxKey, key = Kproof)`: binds the accepting keys to this token. */
    fun proof(student: PublicKeys): String =
        B64.encode(Sodium.blake2b(student.deviceId.encodeToByteArray() + student.signKey + student.boxKey, 32, proofKey))

    private fun InvitePayload.keys(): PublicKeys? =
        runCatching { PublicKeys(B64.decode(signKey), B64.decode(boxKey)) }.getOrNull()

    companion object {
        const val BYTES = 16
        const val NONCE_BYTES = 24
        const val PAYLOAD_CONTEXT = "NTinvite"
        const val PROOF_CONTEXT = "NTinvprf"
        const val SCHEME_PREFIX = "nutritrack://invite/"

        /** The path of the https form of the link; the token goes in the fragment, which no server receives. */
        const val HTTPS_PATH = "/invite#"

        fun random(): InviteToken = InviteToken(Sodium.random(BYTES))

        fun fromText(text: String): InviteToken? =
            B32.decode(text.trim())?.takeIf { it.size == BYTES && text.trim().length == 26 }?.let(::InviteToken)

        /** The token of a scanned or opened link: `nutritrack://invite/<t>` or `https://<host>/invite#<t>`. */
        fun fromLink(link: String): InviteToken? {
            val trimmed = link.trim()
            val text = when {
                trimmed.startsWith(SCHEME_PREFIX, ignoreCase = true) -> trimmed.substring(SCHEME_PREFIX.length)
                trimmed.contains(HTTPS_PATH) && trimmed.startsWith("https://", ignoreCase = true) ->
                    trimmed.substringAfter(HTTPS_PATH)
                else -> return null
            }
            return fromText(text.trimEnd('/'))
        }
    }
}
