package com.nutritrack.shared.packs

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.net.PackEntry
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/**
 * The offline packs the app knows how to install. A pack of the manifest with another name is ignored: the app
 * cannot know which of its tables such a pack owns.
 *
 * @param id                the pack's name on the server
 * @param sources           `food.source` values whose rows the pack owns; empty for the Open Food Facts pack, which
 *                          owns `off_product`
 * @param wifiOnlyByDefault large packs wait for Wi-Fi unless the user says otherwise
 */
enum class PackKind(val id: String, val sources: List<String>, val wifiOnlyByDefault: Boolean) {
    /** Basic foods: FDC Foundation, SR Legacy and FNDDS, with portions, aliases and raw/cooked pairs. */
    GENERIC("generic", listOf("fdc_foundation", "fdc_sr_legacy", "fdc_fndds"), false),

    /** US packaged foods: FDC Branded with label servings and barcodes. */
    BRANDED("branded", listOf("fdc_branded"), true),

    /** Open Food Facts products sold in the US (ODbL, kept in their own table). */
    OFF_US("off_us", emptyList(), true);

    companion object {
        fun of(id: String): PackKind? = entries.firstOrNull { it.id == id }
    }
}

/**
 * A pack that comes inside the app: the basic foods, so that search finds everyday foods right after the app is
 * installed, with no network. It is the file our server publishes for that pack, unchanged, and it is installed
 * like a downloaded one ([PackManager.installBundled]).
 *
 * @param builtAt when the server built it: the phone keeps a pack it already has unless this one is newer
 * @param size    bytes of the gzipped file; [sha256] is of that file, lower-case hex
 * @param read    the gzipped file
 */
class BundledPack(
    val kind: PackKind,
    val version: String,
    val builtAt: Instant,
    val size: Long,
    val sha256: String,
    val read: suspend () -> ByteArray,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * @param info the pack's entry of the manifest it was published with (the JSON file beside the pack)
         * @throws IllegalArgumentException when [info] is not such an entry, or names a pack the app does not know
         */
        fun of(info: String, read: suspend () -> ByteArray): BundledPack {
            val entry = try {
                json.decodeFromString(Info.serializer(), info)
            } catch (e: SerializationException) {
                throw IllegalArgumentException("Not the description of a pack", e)
            }
            val kind = requireNotNull(PackKind.of(entry.name)) { "Unknown pack ${entry.name}" }
            return BundledPack(kind, entry.version, Instant.parse(entry.builtAt), entry.size, entry.sha256, read)
        }
    }

    @Serializable
    private class Info(val name: String, val version: String, val builtAt: String, val size: Long, val sha256: String)
}

/** Where pack files are written, and how an unpacked one is opened for reading: the platform's part of an install. */
class PackStorage(val files: PackFiles, val openPack: (String) -> SqlDriver)

/** A pack that is on this phone, as recorded when it was imported. */
data class InstalledPack(
    val kind: PackKind,
    val version: String,
    val builtAt: Instant,
    val installedAt: Instant,
    val size: Long,
    val rowCounts: Map<String, Long>,
    val licence: String,
    val licenceUrl: String,
    val licenceNotice: String,
    val attribution: String,
)

/** What is being done with a pack right now. */
sealed interface PackActivity {
    data object Idle : PackActivity

    /** Asked for; it starts when the network allows ([forWifi]: it waits for Wi-Fi) or the pack before it is done. */
    data class Waiting(val forWifi: Boolean) : PackActivity

    /** @param total bytes of the file; 0 while it is not known yet */
    data class Downloading(val received: Long, val total: Long) : PackActivity

    /** The file is here: its checksum is checked and it is unpacked. */
    data object Verifying : PackActivity

    /** @param total rows of the pack; 0 when the pack does not say */
    data class Installing(val rows: Long, val total: Long) : PackActivity

    data object Removing : PackActivity

    data class Failed(val reason: PackFailure) : PackActivity

