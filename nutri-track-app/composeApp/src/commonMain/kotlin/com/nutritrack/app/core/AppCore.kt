package com.nutritrack.app.core

import com.nutritrack.app.licences.LibraryLicences
import com.nutritrack.app.ui.theme.AppearanceSettings
import com.nutritrack.app.ui.theme.ThemeMode
import com.nutritrack.shared.app.ThemeSetting
import kotlinx.datetime.LocalDate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import com.nutritrack.app.ui.backup.BackupController
import com.nutritrack.app.ui.onboarding.FirstRunController
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.backup.AutomaticBackup
import com.nutritrack.shared.packs.BundledPack
import com.nutritrack.shared.packs.PackKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The domain for the UI: the one [NutriCore] of the app, a scope for work that must outlive a screen (an Undo
 * snackbar, a save started right before navigating away), and a counter of data changes that screens reload on.
 *
 * NutriCore calls are synchronous database work, so screens call them through [io], never on the main thread.
 *
 * Also holds the first run ([firstRun]) and the backup ([backup], from the platform's [automaticBackup]). At start
 * it restores the system backup copy if the database is empty (a reinstalled phone), then computes the first-run
 * stage; until then [FirstRunController.stage] is null.
 *
 * The only network use of the app goes through [core] (`NutriCore.foodSearch`, `cacheFood`, `packs`), which talks
 * to our server and to nothing else, and to nothing at all in offline-only mode. UI code opens no connections.
 * The basic food database comes inside the app and is installed at start ([BundledPacks]), with no network.
 */
class AppCore(
    val core: NutriCore,
    automaticBackup: AutomaticBackup,
    packDownloads: PackDownloads? = null,
    val reminderAlarms: ReminderAlarms = ReminderAlarms.None,
    val crashReports: CrashReports = CrashReports.None,
    /** Testing settings of a debug build; null in a release build. */
    val debugTools: DebugTools? = null,
    /** The periodic relay poll of coach features (Android: WorkManager). */
    val p2Polling: P2Polling = P2Polling.None,
    /** `versionName` of the build, for More and About (version.properties). */
    val appVersion: String = "",
    /** The licence plugin's list of the libraries in this build, for About ([LibraryLicences]); null: none was made. */
    val libraryLicences: () -> String? = { null },
    /** The food database that comes inside the app ([BundledPacks]); null: this app has none (tests, the demo data). */
    private val bundledPack: suspend () -> BundledPack? = { null },
) {
    /** Outlives every screen; cancelled only with the process. */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _changes = MutableStateFlow(0L)

    /** Increases after every change of user data. Screens key their loading on it. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    val firstRun = FirstRunController(core, scope)

    private val _appearance = MutableStateFlow<AppearanceSettings?>(null)

    /** Theme and wallpaper colours from Settings; null until read at start. Follows every change and restore. */
    val appearance: StateFlow<AppearanceSettings?> = _appearance.asStateFlow()

    private fun refreshAppearance() {
        scope.launch {
            _appearance.value = io { appState.get().let { AppearanceSettings(it.theme.toThemeMode(), it.dynamicColor) } }
        }
    }

    val backup = BackupController(automaticBackup, core.backup, scope, onRestored = {
        // Not changed(): its firstRun.refresh() could finish after restored() and show Welcome again.
        _changes.update { it + 1 }
        refreshAppearance()
        firstRun.restored()
        scope.launch {
            // A backup made in offline-only mode brings the mode with it: nothing may use the network from now on,
            // the pack downloads that run or wait included.
            val offlineOnly = io {
                applyFoodMode()
                appState.get().offlineOnly
            }
            if (offlineOnly) this@AppCore.packDownloads.cancelAll()
            // The backup brings the identity but never its keys, and it is older than what coach and students sent
            // since. After the mode, because the poll asks for that (and does nothing when offline).
            runCatching { withContext(Dispatchers.Default) { core.p2.restored() } }
            refreshP2()
            pollRelay()
        }
    })

    /**
     * Starts and cancels pack downloads. The platform gives one that survives leaving the screen and the app
     * (Android: WorkManager); without it the download runs in [scope] for as long as the process lives.
     */
    val packDownloads: PackDownloads = packDownloads ?: InAppPackDownloads(core.packs, scope, ::changed)

    /**
     * "Download", "Update" and "Try again" on Food databases. The basic foods that come inside the app are tried
     * first, without the network ([com.nutritrack.shared.packs.PackManager.retryBundled]); everything else is a
     * download.
     */
    fun startPack(kind: PackKind, wifiOnly: Boolean) {
        scope.launch {
            val own = runCatching { bundledPack() }.getOrNull()?.takeIf { it.kind == kind }
            val done = own != null && runCatching { core.packs.retryBundled(own) }.getOrDefault(false)
            if (done) changed() else this@AppCore.packDownloads.start(kind, wifiOnly)
        }
    }

    private val _inviteLink = MutableStateFlow<String?>(null)

    /**
     * An invite link the app was opened with (`nutritrack://invite/…`), waiting for the screens to show the accept
     * screen; [inviteLinkShown] clears it.
     */
    val inviteLink: StateFlow<String?> = _inviteLink.asStateFlow()

    fun openInviteLink(link: String) {
        _inviteLink.value = link
    }

    fun inviteLinkShown() {
        _inviteLink.value = null
    }

    private val _p2 = MutableStateFlow(P2Status.NONE)

    /** Coach and student state (coach mode, contacts, offline-only); follows every change. */
    val p2: StateFlow<P2Status> = _p2.asStateFlow()

    private fun refreshP2() {
        scope.launch {
            val status = runCatching { io { P2Status.of(this) } }.getOrNull() ?: return@launch
            _p2.value = status
            val wanted = io { p2.sync.wantsPolling() }
            p2Polling.sync(wanted)
        }
    }

    /** The code that links this phone to another one of the same person, while its screen is open. */
    val linkCode = LinkCodeController(NewPhoneLink.of(core.p2), scope, changed = ::changed)

    /**
     * Asks the relay for new messages and sends what waits in the outbox, if coach features, a coach connection or
     * device sync are on (otherwise nothing happens and no request is made). Called when the app opens or is left, and
     * every 15 minutes.
     */
    fun pollRelay() {
        scope.launch {
            val report = withContext(Dispatchers.Default) { core.p2.poll() }
            if (!report.skipped && (report.received > 0 || report.sent > 0)) changed() else refreshP2()
        }
    }

    init {
        // Received plans and days change what the screens show.
        core.p2.sync.onChange = { scope.launch { changed() } }
        refreshAppearance()
        // The server's last answer about app versions, for the update card.
        scope.launch { runCatching { io { appStatus.refresh() } } }
        scope.launch {
            runCatching { backup.restoreSystemCopyIfEmpty() }
            // Android's own backup can bring the database back without the Keystore key that wraps the seed.
            runCatching { withContext(Dispatchers.Default) { core.p2.checkKeys() } }
            firstRun.refresh()
            changed()
            pollRelay()
            // The app was closed while a link code was on the screen: its identity goes again.
            scope.launch {
                runCatching { withContext(Dispatchers.Default) { core.p2.cleanUp() } }
                refreshP2()
            }
            // The installed packs and the remembered manifest, for the More row and the Food databases screen.
            runCatching { io { packs.refresh() } }
            // The basic foods that come inside the app: on a new phone, and after an app update with a newer pack.
            // After the restore above, so that it meets the foods a backup brought. No network is used.
            runCatching { bundledPack()?.let { pack -> if (core.packs.installBundled(pack)) changed() } }
        }
    }

    private val _openDay = MutableStateFlow<LocalDate?>(null)

    /** A day another tab asked the Diary to show (the week's bars); the Diary takes it and calls [dayOpened]. */
    val openDayRequest: StateFlow<LocalDate?> = _openDay.asStateFlow()

    fun openDay(date: LocalDate) {
        _openDay.value = date
    }

    fun dayOpened() {
        _openDay.value = null
    }

    /** Tell the screens that user data changed (after a log, an edit, a delete, an undo, a restore). */
    fun changed() {
        _changes.update { it + 1 }
        // The first-log and goal cards depend on whether the diary has entries.
        firstRun.refresh()
        refreshAppearance()
        // A reminder's next time follows the diary's zone, which Settings can change.
        syncReminders()
        refreshP2()
    }

    /** Sets the platform's reminder alarms again from the stored reminders. */
    fun syncReminders() {
        scope.launch { withContext(Dispatchers.Default) { reminderAlarms.sync() } }
    }

    /** Runs [block] on a background thread with the domain. */
    suspend fun <T> io(block: NutriCore.() -> T): T = withContext(Dispatchers.Default) { core.block() }

    /** Runs a change in [scope] (so leaving the screen does not cancel it), then [changed], then [after]. */
    fun write(block: NutriCore.() -> Unit, after: () -> Unit = {}) {
        scope.launch {
            io(block)
            changed()
            after()
        }
    }
}

/** Provided by `NutriApp`. */
val LocalAppCore = staticCompositionLocalOf<AppCore> { error("No AppCore: NutriApp provides it") }

/** The domain, for screens that only read. Provided by `NutriApp` together with [LocalAppCore]. */
val LocalNutriCore = staticCompositionLocalOf<NutriCore> { error("No NutriCore: NutriApp provides it") }

/** The data-change counter as Compose state: use it as a key of `LaunchedEffect`/`produceState`. */
@Composable
fun rememberDataVersion(): State<Long> = LocalAppCore.current.changes.collectAsState()

private fun ThemeSetting.toThemeMode(): ThemeMode = when (this) {
    ThemeSetting.SYSTEM -> ThemeMode.SYSTEM
    ThemeSetting.LIGHT -> ThemeMode.LIGHT
    ThemeSetting.DARK -> ThemeMode.DARK
}
