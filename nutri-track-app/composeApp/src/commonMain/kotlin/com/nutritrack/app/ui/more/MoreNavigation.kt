package com.nutritrack.app.ui.more

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.licences.LibraryLicence
import com.nutritrack.app.licences.LibraryLicences
import com.nutritrack.app.licences.LicenceText
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.about_crash_state
import com.nutritrack.app.resources.diary_quick_add_name
import com.nutritrack.app.resources.export_share
import com.nutritrack.app.resources.locale_tag
import com.nutritrack.app.resources.more_settings_state
import com.nutritrack.app.resources.settings_units_grams_short
import com.nutritrack.app.resources.settings_units_ounces_short
import com.nutritrack.app.resources.welcome_language_en
import com.nutritrack.app.resources.welcome_language_ru
import com.nutritrack.app.ui.backup.BackupController
import com.nutritrack.app.ui.backup.BackupScreen
import com.nutritrack.app.ui.backup.backupRowState
import com.nutritrack.app.ui.backup.rememberBackupFileActions
import com.nutritrack.app.ui.coach.CoachSettings
import com.nutritrack.app.ui.coach.coachRowState
import com.nutritrack.app.ui.coach.coachScreens
import com.nutritrack.app.ui.devices.Devices
import com.nutritrack.app.ui.devices.deviceScreens
import com.nutritrack.app.ui.devices.devicesRow
import com.nutritrack.app.ui.devices.privacySyncState
import com.nutritrack.app.ui.coach.privacyCoachState
import com.nutritrack.app.ui.crash.CrashReportRoute
import com.nutritrack.app.ui.export.ExportRange
import com.nutritrack.app.ui.export.ExportScreen
import com.nutritrack.app.ui.export.rememberFileSharer
import com.nutritrack.app.ui.fooddb.FoodDatabasesRowState
import com.nutritrack.app.ui.fooddb.FoodDatabasesScreen
import com.nutritrack.app.ui.fooddb.FoodDatabasesState
import com.nutritrack.app.ui.fooddb.foodDatabasesRowState
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.goals.GoalsScreen
import com.nutritrack.app.ui.navigation.MoreGraph
import com.nutritrack.app.ui.navigation.leave
import com.nutritrack.app.ui.privacy.PrivacyScreen
import com.nutritrack.app.ui.privacy.PrivacyState
import com.nutritrack.app.ui.privacy.privacyRowState
import com.nutritrack.app.ui.reminders.RemindersScreen
import com.nutritrack.app.ui.reminders.rememberNotificationAccess
import com.nutritrack.app.ui.reminders.remindersRowState
import com.nutritrack.app.ui.settings.SettingsRoute
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.app.FoodMode
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.packs.PackActivity
import com.nutritrack.shared.reminder.ReminderSettings
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable

/** The first screen of the More tab. */
@Serializable
data object MoreHome

/** More → Goals. Also opened from the Diary's "Set a goal" line (see `NutriAppShell`). */
@Serializable
data object Goals

/** More → Backup. */
@Serializable
data object Backup

/** More → About. */
@Serializable
data object About

/** More → Food databases: online search or offline only, and the databases to download. */
@Serializable
data object FoodDatabases

@Serializable
data object Settings

/** More → Backup and export → Export CSV. */
@Serializable
data object ExportCsv

/** More → About → Last crash report. */
@Serializable
data object CrashReportDestination

/** More → Reminders. */
@Serializable
data object Reminders

/** More → Privacy: what leaves the phone, and the requests sent since the app started. */
@Serializable
data object Privacy

/** More → About → Open-source licences. */
@Serializable
data object Licences

/** The licence text of one library, by its place in the list ([LICENCE_OF_FONT]: the font). */
@Serializable
data class LicenceOf(val library: Int)

