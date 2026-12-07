package com.nutritrack.shared.backup

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * A folder of backup files. The platform decides where it is and how files are stored (Android: compressed, and
 * encrypted with a key from the Android Keystore for the local snapshots). Names are plain file names.
 */
interface BackupStorage {
    fun list(): List<String>
    fun read(name: String): ByteArray
    /** Writes the whole file, replacing it if it exists; must not leave a half-written file under [name]. */
    fun write(name: String, bytes: ByteArray)
    fun delete(name: String)
}

/** A stored snapshot: [name] is its file name, [fingerprint] tells whether two snapshots hold the same data. */
data class Snapshot(val name: String, val createdAt: Instant, val fingerprint: String)

/**
 * Automatic backup (UX foundation 6.5, P0): on by default, nothing to set up.
 *
 * - **Local snapshots**: at most one a day (the first app start of the day takes it, so it holds the data as the day
 *   began and survives a mistaken delete later that day), only when the data changed, the last [keep] kept.
 *   They protect against a bad update, a damaged database or a mistaken bulk delete, not against a lost phone.
 * - **System copy**: one file with the latest data in [systemCopy], a folder that Android Auto Backup copies to the
 *   user's Google account (end-to-end encrypted with the screen lock). Refreshed whenever the app goes to the
 *   background with changed data. After a reinstall Android puts it back before the first start, and
 *   [restoreSystemCopyIfEmpty] brings the data back without the user doing anything.
 *
 * Call from a background thread: everything here is database and file work. The format and the restore itself are
 * [BackupService]'s.
 */
class AutomaticBackup(
    private val backup: BackupService,
    private val snapshots: BackupStorage,
    private val systemCopy: BackupStorage?,
    private val clock: Clock = Clock.System,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val keep: Int = DEFAULT_KEEP,
    /**
     * Whether this database is a fresh install (nothing made, Welcome not passed). Only then may
     * [restoreSystemCopyIfEmpty] bring the copy back: a diary the user emptied on purpose is not "empty".
     */
    private val isFreshDatabase: () -> Boolean = { false },
) {
    /** What [onAppStart] did. */
    enum class Outcome { CREATED, NO_CHANGES, ALREADY_TODAY, NOTHING_TO_BACK_UP, FAILED }

    /** The last failure to write a backup, or null after a success (shown on the More row and in Backup, 3.12). */
    var lastFailure: Throwable? = null
        private set

    /** Local snapshots, newest first. */
    fun snapshots(): List<Snapshot> = snapshots.list().mapNotNull(::parse).sortedByDescending { it.createdAt }

    fun latest(): Snapshot? = snapshots().firstOrNull()

    /** The daily snapshot; call when the app starts and when it comes back to the foreground. */
    fun onAppStart(): Outcome = guarded {
        val latest = latest()
        if (latest != null && latest.createdAt.localDate() == clock.now().localDate()) return@guarded Outcome.ALREADY_TODAY
        if (!hasUserData()) return@guarded Outcome.NOTHING_TO_BACK_UP
        val fingerprint = backup.fingerprint()
        if (latest != null && latest.fingerprint == fingerprint) return@guarded Outcome.NO_CHANGES
        write(fingerprint)
        Outcome.CREATED
    }

    /** Refreshes the system copy if the data changed; call when the app goes to the background. */
    fun onAppStop(): Outcome = guarded {
        val target = systemCopy ?: return@guarded Outcome.NO_CHANGES
        val current = target.list().mapNotNull(::parse).maxByOrNull { it.createdAt }
        // Once a copy exists it follows every change, also to an emptied diary, so it never brings back deleted data.
        if (current == null && !hasUserData()) return@guarded Outcome.NOTHING_TO_BACK_UP
        val fingerprint = backup.fingerprint()
        if (current?.fingerprint == fingerprint) return@guarded Outcome.NO_CHANGES
        writeSystemCopy(target, clock.now(), fingerprint, backup.exportJson())
        Outcome.CREATED
    }

    /** "Back up now": a snapshot even if one was taken today. */
    fun backUpNow(): Snapshot = try {
        write(backup.fingerprint()).also { lastFailure = null }
    } catch (e: Exception) {
        lastFailure = e
        throw e
    }

    /** Reads a snapshot; its [BackupFile.preview] is what the user confirms. Throws [BackupException]. */
    fun read(snapshot: Snapshot): BackupFile = backup.read(snapshots.read(snapshot.name).decodeToString())

    /**
     * Restores [file] after the user confirmed its preview. The data it replaces is saved as a snapshot first, so
     * a restore can itself be undone from the list.
     */
    fun restore(file: BackupFile): BackupPreview {
        if (hasUserData()) backUpNow()
        return backup.restore(file).also { onAppStop() }
    }

    /** Whether there is anything worth a backup: an entry, a recipe or a pot. */
    fun hasUserData(): Boolean = backup.currentPreview().let { it.entries > 0 || it.recipes > 0 || it.cookware > 0 }

    /**
     * First start after a reinstall: when the database has no user data and Android restored the system copy,
     * restores it. Returns true if it did (the welcome screen is then skipped, 5.1).
     */
    fun restoreSystemCopyIfEmpty(): Boolean {
        val source = systemCopy ?: return false
        if (hasUserData() || !isFreshDatabase()) return false
        val copy = source.list().mapNotNull(::parse).maxByOrNull { it.createdAt } ?: return false
        val file = try {
            backup.read(source.read(copy.name).decodeToString())
        } catch (e: BackupException) {
            lastFailure = e
            return false
        }
        backup.restore(file)
        return true
    }

    private fun write(fingerprint: String): Snapshot {
        val now = clock.now()
        val json = backup.exportJson()
        val snapshot = Snapshot(nameOf(now, fingerprint), now, fingerprint)
        snapshots.write(snapshot.name, json.encodeToByteArray())
        snapshots().drop(keep).forEach { snapshots.delete(it.name) }
        systemCopy?.let { writeSystemCopy(it, now, fingerprint, json) }
        return snapshot
    }

    private fun writeSystemCopy(target: BackupStorage, at: Instant, fingerprint: String, json: String) {
        val name = nameOf(at, fingerprint)
        target.write(name, json.encodeToByteArray())
        target.list().filter { it != name && parse(it) != null }.forEach(target::delete)
    }

    private inline fun guarded(block: () -> Outcome): Outcome = try {
        block().also { if (it == Outcome.CREATED) lastFailure = null }
    } catch (e: Exception) {
        lastFailure = e
        Outcome.FAILED
    }

    private fun Instant.localDate() = toLocalDateTime(zone()).date

    companion object {
        const val DEFAULT_KEEP = 7
        private const val SNAPSHOT_PREFIX = "snapshot"
        const val EXTENSION = "ntbackup"

        private fun nameOf(at: Instant, fingerprint: String) = "$SNAPSHOT_PREFIX-${at.toEpochMilliseconds()}-$fingerprint.$EXTENSION"

        /** "snapshot-<epoch ms>-<fingerprint>.ntbackup"; anything else in the folder is ignored. */
        internal fun parse(name: String): Snapshot? {
            if (!name.startsWith("$SNAPSHOT_PREFIX-") || !name.endsWith(".$EXTENSION")) return null
            val parts = name.removePrefix("$SNAPSHOT_PREFIX-").removeSuffix(".$EXTENSION").split('-')
            if (parts.size != 2) return null
            val millis = parts[0].toLongOrNull() ?: return null
            return Snapshot(name, Instant.fromEpochMilliseconds(millis), parts[1])
        }
    }
}
