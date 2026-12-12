package com.nutritrack.app.backup

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FileBackupStorageTest {
    private val dir = Files.createTempDirectory("backup").toFile()

    /** Stands in for the Keystore cipher, which needs a device. */
    private val xor = object : BytesCipher {
        override fun encrypt(plain: ByteArray) = ByteArray(plain.size) { (plain[it].toInt() xor 0x5a).toByte() }
        override fun decrypt(sealed: ByteArray) = encrypt(sealed)
    }

    @Test
    fun aWrittenFileReadsBackTheSame() {
        val storage = FileBackupStorage(dir, xor)
        val data = """{"format":"nutritrack-backup"}""".repeat(200).encodeToByteArray()
        storage.write("snapshot-1-a.ntbackup", data)
        assertContentEquals(data, storage.read("snapshot-1-a.ntbackup"))
        assertEquals(listOf("snapshot-1-a.ntbackup"), storage.list())
        // compressed, and not readable as text
        val stored = dir.resolve("snapshot-1-a.ntbackup").readBytes()
        assertTrue(stored.size < data.size / 5)
        assertTrue(!stored.decodeToString().contains("nutritrack"))
    }

    @Test
    fun anOverwriteReplacesAndDeleteRemoves() {
        val storage = FileBackupStorage(dir.resolve("nested"))
        storage.write("a", byteArrayOf(1, 2))
        storage.write("a", byteArrayOf(3))
        assertContentEquals(byteArrayOf(3), storage.read("a"))
        storage.delete("a")
        assertEquals(emptyList(), storage.list())
    }

    @Test
    fun theCodecReadsGzipAndPlainFiles() {
        val plain = "hello".encodeToByteArray()
        assertContentEquals(plain, BackupFileCodec.decode(BackupFileCodec.encode(plain)))
        assertContentEquals(plain, BackupFileCodec.decode(plain))
    }
}
