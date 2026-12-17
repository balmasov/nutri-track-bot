package com.nutritrack.app.p2

import com.nutritrack.app.backup.BytesCipher
import com.nutritrack.app.backup.KeystoreCipher
import com.nutritrack.shared.p2.identity.SeedUnreadableException
import com.nutritrack.shared.p2.identity.SeedVault
import java.io.File

/**
 * The P2 seed (16 bytes) on Android: AES-GCM with its own key that never leaves the Android Keystore, in a file in
 * `noBackupFilesDir`, which Android Auto Backup never copies, and outside the database, so no backup file of the app
 * contains it either. After a reinstall the Keystore key is gone; the keys come back only from the recovery phrase.
 *
 * "No file" is "no seed". A file that does not decrypt (the Keystore key is gone or failed) is reported as
 * [SeedUnreadableException] and left alone: it is never overwritten, and no new Keystore key is made while it exists.
 */
class AndroidSeedVault(noBackupDir: File, private val cipher: BytesCipher = KeystoreCipher(ALIAS)) : SeedVault {
    private val file = File(noBackupDir, FILE)

    override fun load(): ByteArray? {
        if (!file.isFile) return null
        val seed = try {
            cipher.decrypt(file.readBytes())
        } catch (e: Exception) {
            throw SeedUnreadableException(e)
        }
        if (seed.size != SEED_BYTES) throw SeedUnreadableException()
        return seed
    }

    override fun exists(): Boolean = file.isFile

    override fun save(seed: ByteArray) {
        // A stored seed is never replaced here (P2Identity clears it first, on the user's choice), so the cipher's
        // key is made only when there is no seed file.
        check(!file.exists()) { "a seed is already stored" }
        val tmp = File(file.parentFile, "$FILE.tmp")
        tmp.writeBytes(cipher.encrypt(seed))
        check(tmp.renameTo(file)) { "cannot store the seed" }
    }

    override fun clear() {
        file.delete()
    }

    private companion object {
        const val FILE = "p2_seed.bin"
        const val ALIAS = "nutritrack_p2_seed"
        const val SEED_BYTES = 16
    }
}