/** Every screen of the More tab. */
fun NavGraphBuilder.moreGraph(navController: NavHostController) {
    navigation<MoreGraph>(startDestination = MoreHome) {
        composable<MoreHome> {
            MoreHomeRoute(
                onGoals = { navController.navigate(Goals) },
                onBackup = { navController.navigate(Backup) },
                onFoodDatabases = { navController.navigate(FoodDatabases) },
                onAbout = { navController.navigate(About) },
                onSettings = { navController.navigate(Settings) },
                onPrivacy = { navController.navigate(Privacy) },
                onReminders = { navController.navigate(Reminders) },
                onCoach = { navController.navigate(CoachSettings) },
                onDevices = { navController.navigate(Devices) },
            )
        }
        coachScreens(navController, onFoodDatabases = { navController.navigate(FoodDatabases) })
        deviceScreens(navController, onFoodDatabases = { navController.navigate(FoodDatabases) })
        composable<Reminders> { entry -> RemindersRoute(onBack = { navController.leave(entry) }) }
        composable<Privacy> { entry ->
            PrivacyRoute(
                onBack = { navController.leave(entry) },
                onCoach = { navController.navigate(CoachSettings) },
                onDevices = { navController.navigate(Devices) },
                onFoodDatabases = { navController.navigate(FoodDatabases) },
                onBackup = { navController.navigate(Backup) },
            )
        }
        composable<Settings> { entry -> SettingsRoute(onBack = { navController.leave(entry) }) }
        composable<Goals> { entry -> GoalsScreen(onBack = { navController.leave(entry) }) }
        composable<Backup> { entry ->
            BackupRoute(onBack = { navController.leave(entry) }, onExport = { navController.navigate(ExportCsv) })
        }
        composable<ExportCsv> { entry -> ExportRoute(onBack = { navController.leave(entry) }) }
        composable<About> { entry ->
            AboutRoute(
                onBack = { navController.leave(entry) },
                onLicences = { navController.navigate(Licences) },
                onCrashReport = { navController.navigate(CrashReportDestination) },
            )
        }
        composable<Licences> { entry ->
            LicencesRoute(onBack = { navController.leave(entry) }, onOpen = { navController.navigate(LicenceOf(it)) })
        }
        composable<LicenceOf> { entry -> LicenceTextRoute(entry.toRoute<LicenceOf>().library, onBack = { navController.leave(entry) }) }
        composable<CrashReportDestination> { entry ->
            CrashReportRoute(LocalAppCore.current, onBack = { navController.leave(entry) })
        }
        composable<FoodDatabases> { entry -> FoodDatabasesRoute(onBack = { navController.leave(entry) }) }
    }
}

/**
 * [MoreScreen] with its state: the calorie goal and the food mode (reloaded after every data change), the packs on
 * the phone and the backup state.
 */
@Composable
private fun MoreHomeRoute(
    onGoals: () -> Unit,
    onBackup: () -> Unit,
    onFoodDatabases: () -> Unit,
    onAbout: () -> Unit,
    onSettings: () -> Unit,
    onPrivacy: () -> Unit,
    onReminders: () -> Unit,
    onCoach: () -> Unit,
    onDevices: () -> Unit,
) {
    val app = LocalAppCore.current
    val status by app.p2.collectAsState()
    val dataVersion by rememberDataVersion()
    val reminderSettings by produceState<ReminderSettings?>(null, dataVersion) { value = app.io { reminders.settings() } }
    val unit by produceState(DisplayUnit.G, dataVersion) { value = app.io { profiles.get().displayUnit } }
    val language = stringResource(if (stringResource(Res.string.locale_tag) == "ru") Res.string.welcome_language_ru else Res.string.welcome_language_en)
    val units = stringResource(if (unit == DisplayUnit.OZ) Res.string.settings_units_ounces_short else Res.string.settings_units_grams_short)
    val goalKcal by produceState<Double?>(null, dataVersion) {
        value = app.io { goals.forDate(diary.today())?.kcal }
    }
    val foodMode by produceState(FoodMode.ONLINE, dataVersion) { value = app.io { appState.get().foodMode } }
    val directLookup by produceState(false, dataVersion) { value = app.io { directLookup.available && appState.get().directLookup } }
    val packState by app.core.packs.state.collectAsState()
    // Read again: a notice is only shown for a day.
    LaunchedEffect(Unit) { app.io { appStatus.refresh() } }
    val appStatus by app.core.appStatus.state.collectAsState()
    LaunchedEffect(Unit) { app.backup.refresh() }
    val backupState = app.backup.state
    MoreScreen(
        state = MoreRowsState(
            goalKcal = goalKcal,
            backupState = backupRowState(backupState),
            backupFailed = backupState.failed,
            foodDatabases = foodDatabasesRowState(FoodDatabasesRowState(foodMode, app.core.hasServer, packState.installedCount)),
            appVersion = app.appVersion,
            settings = stringResource(Res.string.more_settings_state, language, units),
            privacy = privacyRowState(
                PrivacyState.sendsToServer(foodMode, app.core.hasServer), relay = status.coaching, sync = status.sync.on, direct = directLookup,
            ),
            reminders = remindersRowState(reminderSettings),
            coach = if (app.core.hasServer || status.identity != null) coachRowState(status) else null,
            devices = if (app.core.hasServer || status.sync.any) devicesRow(status) else null,
            appStatus = appStatus,
        ),
        onGoals = onGoals,
        onBackup = onBackup,
        onFoodDatabases = onFoodDatabases,
        onAbout = onAbout,
        onSettings = onSettings,
        onPrivacy = onPrivacy,
        onReminders = onReminders,
        onCoach = onCoach,
        onDevices = onDevices,
        onOpenStore = rememberOpenStore(),
        onDismissUpdate = { app.scope.launch { app.io { this.appStatus.dismissUpdate() } } },
    )
}

