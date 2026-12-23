package com.nutritrack.shared.p2

import com.ionspin.kotlin.crypto.kdf.Kdf
import com.nutritrack.shared.p2.identity.PublicKeys

/**
 * The code a new phone shows to be linked (P2-DESIGN.md §7.2): its public keys and a one-time token. The token exists
 * only on that phone's screen and in the memory of the two phones. Needs [Sodium.ready].
 */
@OptIn(ExperimentalUnsignedTypes::class)
class LinkCode private constructor(val keys: PublicKeys, private val token: ByteArray) {
    /** What the QR code holds. Not registered as a link with the system: only the app's own scanner reads it. */
    val text: String get() = PREFIX + B32.encode(keys.signKey + keys.boxKey + token)

    private val key by lazy {
        Kdf.deriveFromKey(1u, 32, CONTEXT, Sodium.blake2b(token, 32).asUByteArray()).asByteArray()
    }

    /** Proves to the phone that shows this code that [offerer] read it from its screen. */
    fun proof(offerer: PublicKeys): String = B64.encode(
        Sodium.blake2b(
            "offer".encodeToByteArray() + offerer.deviceId.encodeToByteArray() + offerer.signKey + offerer.boxKey +
                keys.deviceId.encodeToByteArray(),
            32, key,
        ),
    )

    companion object {
        const val PREFIX = "nutritrack://link/"
        const val TOKEN_BYTES = 16
        private const val KEY_BYTES = 32
        private const val CONTEXT = "NTdevlnk"

        fun create(keys: PublicKeys): LinkCode = LinkCode(keys, Sodium.random(TOKEN_BYTES))

        fun read(text: String): LinkCode? {
            val trimmed = text.trim()
            if (!trimmed.startsWith(PREFIX, ignoreCase = true)) return null
            val bytes = B32.decode(trimmed.substring(PREFIX.length))?.takeIf { it.size == 2 * KEY_BYTES + TOKEN_BYTES } ?: return null
            return LinkCode(
                PublicKeys(bytes.copyOfRange(0, KEY_BYTES), bytes.copyOfRange(KEY_BYTES, 2 * KEY_BYTES)),
                bytes.copyOfRange(2 * KEY_BYTES, bytes.size),
            )
        }
    }
}