    val busy: Boolean get() = this !is Idle && this !is Failed
}

/** Why a pack could not be installed. In every case the foods that were on the phone before are untouched. */
enum class PackFailure {
    /** No connection or no answer from the server. A later attempt goes on from the bytes that arrived. */
    UNREACHABLE,

    /** The server does not publish this pack (yet). */
    NOT_PUBLISHED,

    /** The file is not what the manifest promised (size, checksum, content). It was deleted. */
    DAMAGED,

    /** The pack needs a newer database schema than this app version has, or the server needs a newer app. */
    NEEDS_NEWER_APP,

    /**
     * The phone has no room for the pack. Said only when it is so: the system refused a write as "full", or there
     * was less free space than the step that failed had still to write ([PackManager]).
     */
    NO_SPACE,

    /** A pack file could not be written or unpacked on this phone, and room was not the reason. */
    STORAGE,

    /** The foods could not be saved in the app's database, and room was not the reason. The import was rolled back. */
    NOT_SAVED,

    /**
     * The pack list has no signature of a key this app accepts ([PackSignature]): nothing was downloaded. A server
     * without a signing key answers so, and so does a list that was changed on the way.
     */
    NOT_VERIFIED,
}

class PackException(val reason: PackFailure, message: String, cause: Throwable? = null) : Exception(message, cause)

/** How an install ended, for the platform's background job. */
enum class PackOutcome {
    INSTALLED,

    /** The network failed: trying again later goes on from where the download stopped. */
    UNREACHABLE,

    /** Not started or stopped because the app is in offline-only mode. */
    OFFLINE_ONLY,

    /** Failed for a reason that trying again will not change. */
    FAILED,
}

/**
 * One pack on the Food databases screen.
 *
 * @param available the pack as the server publishes it; null while no manifest is known or the pack is not in it
 */
data class PackState(
    val kind: PackKind,
    val available: PackEntry?,
    val installed: InstalledPack?,
    val wifiOnly: Boolean,
    val activity: PackActivity = PackActivity.Idle,
) {
    /** The manifest has a newer version than the one on the phone. */
    val updateAvailable: Boolean
        get() = installed != null && available != null && PackVersion.isNewer(available.version, installed.version)
}

/**
 * @param checkedAt   when the manifest was last fetched; null: never
 * @param checking    the manifest is being fetched
 * @param checkFailed the last attempt to fetch it got no answer
 */
data class PacksState(
    val packs: List<PackState>,
    val checkedAt: Instant? = null,
    val checking: Boolean = false,
    val checkFailed: Boolean = false,
) {
    fun of(kind: PackKind): PackState = packs.first { it.kind == kind }

    val installedCount: Int get() = packs.count { it.installed != null }

    /**
     * A pack is being written into the app's database or removed from it. That is one long transaction: what the
     * user saves in this time is written when it has ended, and the screens say so (a banner) so that a food logged
     * now does not look lost. A download or a check of the file does not touch the database.
     */
    val changingFoods: Boolean
        get() = packs.any { it.activity is PackActivity.Installing || it.activity is PackActivity.Removing }

    companion object {
        val EMPTY = PacksState(PackKind.entries.map { PackState(it, null, null, it.wifiOnlyByDefault) })
    }
}

/** Pack versions are `YYYY-MM-DD.N`: the build date and a counter within the day. */
object PackVersion {
    /** True when [candidate] is a later version than [installed]; versions in another format only count as different. */
    fun isNewer(candidate: String, installed: String): Boolean {
        val a = parse(candidate)
        val b = parse(installed)
        if (a == null || b == null) return candidate != installed
        return if (a.first != b.first) a.first > b.first else a.second > b.second
    }

    private fun parse(version: String): Pair<String, Int>? {
        val date = version.substringBefore('.')
        val counter = version.substringAfter('.', "").toIntOrNull() ?: return null
        return if (DATE.matches(date)) date to counter else null
    }

    private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
}
