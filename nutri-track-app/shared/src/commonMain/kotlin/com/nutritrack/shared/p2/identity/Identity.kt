package com.nutritrack.shared.p2.identity

import com.ionspin.kotlin.crypto.box.Box
import com.ionspin.kotlin.crypto.kdf.Kdf
import com.ionspin.kotlin.crypto.signature.Signature
import com.nutritrack.shared.p2.B32
import com.nutritrack.shared.p2.Sodium

/** Someone's public half: what a contact row and the relay hold. */
class PublicKeys(val signKey: ByteArray, val boxKey: ByteArray) {
    init {
        require(signKey.size == KEY_BYTES && boxKey.size == KEY_BYTES) { "public keys have $KEY_BYTES bytes" }
    }

    /** `b32(first 16 bytes of BLAKE2b-256(signKey))` (§2.1). */
    val deviceId: String by lazy { KeyDerivation.deviceId(signKey) }

    companion object {
        const val KEY_BYTES = 32
    }
}

/** This installation's key pairs, derived from the seed; never stored, only re-derived from [seed]. */
@OptIn(ExperimentalUnsignedTypes::class)
class P2Keys internal constructor(
    val seed: ByteArray,
    val signPublic: ByteArray,
    internal val signSecret: ByteArray,
    val boxPublic: ByteArray,
    internal val boxSecret: ByteArray,
) {
    val public: PublicKeys = PublicKeys(signPublic, boxPublic)
    val deviceId: String get() = public.deviceId

    /** Ed25519 detached signature (64 bytes). */
    fun sign(message: ByteArray): ByteArray =
        Signature.detached(message.asUByteArray(), signSecret.asUByteArray()).asByteArray()

    val phrase: List<String> get() = Bip39.toWords(seed)
}

/**
 * The key schedule of §2.1:
 * `M = BLAKE2b-256(seed)`, signing seed = `crypto_kdf_derive_from_key(32, 1, "NTsign01", M)`, box seed =
 * `crypto_kdf_derive_from_key(32, 2, "NTbox001", M)`. The contexts are fixed forever: changing one changes every
 * key and every device id.
 */
@OptIn(ExperimentalUnsignedTypes::class)
object KeyDerivation {
    const val SIGN_CONTEXT = "NTsign01"
    const val BOX_CONTEXT = "NTbox001"
    const val DEVICE_ID_LENGTH = 26

    private val DEVICE_ID = Regex("^[A-Z2-7]{26}$")

    /** A new random seed (16 bytes). Needs [Sodium.ready]. */
    fun newSeed(): ByteArray = Sodium.random(Bip39.SEED_BYTES)

    fun fromSeed(seed: ByteArray): P2Keys {
        require(seed.size == Bip39.SEED_BYTES) { "the seed has ${Bip39.SEED_BYTES} bytes" }
        val master = Sodium.blake2b(seed, 32).asUByteArray()
        val sign = Signature.seedKeypair(Kdf.deriveFromKey(1u, 32, SIGN_CONTEXT, master))
        val box = Box.seedKeypair(Kdf.deriveFromKey(2u, 32, BOX_CONTEXT, master))
        return P2Keys(
            seed.copyOf(),
            sign.publicKey.asByteArray(), sign.secretKey.asByteArray(),
            box.publicKey.asByteArray(), box.secretKey.asByteArray(),
        )
    }

    fun deviceId(signKey: ByteArray): String = B32.encode(Sodium.blake2b(signKey, 32).copyOf(16))

    fun isDeviceId(text: String): Boolean = DEVICE_ID.matches(text)

    /** Ed25519 verification; false for a bad signature or bad key. */
    fun verify(signature: ByteArray, message: ByteArray, signKey: ByteArray): Boolean = try {
        Signature.verifyDetached(signature.asUByteArray(), message.asUByteArray(), signKey.asUByteArray())
        true
    } catch (e: Exception) {
        false
    }
}

/**
 * Where the seed lives: the platform's protected storage (Android: a file wrapped with a key that never leaves the
 * Android Keystore), **outside the database**, so no backup contains it. Keys come back only from the phrase.
 *
 * "No seed" and "a seed that cannot be read" are different answers: only the first lets a new identity be made
 * (P2-DESIGN.md §6). A read error never makes the vault forget or replace what it holds.
 */
interface SeedVault {
    /**
     * The stored seed, or null when none is stored.
     *
     * @throws SeedUnreadableException when a seed is stored but cannot be read (the platform key is gone or failed)
     */
    fun load(): ByteArray?

    /** True when a seed is stored, readable or not. */
    fun exists(): Boolean

    /**
     * Stores [seed] where none is stored.
     *
     * @throws IllegalStateException when a seed is already stored ([clear] it first, only on the user's choice)
     */
    fun save(seed: ByteArray)

    fun clear()
}

/** A seed is stored but cannot be decrypted: the identity is not usable on this installation, and must not be replaced. */
class SeedUnreadableException(cause: Throwable? = null) : Exception("the stored seed cannot be read", cause)

/** A vault in memory: tests, and builds without protected storage (nothing survives the process). */
class MemorySeedVault : SeedVault {
    private var seed: ByteArray? = null

    /** Tests: the stored seed cannot be read, as after a Keystore failure. */
    var unreadable: Boolean = false

    override fun load(): ByteArray? {
        val stored = seed ?: return null
        if (unreadable) throw SeedUnreadableException()
        return stored.copyOf()
    }

    override fun exists(): Boolean = seed != null

    override fun save(seed: ByteArray) {
        check(this.seed == null) { "a seed is already stored" }
        this.seed = seed.copyOf()
    }

    override fun clear() {
        seed = null
    }
}
