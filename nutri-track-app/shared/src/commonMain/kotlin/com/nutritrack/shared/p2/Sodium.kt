package com.nutritrack.shared.p2

import com.ionspin.kotlin.crypto.LibsodiumInitializer
import com.ionspin.kotlin.crypto.generichash.GenericHash
import com.ionspin.kotlin.crypto.hash.Hash
import com.ionspin.kotlin.crypto.util.LibsodiumRandom
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.io.encoding.Base64

/**
 * libsodium (through `multiplatform-crypto-libsodium-bindings`), loaded on first use only: a phone that never turns
 * on coach features never loads it. Every primitive of P2 comes from libsodium (`docs/p2/P2-DESIGN.md` §2).
 */
@OptIn(ExperimentalUnsignedTypes::class)
object Sodium {
    private val lock = Mutex()

    /** Loads libsodium once; call before any other function of the P2 package. Cheap after the first call. */
    suspend fun ready() {
        if (LibsodiumInitializer.isInitialized()) return
        lock.withLock { if (!LibsodiumInitializer.isInitialized()) LibsodiumInitializer.initialize() }
    }

    fun random(bytes: Int): ByteArray = LibsodiumRandom.buf(bytes).asByteArray()

    /** BLAKE2b (`crypto_generichash`), [length] bytes, optionally keyed. */
    fun blake2b(data: ByteArray, length: Int = 32, key: ByteArray? = null): ByteArray =
        GenericHash.genericHash(data.asUByteArray(), length, key?.asUByteArray()).asByteArray()

    fun sha256(data: ByteArray): ByteArray = Hash.sha256(data.asUByteArray()).asByteArray()
}

/** base64url without padding (RFC 4648 §5): every binary value in the relay's JSON. */
object B64 {
    private val codec = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    fun encode(bytes: ByteArray): String = codec.encode(bytes)

    /** @throws IllegalArgumentException when [text] is not base64url */
    fun decode(text: String): ByteArray = codec.decode(text)
}

/** base32 (RFC 4648 §6), upper case, no padding: device ids and invite tokens (short, case-insensitive, QR-friendly). */
object B32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun encode(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size * 8 + 4) / 5)
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                out.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) out.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return out.toString()
    }

    /** @return null when [text] has a character outside the alphabet (lower case is accepted) */
    fun decode(text: String): ByteArray? {
        val out = ArrayList<Byte>(text.length * 5 / 8)
        var buffer = 0
        var bits = 0
        for (c in text.uppercase()) {
            val value = ALPHABET.indexOf(c)
            if (value < 0) return null
            buffer = (buffer shl 5) or value
            bits += 5
            if (bits >= 8) {
                out.add(((buffer shr (bits - 8)) and 0xff).toByte())
                bits -= 8
            }
        }
        return out.toByteArray()
    }
}
