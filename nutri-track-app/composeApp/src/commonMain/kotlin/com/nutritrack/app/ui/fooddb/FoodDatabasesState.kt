package com.nutritrack.app.ui.fooddb

import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.packs.PackActivity
import com.nutritrack.shared.packs.PackFailure
import com.nutritrack.shared.packs.PackKind
import com.nutritrack.shared.packs.PackState
import com.nutritrack.shared.packs.PacksState
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

/** What a pack's status line says. */
sealed interface PackStatus {
    /**
     * The phone does not have it.
     *
     * @param version the version the server offers; null before the first look at the server
     */
    data class NotInstalled(val version: String? = null) : PackStatus

    /** The server was asked and does not offer this pack. */
    data object NotPublished : PackStatus

    data class Installed(val version: String) : PackStatus

    /** @param version the newer version on the server */
    data class UpdateAvailable(val version: String) : PackStatus

    /** Queued; the download starts when there is a connection ([forWifi]: an unmetered one). */
    data class Waiting(val forWifi: Boolean) : PackStatus

    /** @param percent null until the size is known */
    data class Downloading(val percent: Int?) : PackStatus

    data object Verifying : PackStatus

    data class Installing(val percent: Int?) : PackStatus

    data object Removing : PackStatus

    data class Failed(val reason: PackFailure) : PackStatus

    /** Something is being done to the pack right now. */
    val busy: Boolean get() = this is Waiting || this is Downloading || this is Verifying || this is Installing || this is Removing
}

/** The buttons of a pack row. [DOWNLOAD], [UPDATE] and [RETRY] all start the same install. */
enum class PackAction { DOWNLOAD, UPDATE, RETRY, CANCEL, DELETE }

/** A size for the screen: decimal units, one fraction digit only where it says something. */
data class PackSize(val value: Double, val unit: SizeUnit, val fractionDigits: Int) {
    enum class SizeUnit { KB, MB, GB }

    companion object {
        fun of(bytes: Long): PackSize = when {
            bytes < 1_000_000 -> PackSize(maxOf(1.0, bytes / 1_000.0), SizeUnit.KB, 0)
            bytes < 10_000_000 -> PackSize(bytes / 1_000_000.0, SizeUnit.MB, 1)
            bytes < 1_000_000_000 -> PackSize(bytes / 1_000_000.0, SizeUnit.MB, 0)
            else -> PackSize(bytes / 1_000_000_000.0, SizeUnit.GB, 1)
        }
    }
}

/**
 * One pack on the Food databases screen.
 *
 * @param actions     the buttons, in the order they are shown
 * @param sizeBytes   size of the download, or of what was downloaded; null when neither is known
 * @param items       foods or products in the pack; null when not known
 * @param attribution what the server says must be shown with the data (Open Food Facts)
 */
data class PackRow(
    val kind: PackKind,
    val status: PackStatus,
    val actions: List<PackAction>,
    val sizeBytes: Long?,
    val items: Long?,
    val wifiOnly: Boolean,
    val attribution: String?,
) {
    /** 0..1 for the progress bar, null when there is nothing to draw. */
    val progress: Float?
        get() = when (status) {
            is PackStatus.Downloading -> status.percent?.let { it / 100f }
            is PackStatus.Installing -> status.percent?.let { it / 100f }
            else -> null
        }

    val installed: Boolean get() = status is PackStatus.Installed || status is PackStatus.UpdateAvailable
}

/** What a tap on a mode leads to. */
enum class ModeSwitch {
    /** Nothing: it is the mode already, or the build has no server. */
    NONE,

    APPLY,

    /** Offline-only without the basic foods: ask to download them first, while the app is still online. */
    ASK_BASIC_FIRST,
}

/**
 * Everything the Food databases screen shows, and its rules, as plain data (tested in `FoodDatabasesStateTest`).
 *
 * @param serverAvailable false in a build without a server address: nothing can be searched online or downloaded
 */
