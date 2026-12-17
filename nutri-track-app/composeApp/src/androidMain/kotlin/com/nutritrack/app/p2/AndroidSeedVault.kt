package com.nutritrack.app.p2

import com.nutritrack.app.backup.KeystoreCipher
import com.nutritrack.shared.p2.identity.SeedVault
import java.io.File

/**
 * The P2 seed (16 bytes) on Android: AES-GCM with its own key that never leaves the Android Keystore, in a file in
 * `noBackupFilesDir`, which Android Auto Backup never copies, and outside the database, so no backup file of the app
 * contains it either. After a reinstall the Keystore key is gone; the keys come back only from the recovery phrase.
 */
class AndroidSeedVault(noBackupDir: File) : SeedVault {
    private val file = File(noBackupDir, FILE)
    private val cipher = KeystoreCipher(ALIAS)

    override fun load(): ByteArray? {
        if (!file.isFile) return null
        return try {
            cipher.decrypt(file.readBytes()).takeIf { it.size == SEED_BYTES }
        } catch (e: Exception) {
            // The Keystore key is gone (restored file on a new phone): the seed is unreadable.
            null
        }
    }

    override fun save(seed: ByteArray) {
        val tmp = File(file.parentFile, "$FILE.tmp")
        tmp.writeBytes(cipher.encrypt(seed))
        if (!tmp.renameTo(file)) {
            file.delete()
            check(tmp.renameTo(file)) { "cannot store the seed" }
        }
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