/** [RemindersScreen]: every change is stored, then the alarms are set again. */
@Composable
private fun RemindersRoute(onBack: () -> Unit) {
    val app = LocalAppCore.current
    val dataVersion by rememberDataVersion()
    val settings by produceState<ReminderSettings?>(null, dataVersion) { value = app.io { reminders.settings() } }
    val access = rememberNotificationAccess()
    val shown = settings ?: return
    RemindersScreen(
        settings = shown,
        notificationsEnabled = access.enabled,
        onBack = onBack,
        onChange = { reminder -> app.write({ reminders.set(reminder) }) },
        onEnable = { if (!access.enabled) access.request() },
        onSkipLogged = { skip -> app.write({ reminders.setSkipLogged(skip) }) },
        onOpenNotificationSettings = access::openSettings,
    )
}

/** [PrivacyScreen] with the food mode, the backup state and the request log of `NutriCore`. */
@Composable
private fun PrivacyRoute(
    onBack: () -> Unit,
    onCoach: () -> Unit,
    onDevices: () -> Unit,
    onFoodDatabases: () -> Unit,
    onBackup: () -> Unit,
) {
    val app = LocalAppCore.current
    val dataVersion by rememberDataVersion()
    val mode by produceState<FoodMode?>(null, dataVersion) { value = app.io { appState.get().foodMode } }
    val directLookup by produceState<Boolean?>(null, dataVersion) { value = app.io { appState.get().directLookup } }
    val scope = rememberCoroutineScope()
    val requests by app.core.requestLog.requests.collectAsState()
    val status by app.p2.collectAsState()
    LaunchedEffect(Unit) { app.backup.refresh() }
    val shownMode = mode ?: return
    PrivacyScreen(
        state = PrivacyState(
            sendsToServer = PrivacyState.sendsToServer(shownMode, app.core.hasServer),
            hasServer = app.core.hasServer,
            packMirror = app.core.hasPackMirror,
            directLookup = directLookup.takeIf { app.core.directLookup.available },
            backupState = backupRowState(app.backup.state),
            requests = requests,
            coach = if (app.core.hasServer) privacyCoachState(status) else null,
            relay = status.coaching,
            sync = if (app.core.hasServer || status.sync.any) privacySyncState(status) else null,
            phonesLinked = status.sync.on,
            policyUrl = policyUrl(app),
        ),
        onBack = onBack,
        onFoodDatabases = onFoodDatabases,
        onBackup = onBackup,
        onClearLog = app.core.requestLog::clear,
        onCoach = onCoach,
        onDevices = onDevices,
        onDirectLookup = { on ->
            scope.launch {
                app.io { appState.setDirectLookup(on) }
                app.changed()
            }
        },
    )
}

/** After this long the screen looks at the server by itself when it is opened (online mode only). */
private val MANIFEST_MAX_AGE = 24.hours

