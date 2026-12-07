package com.nutritrack.app.backup

import com.nutritrack.shared.backup.BackupStorage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Seals file contents at rest (Android: AES-GCM with a key from the Android Keystore, see [KeystoreCipher]). */
interface BytesCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(sealed: ByteArray): ByteArray
}

/**
 * Backup files as they are stored: gzip, so a year of diary stays far below Android Auto Backup's 25 MB limit.
 * Reading also accepts an uncompressed file, so a backup someone unzipped still restores.
 */
object BackupFileCodec {
    fun encode(plain: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(plain) }
        return out.toByteArray()
    }

    fun decode(stored: ByteArray): ByteArray =
        if (isGzip(stored)) GZIPInputStream(ByteArrayInputStream(stored)).use { it.readBytes() } else stored

    private fun isGzip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
}

/**
 * A folder in the app's private storage holding backup files. Writes go to a temporary file first and are then
 * renamed, so a crash never leaves a half-written backup under a real name.
 */
class FileBackupStorage(private val directory: File, private val cipher: BytesCipher? = null) : BackupStorage {
    override fun list(): List<String> =
        directory.listFiles()?.filter { it.isFile && !it.name.endsWith(TEMP_SUFFIX) }?.map { it.name }.orEmpty()

    override fun read(name: String): ByteArray {
        val stored = File(directory, name).readBytes()
        return BackupFileCodec.decode(cipher?.decrypt(stored) ?: stored)
    }

    override fun write(name: String, bytes: ByteArray) {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create $directory")
        val packed = BackupFileCodec.encode(bytes)
        val sealed = cipher?.encrypt(packed) ?: packed
        val temp = File(directory, name + TEMP_SUFFIX)
        temp.outputStream().use { out ->
            out.write(sealed)
            out.fd.sync()
        }
        val target = File(directory, name)
        try {
            // not File.renameTo: it does not replace an existing file on every file system
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: IOException) {
            temp.delete()
            throw IOException("Cannot write $target", e)
        }
    }

    override fun delete(name: String) {
        File(directory, name).delete()
    }

    private companion object {
        const val TEMP_SUFFIX = ".tmp"
    }
}
