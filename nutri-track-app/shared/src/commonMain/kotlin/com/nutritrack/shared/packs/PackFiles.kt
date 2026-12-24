package com.nutritrack.shared.packs

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import kotlinx.io.Sink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * Unpacks a gzip file. The only step of a pack install that needs the platform (`java.util.zip` on Android and the
 * JVM).
 *
 * @param source absolute path of the `.gz` file
 * @param target absolute path of the file to write; replaced when it exists
 */
internal expect fun gunzip(source: String, target: String)

/**
 * Bytes this app can still write where [directory] is (the nearest folder above it that exists, when it does not
 * yet). Null: the platform does not say (iOS, where packs are not available yet).
 */
internal expect fun freeBytesAt(directory: String): Long?

/**
 * The folder pack files are downloaded to and unpacked in; nothing is kept there once a pack is installed.
 *
 * @param free the free space, for a test; by default the platform is asked ([freeBytesAt])
 */
class PackFiles(directory: String, private val free: (() -> Long?)? = null) {
    private val directory = Path(directory)

    /** Bytes that can still be written here; null when it is not known. Asked when a write failed, to say why. */
    fun freeBytes(): Long? = if (free != null) free.invoke() else freeBytesAt(directory.toString())

    /** Absolute path of a file in the folder. */
    fun path(name: String): String = Path(directory, name).toString()

    /** Size in bytes; 0 when the file does not exist. */
    fun size(name: String): Long = SystemFileSystem.metadataOrNull(Path(directory, name))?.size ?: 0L

    /** Deletes the file if it is there. A file that cannot be deleted now is left for the next clean-up. */
    fun delete(name: String) {
        runCatching { SystemFileSystem.delete(Path(directory, name), mustExist = false) }
    }

    /** Opens the file for writing, at its end when [append]; the folder is created when it is missing. */
    fun sink(name: String, append: Boolean): Sink {
        SystemFileSystem.createDirectories(directory)
        return SystemFileSystem.sink(Path(directory, name), append).buffered()
    }

    /** SHA-256 of the file as lower-case hex. */
    fun sha256(name: String): String {
        val digest = Sha256()
        val buffer = ByteArray(BUFFER)
        SystemFileSystem.source(Path(directory, name)).buffered().use { source ->
            while (true) {
                val read = source.readAtMostTo(buffer, 0, buffer.size)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.hex()
    }

    fun unpack(from: String, to: String) {
        gunzip(path(from), path(to))
    }

    /** Names of the files in the folder. */
    fun list(): List<String> = if (SystemFileSystem.exists(directory)) SystemFileSystem.list(directory).map { it.name } else emptyList()

    private companion object {
        const val BUFFER = 64 * 1024
    }
}

/**
 * The "schema" a platform driver opens a pack file with: nothing is created or migrated, the file is only read.
 */
object PackFileSchema : SqlSchema<QueryResult.Value<Unit>> {
    override val version: Long = 1

    override fun create(driver: SqlDriver): QueryResult.Value<Unit> = QueryResult.Unit

    override fun migrate(
        driver: SqlDriver,
        oldVersion: Long,
        newVersion: Long,
        vararg callbacks: app.cash.sqldelight.db.AfterVersion,
    ): QueryResult.Value<Unit> = QueryResult.Unit
}