/**
 * [FoodDatabasesScreen] wired to the domain: the mode is in the app state, the packs in `NutriCore.packs`, and the
 * installs run through `AppCore.packDownloads`, so they go on when the screen is left.
 */
@Composable
private fun FoodDatabasesRoute(onBack: () -> Unit) {
    val app = LocalAppCore.current
    val scope = rememberCoroutineScope()
    val dataVersion by rememberDataVersion()
    val mode by produceState<FoodMode?>(null, dataVersion) { value = app.io { appState.get().foodMode } }
    val packState by app.core.packs.state.collectAsState()

    // Opening the screen in online mode looks for new versions, at most once a day; "Check for updates" does it now.
    LaunchedEffect(mode) {
        if (mode != FoodMode.ONLINE || !app.core.hasServer) return@LaunchedEffect
        val checkedAt = app.io { packs.refresh().checkedAt }
        if (checkedAt == null || Clock.System.now() - checkedAt > MANIFEST_MAX_AGE) app.core.packs.checkForUpdates()
    }

    val shownMode = mode ?: return
    FoodDatabasesScreen(
        state = FoodDatabasesState.of(shownMode, app.core.hasServer, packState),
        onBack = onBack,
        onMode = { target ->
            // Offline-only: nothing may use the network from now on, a running download included.
            if (target == FoodMode.OFFLINE_ONLY) app.packDownloads.cancelAll()
            app.write({ setFoodMode(target) })
        },
        onDownload = { kind -> app.packDownloads.start(kind, packState.of(kind).wifiOnly) },
        onCancel = { kind -> app.packDownloads.cancel(kind) },
        onDelete = { kind ->
            app.packDownloads.cancel(kind)
            // In the app scope: leaving the screen must not stop a delete half-way through its clean-up.
            app.scope.launch {
                app.core.packs.remove(kind)
                app.changed()
            }
        },
        onWifiOnly = { kind, wifiOnly ->
            val requeue = FoodDatabasesState.requeueOnWifiOnly(packState.of(kind).activity)
            scope.launch {
                app.io { packs.setWifiOnly(kind, wifiOnly) }
                // A download that waits or runs goes on under the network rule the user has just chosen: turning
                // "Wi-Fi only" on stops it on mobile data. What has arrived is kept.
                if (requeue) app.packDownloads.start(kind, wifiOnly)
            }
        },
        onCheck = { scope.launch { app.core.packs.checkForUpdates() } },
        banner = { UpdateRequiredBanner() },
    )
}

/** [BackupScreen] wired to the app's [BackupController] and the system file picker. */
@Composable
private fun BackupRoute(onBack: () -> Unit, onExport: () -> Unit) {
    val backup = LocalAppCore.current.backup
    val scope = rememberCoroutineScope()
    val files = rememberBackupFileActions(onOpened = backup::openFile, onSaved = backup::copySaved)
    LaunchedEffect(Unit) { backup.refresh() }
    BackupScreen(
        state = backup.state,
        onBack = onBack,
        onBackUpNow = backup::backUpNow,
        onSaveCopy = {
            scope.launch {
                val bytes = backup.exportCopy()
                files.save(BackupController.copyFileName(Clock.System.now()), bytes)
            }
        },
        onRestoreFile = files::open,
        onSnapshot = backup::chooseSnapshot,
        onConfirmRestore = backup::confirmRestore,
        onExport = onExport,
        onCancelRestore = backup::cancelRestore,
        onDismissOpenError = backup::dismissOpenError,
        onDoneShown = backup::consumeDone,
    )
}

/**
 * [ExportScreen] with its range (the last 30 days at first), the number of entries in it and the share sheet. The
 * file is built when Share is pressed, from the entries' snapshots.
 */
