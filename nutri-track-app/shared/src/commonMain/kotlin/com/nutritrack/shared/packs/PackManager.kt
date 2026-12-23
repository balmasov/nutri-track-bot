package com.nutritrack.shared.packs

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.data.toLong
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.net.FoodApi
import com.nutritrack.shared.net.OfflineOnlyException
import com.nutritrack.shared.net.PackEntry
import com.nutritrack.shared.net.PackManifest
import com.nutritrack.shared.net.RemoteException
import com.nutritrack.shared.net.StorageException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.Sink
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.Instant

/** What the pack manager needs of the platform and the server; absent in a build without a server. */
class PackRemote(val api: FoodApi, val files: PackFiles, val openPack: (String) -> SqlDriver)

/**
 * Offline packs: the food databases (`generic`, `branded`, `off_us`) that can be downloaded from our server and
 * kept on the phone, so that search and barcodes work without a connection.
 *
 * - [checkForUpdates] reads the server's manifest (name, size, version, row counts, licence) and remembers it.
 * - [install] downloads a pack (it goes on from the bytes that are already here), checks its size and SHA-256
 *   against the manifest and the schema version it needs against the app's, unpacks it and imports it in one
 *   transaction ([PackImporter]); the downloaded files are deleted afterwards. The same call updates a pack.
 *   An install that is stopped (cancelled, or the system ends the background work) keeps what was downloaded,
 *   the complete file included, so the next call does not download it again.
 * - [remove] deletes a pack's foods that nothing refers to and switches the rest off.
 *
 * [state] is what the Food databases screen shows. One pack is worked on at a time. In offline-only mode nothing
 * here reaches the network: every request is refused by the HTTP client before it is sent.
 *
 * @param remote        null: this build has no server; the installed packs can still be listed
 * @param local         the phone's folder for pack files; null: a pack that came inside the app cannot be installed
 * @param offlineOnly   the mode; also checked while a download runs, which stops it
 * @param schemaVersion version of the app's database schema, for the pack's `minAppSchemaVersion`
 * @param dispatcher    where the file and database work runs
 */
