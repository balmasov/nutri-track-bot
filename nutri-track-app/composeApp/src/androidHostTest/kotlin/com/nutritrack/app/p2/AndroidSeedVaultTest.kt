package com.nutritrack.app.p2

import com.nutritrack.app.backup.BytesCipher
import com.nutritrack.shared.p2.identity.SeedUnreadableException
import java.nio.file.Files
import java.security.KeyStoreException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "No seed" and "a seed that cannot be decrypted" are different answers, and a stored seed is never overwritten. */
class AndroidSeedVaultTest {
    private val dir = Files.createTempDirectory("vault").toFile()

    /** Stands in for the Keystore cipher; [keyGone]: the Keystore lost the key (decrypt fails, as on a device). */
    private class FakeCipher : BytesCipher {
        var keyGone = false
        var keysMade = 0
        override fun encrypt(plain: ByteArray): ByteArray {
            if (keyGone) {
                keysMade++
                keyGone = false
            }
            return ByteArray(plain.size) { (plain[it].toInt() xor 0x5a).toByte() }
        }
        override fun decrypt(sealed: ByteArray): ByteArray {
            if (keyGone) throw KeyStoreException("no key")
            return ByteArray(sealed.size) { (sealed[it].toInt() xor 0x5a).toByte() }
        }
    }

    private val seed = ByteArray(16) { it.toByte() }

    @Test
    fun noFileIsNoSeed() {
        val vault = AndroidSeedVault(dir, FakeCipher())
        assertNull(vault.load())
        assertFalse(vault.exists())
        vault.save(seed)
        assertTrue(vault.exists())
        assertContentEquals(seed, vault.load())
    }

    @Test
    fun aSeedThatDoesNotDecryptIsAnErrorAndStays() {
        val cipher = FakeCipher()
        val vault = AndroidSeedVault(dir, cipher)
        vault.save(seed)
        cipher.keyGone = true
        assertFailsWith<SeedUnreadableException> { vault.load() }
        assertTrue(vault.exists(), "the file is kept")
        // Nothing replaces it: saving another seed is refused, so no new key is made either.
        assertFailsWith<IllegalStateException> { vault.save(ByteArray(16) { 9 }) }
        assertTrue(cipher.keysMade == 0)
        // The key comes back (a transient Keystore failure): the same seed reads again.
        cipher.keyGone = false
        assertContentEquals(seed, vault.load())
    }

    @Test
    fun aDamagedFileIsUnreadableNotEmpty() {
        val vault = AndroidSeedVault(dir, FakeCipher())
        dir.resolve("p2_seed.bin").writeBytes(ByteArray(5))
        assertFailsWith<SeedUnreadableException> { vault.load() }
        vault.clear()
        assertNull(vault.load())
        vault.save(seed)
        assertContentEquals(seed, vault.load())
    }
}