@Composable
private fun ExportRoute(onBack: () -> Unit) {
    val app = LocalAppCore.current
    val scope = rememberCoroutineScope()
    val sharer = rememberFileSharer()
    val quickAdd = stringResource(Res.string.diary_quick_add_name)
    val chooser = stringResource(Res.string.export_share)
    val start by produceState<Pair<LocalDate, LocalDate?>?>(null) { value = app.io { diary.today() to csvExport.firstDay() } }
    val (today, firstDay) = start ?: return
    var range by rememberSaveable(stateSaver = ExportRangeSaver) {
        mutableStateOf(ExportRange.of(ExportRange.Preset.LAST_30_DAYS, today, firstDay))
    }
    val count by produceState<Long?>(null, range) { value = null; value = app.io { csvExport.count(range.from, range.to) } }
    ExportScreen(
        range = range,
        selected = ExportRange.presetOf(range, today, firstDay),
        count = count,
        onBack = onBack,
        onPreset = { range = ExportRange.of(it, today, firstDay) },
        onRange = { range = it },
        onShare = {
            val shown = range
            scope.launch {
                val file = app.io { csvExport.export(shown.from, shown.to, quickAdd) }
                sharer.share(file.name, "text/csv", file.bytes, chooser)
            }
        },
    )
}

/** Keeps the range over a rotation: two ISO dates. */
private val ExportRangeSaver = androidx.compose.runtime.saveable.Saver<ExportRange, List<String>>(
    save = { listOf(it.from.toString(), it.to.toString()) },
    restore = { ExportRange(LocalDate.parse(it[0]), LocalDate.parse(it[1])) },
)

/** [AboutScreen] with the last crash report's row, when there is one. */
@Composable
private fun AboutRoute(onBack: () -> Unit, onLicences: () -> Unit, onCrashReport: () -> Unit) {
    val app = LocalAppCore.current
    val format = LocalFormatters.current
    val dataVersion by rememberDataVersion()
    val crashAt by produceState<kotlin.time.Instant?>(null, dataVersion) {
        value = withContext(Dispatchers.Default) { app.crashReports.latest()?.at }
    }
    val crashState = crashAt?.let { at ->
        val local = at.toLocalDateTime(TimeZone.currentSystemDefault())
        stringResource(Res.string.about_crash_state, format.dates.shortDate(local.date) + ", " + format.dates.time(local.time))
    }
    AboutScreen(
        version = app.appVersion,
        onBack = onBack,
        policyUrl = policyUrl(app),
        onLicences = onLicences,
        crashReportState = crashState,
        onCrashReport = onCrashReport,
        debugRows = app.debugTools?.let { tools -> { tools.AboutRows() } },
    )
}

/** The privacy policy in the app's language (`/privacy?lang=ru`); null in a build with no server. */
@Composable
private fun policyUrl(app: AppCore): String? {
    val lang = stringResource(Res.string.locale_tag)
    return app.core.privacyPolicyUrl?.let { "$it?lang=$lang" }
}

private const val LICENCE_OF_FONT = -1

/** The font's licence and the libraries of this build with theirs, read once per screen. */
private class Licensed(val font: LibraryLicence, val libraries: List<LibraryLicence>)

@Composable
private fun rememberLicensed(app: AppCore): Licensed? = produceState<Licensed?>(null) {
    value = withContext(Dispatchers.Default) {
        suspend fun text(name: String) = Res.readBytes("files/licences/$name.txt").decodeToString()
        // libsodium is inside the crypto bindings as machine code, so no build tool lists it.
        val sodium = LibraryLicence("libsodium", "", listOf(LicenceText("ISC License", text("libsodium-isc"))))
        Licensed(
            font = LibraryLicence("Inter", "", listOf(LicenceText("SIL Open Font License 1.1", text("inter-ofl")))),
            libraries = (app.libraryLicences()?.let(LibraryLicences::parse).orEmpty() + sodium)
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }),
        )
    }
}.value

@Composable
private fun LicencesRoute(onBack: () -> Unit, onOpen: (Int) -> Unit) {
    val licensed = rememberLicensed(LocalAppCore.current) ?: return
    LicencesScreen(
        font = licensed.font,
        libraries = licensed.libraries,
        onBack = onBack,
        onOpen = { onOpen(if (it === licensed.font) LICENCE_OF_FONT else licensed.libraries.indexOf(it)) },
    )
}

@Composable
private fun LicenceTextRoute(library: Int, onBack: () -> Unit) {
    val licensed = rememberLicensed(LocalAppCore.current) ?: return
    LicenceTextScreen(if (library == LICENCE_OF_FONT) licensed.font else licensed.libraries.getOrNull(library) ?: return, onBack)
}