class PackManager(
    private val db: NutriDatabase,
    private val remote: PackRemote?,
    private val clock: Clock,
    private val offlineOnly: () -> Boolean,
    energyDenseKcal: Double,
    private val schemaVersion: Long = NutriDatabase.Schema.version,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val local: PackStorage? = remote?.let { PackStorage(it.files, it.openPack) },
) {
    private val q get() = db.packQueries
    private val importer = PackImporter(db, clock, energyDenseKcal, schemaVersion)
    private val working = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(PacksState.EMPTY)

    /**
     * Installs that were queued again while they ran (the platform replaces the running one, for example with
     * another network rule): the pack shows as waiting once the running install has stopped, not as idle.
     */
    private val requeued = MutableStateFlow<Map<PackKind, PackActivity.Waiting>>(emptyMap())

    /** The packs with what is being done to them. Empty until [refresh] ran once. */
    val state: StateFlow<PacksState> = _state.asStateFlow()

    /** False in a build without a server: nothing can be downloaded. */
    val available: Boolean get() = remote != null

    /** Reads the installed packs, their settings and the remembered manifest from the database (blocking). */
    fun refresh(): PacksState {
        val installed = q.installedPacks().executeAsList().mapNotNull { row ->
            val kind = PackKind.of(row.name) ?: return@mapNotNull null
            InstalledPack(
                kind, row.version, Instant.fromEpochMilliseconds(row.built_at), Instant.fromEpochMilliseconds(row.installed_at),
                row.size, PackImporter.rowCounts(row.row_counts), row.licence, row.licence_url, row.licence_notice,
                row.attribution,
            )
        }.associateBy { it.kind }
        val settings = q.packSettings().executeAsList().associate { it.name to (it.wifi_only != 0L) }
        val stored = q.packManifest().executeAsOneOrNull()
        val manifest = stored?.let { runCatching { json.decodeFromString(PackManifest.serializer(), it.json) }.getOrNull() }
        return _state.updateAndGet { old ->
            old.copy(
                packs = PackKind.entries.map { kind ->
                    PackState(
                        kind, manifest?.find(kind.id), installed[kind], settings[kind.id] ?: kind.wifiOnlyByDefault,
                        old.of(kind).activity,
                    )
                },
                checkedAt = stored?.let { Instant.fromEpochMilliseconds(it.checked_at) },
            )
        }
    }

    /** True when the pack is on the phone (blocking database read). */
    fun installed(kind: PackKind): Boolean = q.installedPack(kind.id).executeAsOneOrNull() != null

    fun setWifiOnly(kind: PackKind, wifiOnly: Boolean) {
        q.savePackSetting(kind.id, wifiOnly.toLong())
        _state.update { s -> s.copy(packs = s.packs.map { if (it.kind == kind) it.copy(wifiOnly = wifiOnly) else it }) }
    }

    /**
     * Fetches the manifest. Online only: in offline-only mode nothing is sent and the answer is false.
     *
     * @return false when the server gave no answer
     */
    suspend fun checkForUpdates(): Boolean = withContext(dispatcher) {
        val server = remote ?: return@withContext false
        _state.update { it.copy(checking = true, checkFailed = false) }
        try {
            manifest(server)
            true
        } catch (e: RemoteException) {
            _state.update { it.copy(checkFailed = e.sent) }
            false
        } finally {
            _state.update { it.copy(checking = false) }
        }
    }

    /**
     * The platform has queued the install and starts it when the network allows. Queued while an install of the
     * same pack runs (that one is being replaced), the wait shows when the running install has stopped.
     */
    fun markWaiting(kind: PackKind, forWifi: Boolean) {
        val current = _state.value.of(kind).activity
        val waiting = PackActivity.Waiting(forWifi)
        when {
            !current.busy -> activity(kind, waiting)
            current is PackActivity.Downloading || current is PackActivity.Verifying || current is PackActivity.Installing ->
                requeued.update { it + (kind to waiting) }
            else -> Unit // waiting already, or being removed
        }
    }

    /** The queued install was cancelled, or a failure was read: back to rest. */
    fun clearActivity(kind: PackKind) {
        requeued.update { it - kind }
        val current = _state.value.of(kind).activity
        if (current is PackActivity.Waiting || current is PackActivity.Failed) activity(kind, PackActivity.Idle)
    }

    /**
     * Downloads and installs the pack's current version (an update when the pack is already here). Never throws
     * except when the caller is cancelled; a failure is shown in [state]. The download is kept when the server
     * could not be reached or the caller was cancelled, so the next call goes on from it; a file that failed to
     * install is deleted.
     */
    suspend fun install(kind: PackKind): PackOutcome = withContext(dispatcher) {
        val server = remote ?: return@withContext fail(kind, PackFailure.NOT_PUBLISHED)
        if (offlineOnly()) {
            // A queued install that starts in offline-only mode is over; it must not go on showing as waiting.
            clearActivity(kind)
            return@withContext PackOutcome.OFFLINE_ONLY
        }
        if (working.isLocked) markWaiting(kind, forWifi = false)
        working.withLock {
            try {
                requeued.update { it - kind } // this is the queued install, and it starts
                activity(kind, PackActivity.Downloading(0, 0))
                val entry = manifest(server).find(kind.id)
                    ?: throw PackException(PackFailure.NOT_PUBLISHED, "The server has no ${kind.id} pack")
                if (entry.minAppSchemaVersion > schemaVersion) {
                    throw PackException(PackFailure.NEEDS_NEWER_APP, "The pack needs schema ${entry.minAppSchemaVersion}")
                }
                val archive = "${kind.id}-${entry.version}$ARCHIVE"
                val unpacked = "${kind.id}-${entry.version}$UNPACKED"
                // Left-overs of other versions of this pack are of no use any more.
                server.files.list().filter { it.startsWith("${kind.id}-") && it != archive }.forEach(server.files::delete)

                download(server, kind, entry, archive)
                activity(kind, PackActivity.Verifying)
                verify(server.files, entry.size, entry.sha256, archive)
                var stopped = false
                try {
                    unpack(server.files, entry, archive, unpacked)
                    import(PackStorage(server.files, server.openPack), kind, entry.size, entry.version, unpacked)
                } catch (e: CancellationException) {
                    stopped = true
                    throw e
                } finally {
                    // The unpacked file and what SQLite may have put beside it (-journal, -wal, -shm) always go.
                    // The archive, whose name begins the same, goes too once it is installed or has failed to
                    // install; it stays when the install was stopped, so that the next run imports it without
                    // downloading it again.
                    server.files.list().filter { it.startsWith(unpacked) && (it != archive || !stopped) }
                        .forEach(server.files::delete)
                }
                refresh()
                activity(kind, rest(kind))
                PackOutcome.INSTALLED
            } catch (e: CancellationException) {
                activity(kind, rest(kind))
                throw e
            } catch (e: PackException) {
                fail(kind, e.reason)
            } catch (e: RemoteException) {
                if (e.reason == RemoteException.Reason.OFFLINE_ONLY) {
                    requeued.update { it - kind }
                    activity(kind, PackActivity.Idle)
                    PackOutcome.OFFLINE_ONLY
                } else if (e.reason == RemoteException.Reason.UPDATE_REQUIRED) {
                    fail(kind, PackFailure.NEEDS_NEWER_APP)
                } else {
                    activity(kind, PackActivity.Failed(PackFailure.UNREACHABLE))
                    PackOutcome.UNREACHABLE
                }
            } catch (e: Exception) {
                fail(kind, PackFailure.STORAGE)
            }
        }
    }

    /**
     * Installs a pack that came inside the app ([BundledPack]): on a new phone, and after an app update that brought
     * a newer pack than the one here. Nothing is sent or received, so it works in offline-only mode and in a build
     * without a server. From the check of the file on it is the install of a downloaded pack, and the server's next
     * version replaces it like any other.
     *
     * Each version is dealt with once (`bundled_pack`), and a pack the user deleted stays deleted: it is not put
     * back at the next start, nor by an app update. Food databases still offers to download it.
     *
     * Never throws except when the caller is cancelled; a failure is shown in [state], leaves the foods that were
     * on the phone as they were, and is tried again at the next start.
     *
     * @return true when the pack was installed now
     */
    suspend fun installBundled(pack: BundledPack): Boolean = withContext(dispatcher) {
        val place = local ?: return@withContext false
        val files = place.files
        val kind = pack.kind
        working.withLock {
            val handled = q.bundledPack(kind.id).executeAsOneOrNull()
            if (handled?.version == pack.version) return@withLock false
            val installed = q.installedPack(kind.id).executeAsOneOrNull()
            val deletedByTheUser = handled != null && installed == null
            val asNew = installed != null &&
                (installed.version == pack.version || installed.built_at >= pack.builtAt.toEpochMilliseconds())
            if (deletedByTheUser || asNew) {
                q.saveBundledPack(kind.id, pack.version, clock.now().toEpochMilliseconds())
                return@withLock false
            }
            // Names no download uses ("<pack>-<version>…"), so neither clears the other's files.
            val archive = "$BUNDLED${kind.id}$ARCHIVE"
            val unpacked = "$BUNDLED${kind.id}$UNPACKED"
            try {
                activity(kind, PackActivity.Verifying)
                val bytes = pack.read()
                storage { files.sink(archive, append = false).use { it.write(bytes) } }
                verify(files, pack.size, pack.sha256, archive)
                storage { files.unpack(archive, unpacked) }
                import(place, kind, pack.size, pack.version, unpacked)
                q.saveBundledPack(kind.id, pack.version, clock.now().toEpochMilliseconds())
                refresh()
                activity(kind, rest(kind))
                true
            } catch (e: CancellationException) {
                activity(kind, rest(kind))
                throw e
            } catch (e: PackException) {
                fail(kind, e.reason)
                false
            } catch (e: Exception) {
                fail(kind, PackFailure.STORAGE)
                false
            } finally {
                runCatching { files.list().filter { it.startsWith("$BUNDLED${kind.id}") }.forEach(files::delete) }
            }
        }
    }

    /** Removes the pack from the phone ([PackImporter.remove]) and its left-over files. */
    suspend fun remove(kind: PackKind) = withContext(dispatcher) {
        working.withLock {
            activity(kind, PackActivity.Removing)
            try {
                importer.remove(kind)
                remote?.files?.let { files -> files.list().filter { it.startsWith("${kind.id}-") }.forEach(files::delete) }
            } finally {
                refresh()
                activity(kind, PackActivity.Idle)
            }
        }
    }

    private suspend fun manifest(server: PackRemote): PackManifest {
        val manifest = server.api.manifest()
        q.savePackManifest(json.encodeToString(PackManifest.serializer(), manifest), clock.now().toEpochMilliseconds())
        refresh()
        return manifest
    }

    /** Fetches the archive, going on from the bytes that are already in the folder. */
    private suspend fun download(server: PackRemote, kind: PackKind, entry: PackEntry, archive: String) {
        val files = server.files
        var have = files.size(archive)
        if (have > entry.size) {
            files.delete(archive)
            have = 0
        }
        if (have == entry.size) return
        if (!fetch(server, kind, entry, archive, have)) {
            // The server cannot continue this file (it is not the one that was started): from the beginning.
            files.delete(archive)
            if (!fetch(server, kind, entry, archive, 0) || files.size(archive) < entry.size) {
                // Asked for whole, the server's file is still not the manifest's: waiting will not help.
                files.delete(archive)
                throw PackException(PackFailure.DAMAGED, "The server does not send the whole of ${entry.path}")
            }
        }
        // A connection that goes away can look like the end of the file. What arrived is kept for the next try.
        if (files.size(archive) < entry.size) {
            throw RemoteException(RemoteException.Reason.UNREACHABLE, "The download of ${entry.path} stopped early")
        }
    }

    private suspend fun fetch(server: PackRemote, kind: PackKind, entry: PackEntry, archive: String, offset: Long): Boolean {
        var sink: Sink? = null
        var received = offset
        try {
            return server.api.download(
                entry.path,
                offset,
                onStart = { start ->
                    if (start == 0L) server.files.delete(archive) // the whole file comes: what is here is dropped
                    received = start
                    sink = storage { server.files.sink(archive, append = start > 0) }
                    activity(kind, PackActivity.Downloading(received, entry.size))
                },
                onBytes = { bytes, count ->
                    if (offlineOnly()) throw OfflineOnlyException()
                    storage { sink!!.write(bytes, 0, count) }
                    received += count
                    activity(kind, PackActivity.Downloading(received, entry.size))
                },
            )
        } finally {
            runCatching { sink?.close() }
        }
    }

    /** @param size and [sha256]: what the file must be, as the manifest (or the app, for a bundled pack) says */
    private fun verify(files: PackFiles, size: Long, sha256: String, archive: String) {
        val actual = files.size(archive)
        val damaged = when {
            actual != size -> "its size is $actual, not $size"
            !files.sha256(archive).equals(sha256, ignoreCase = true) -> "its SHA-256 is not the expected one"
            else -> return
        }
        files.delete(archive)
        throw PackException(PackFailure.DAMAGED, "The pack file is damaged: $damaged")
    }

    private fun unpack(files: PackFiles, entry: PackEntry, archive: String, unpacked: String) {
        storage { files.unpack(archive, unpacked) }
        if (entry.uncompressedSize > 0 && files.size(unpacked) != entry.uncompressedSize) {
            files.delete(archive)
            throw PackException(PackFailure.DAMAGED, "The unpacked pack has ${files.size(unpacked)} bytes, not ${entry.uncompressedSize}")
        }
    }

    private suspend fun import(place: PackStorage, kind: PackKind, size: Long, version: String, unpacked: String) {
        val job = currentCoroutineContext()[Job]
        activity(kind, PackActivity.Installing(0, 0))
        val pack = place.openPack(place.files.path(unpacked))
        try {
            importer.import(
                kind, pack, size, version,
                onProgress = { rows, total -> activity(kind, PackActivity.Installing(rows, total)) },
                cancelled = { job?.isActive == false },
            )
        } finally {
            runCatching { pack.close() }
        }
    }

    /** What the pack shows when nothing runs: idle, or waiting when it was queued again meanwhile. */
    private fun rest(kind: PackKind): PackActivity = requeued.value[kind] ?: PackActivity.Idle

    private fun fail(kind: PackKind, reason: PackFailure): PackOutcome {
        activity(kind, PackActivity.Failed(reason))
        return PackOutcome.FAILED
    }

    private fun activity(kind: PackKind, activity: PackActivity) {
        _state.update { s -> s.copy(packs = s.packs.map { if (it.kind == kind) it.copy(activity = activity) else it }) }
    }

    /** File work: a failure is the phone's storage, not the network. */
    private inline fun <T> storage(block: () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw StorageException("The pack file could not be written", e)
    }

    private companion object {
        const val ARCHIVE = ".sqlite.gz"
        const val UNPACKED = ".sqlite"
        const val BUNDLED = "bundled-"
    }
}