data class FoodDatabasesState(
    val mode: FoodMode,
    val serverAvailable: Boolean,
    val packs: List<PackRow>,
    val checkedAt: Instant?,
    val checking: Boolean,
    val checkFailed: Boolean,
) {
    /** The app may talk to the server: downloads, updates and the check are possible. */
    val online: Boolean get() = serverAvailable && mode == FoodMode.ONLINE

    val canCheck: Boolean get() = online && !checking

    val installedCount: Int get() = packs.count { it.installed }

    fun pack(kind: PackKind): PackRow = packs.first { it.kind == kind }

    /** The rule of the mode switch: offline-only asks for the basic foods first when they are not on the phone. */
    fun switchTo(target: FoodMode): ModeSwitch = when {
        !serverAvailable || target == mode -> ModeSwitch.NONE
        target == FoodMode.OFFLINE_ONLY && !pack(PackKind.GENERIC).installed -> ModeSwitch.ASK_BASIC_FIRST
        else -> ModeSwitch.APPLY
    }

    companion object {
        /** The key of a pack's main table in its row counts: what "15 000 foods" counts. */
        private fun itemsTable(kind: PackKind) = if (kind == PackKind.OFF_US) "off_product" else "food"

        /**
         * Whether a change of "Wi-Fi only" must queue the pack's download again, so that it goes on under the new
         * network rule: yes while it waits or downloads (what has arrived is kept); no once the file is here
         * (checking and importing use no network) and when nothing runs.
         */
        fun requeueOnWifiOnly(activity: PackActivity): Boolean =
            activity is PackActivity.Waiting || activity is PackActivity.Downloading

        fun of(mode: FoodMode, serverAvailable: Boolean, packs: PacksState): FoodDatabasesState {
            val online = serverAvailable && mode == FoodMode.ONLINE
            return FoodDatabasesState(
                mode = mode,
                serverAvailable = serverAvailable,
                packs = packs.packs.map { row(it, online, manifestKnown = packs.checkedAt != null) },
                checkedAt = packs.checkedAt,
                checking = packs.checking,
                checkFailed = packs.checkFailed,
            )
        }

        private fun row(pack: PackState, online: Boolean, manifestKnown: Boolean): PackRow {
            val status = status(pack, manifestKnown)
            val counts = pack.available?.rowCounts ?: pack.installed?.rowCounts
            return PackRow(
                kind = pack.kind,
                status = status,
                actions = actions(pack.kind, status, installed = pack.installed != null, online = online),
                sizeBytes = pack.available?.size ?: pack.installed?.size,
                items = counts?.get(itemsTable(pack.kind)),
                wifiOnly = pack.wifiOnly,
                attribution = (pack.installed?.attribution ?: pack.available?.attribution)?.takeIf { it.isNotBlank() },
            )
        }

        private fun status(pack: PackState, manifestKnown: Boolean): PackStatus = when (val activity = pack.activity) {
            is PackActivity.Waiting -> PackStatus.Waiting(activity.forWifi)
            is PackActivity.Downloading -> PackStatus.Downloading(percent(activity.received, activity.total))
            PackActivity.Verifying -> PackStatus.Verifying
            is PackActivity.Installing -> PackStatus.Installing(percent(activity.rows, activity.total))
            PackActivity.Removing -> PackStatus.Removing
            is PackActivity.Failed -> PackStatus.Failed(activity.reason)
            PackActivity.Idle -> {
                val installed = pack.installed
                val available = pack.available
                when {
                    installed != null && available != null && pack.updateAvailable -> PackStatus.UpdateAvailable(available.version)
                    installed != null -> PackStatus.Installed(installed.version)
                    available == null && manifestKnown -> PackStatus.NotPublished
                    else -> PackStatus.NotInstalled(available?.version)
                }
            }
        }

        private fun actions(kind: PackKind, status: PackStatus, installed: Boolean, online: Boolean): List<PackAction> = when (status) {
            is PackStatus.NotInstalled -> if (online) listOf(PackAction.DOWNLOAD) else emptyList()
            PackStatus.NotPublished, PackStatus.Removing -> emptyList()
            is PackStatus.Installed -> listOf(PackAction.DELETE)
            is PackStatus.UpdateAvailable -> if (online) listOf(PackAction.UPDATE, PackAction.DELETE) else listOf(PackAction.DELETE)
            is PackStatus.Waiting, is PackStatus.Downloading, PackStatus.Verifying, is PackStatus.Installing -> listOf(PackAction.CANCEL)
            is PackStatus.Failed -> buildList {
                // Offline only, the one install there can be is of the basic foods that came inside the app. When
                // this phone was the reason it failed, trying again needs no network.
                val ownPack = kind == PackKind.GENERIC && !installed && status.reason in ON_THIS_PHONE
                if ((online || ownPack) && status.reason in RETRYABLE) add(PackAction.RETRY)
                if (installed) add(PackAction.DELETE)
            }
        }

        /** The phone was the reason, not the network or the file: room, a write, the app's database. */
        private val ON_THIS_PHONE = setOf(PackFailure.NO_SPACE, PackFailure.STORAGE, PackFailure.NOT_SAVED)

        /**
         * Trying again can help: the network, a damaged download, a full phone, a write that failed. Not: a pack
         * the app cannot read.
         */
        private val RETRYABLE = setOf(
            PackFailure.UNREACHABLE, PackFailure.DAMAGED, PackFailure.NO_SPACE, PackFailure.STORAGE, PackFailure.NOT_SAVED,
            PackFailure.NOT_VERIFIED,
        )

        /** Whole percent of [done] in [total], null while the total is not known. */
        internal fun percent(done: Long, total: Long): Int? =
            if (total <= 0) null else (done * 100 / total).coerceIn(0, 100).toInt()

        /** The date in a pack version `YYYY-MM-DD.N`, null for a version in another form. */
        fun versionDate(version: String): LocalDate? = runCatching { LocalDate.parse(version.substringBefore('.')) }.getOrNull()
    }
}

/** The state line of the More row: the mode and how many packs are on the phone. */
data class FoodDatabasesRowState(val mode: FoodMode, val serverAvailable: Boolean, val installedPacks: Int)
