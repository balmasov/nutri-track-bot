package com.nutritrack.app.ui.coach

import com.nutritrack.app.ui.more.UpdateRequiredBanner
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.DeviceSync
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.coach_ready
import com.nutritrack.app.resources.coach_turn_off_offline
import com.nutritrack.app.resources.coach_turn_off_unreachable
import com.nutritrack.app.resources.coach_turned_off
import com.nutritrack.app.resources.devices_problem_keys
import com.nutritrack.app.resources.phrase_copied
import com.nutritrack.app.resources.phrase_file_name
import com.nutritrack.app.resources.phrase_file_text
import com.nutritrack.app.resources.phrase_saved
import com.nutritrack.app.resources.phrase_title
import com.nutritrack.app.resources.recheck_ok
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.export.rememberFileSaver
import com.nutritrack.app.ui.export.rememberSecretCopier
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.navigation.leave
import com.nutritrack.app.ui.navigation.replaceWith
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.P2Service
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.nutritrack.shared.p2.ContactRole
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** More → Coach and sharing. */
@Serializable
data object CoachSettings

/** "Turn on coach features" (UX 6.3). */
@Serializable
data object TurnOnCoach

/** The 12 words. [setup]: part of turning on, followed by the confirm step; otherwise "see the words again". */
@Serializable
data class RecoveryPhrase(val setup: Boolean)

/** Three words asked back. [setup]: part of turning on; otherwise the occasional re-check. */
@Serializable
data class ConfirmPhrase(val setup: Boolean)

/** The name students see. [setup]: the last step of turning on, which turns coach mode on. */
@Serializable
data class CoachName(val setup: Boolean)

/** The recovery phrase entered after a restore. */
@Serializable
data object RestorePhrase

/**
 * The coach screens, inside the More graph. [onFoodDatabases] opens Food databases (the offline-only switch).
 * Turning on goes Turn on → phrase → confirm three words → name; coach mode (and with it the Students tab) is set
 * only at the end, so a phrase that was never confirmed never leaves a coach without a way back (UX 6.5).
 */
fun NavGraphBuilder.coachScreens(navController: NavHostController, onFoodDatabases: () -> Unit) {
    composable<CoachSettings> { entry ->
        CoachSettingsRoute(
            onBack = { navController.leave(entry) },
            onTurnOn = { navController.navigate(TurnOnCoach) },
            onContinueSetup = { navController.navigate(RecoveryPhrase(setup = true)) },
            onName = { navController.navigate(CoachName(setup = false)) },
            onSeePhrase = { navController.navigate(RecoveryPhrase(setup = false)) },
            onFoodDatabases = onFoodDatabases,
            onScan = { navController.navigate(ScanInvite) },
            onEnterPhrase = { navController.navigate(RestorePhrase) },
            onOpenCoachDiary = { navController.navigate(CoachDiary) },
        )
    }
    composable<CoachDiary> { entry ->
        CoachDiaryRoute(
            onBack = { navController.leave(entry) },
            onCopy = { deviceId, what -> navController.navigate(CopyArgs.fromCoach(deviceId, what)) },
        )
    }
    composable<CopyFromCoach> { entry ->
        val route = entry.toRoute<CopyFromCoach>()
        CopyToDiaryRoute(
            deviceId = route.deviceId,
            role = ContactRole.COACH,
            what = CopyArgs.what(route.kind, route.date, route.meal, route.index),
            onDone = { navController.leave(entry) },
        )
    }
    composable<RestorePhrase> { entry ->
        RestorePhraseRoute(onBack = { navController.leave(entry) }, onDone = { navController.leave(entry) })
    }
    composable<ScanInvite> { entry ->
        ScanInviteScreen(
            onBack = { navController.leave(entry) },
            onInvite = { link -> navController.replaceWith(entry, AcceptInvite(link)) },
        )
    }
    composable<AcceptInvite> { entry ->
        AcceptInviteRoute(
            link = entry.toRoute<AcceptInvite>().link,
            onClose = { navController.leave(entry) },
            onFoodDatabases = onFoodDatabases,
        )
    }
    composable<TurnOnCoach> { entry ->
        val app = LocalAppCore.current
        val host = LocalSnackbarHostState.current
        TurnOnCoachScreen(
            onTurnOn = {
                app.scope.launch {
                    // A student who already has an identity keeps it (its phrase covers both roles).
                    // An identity whose keys cannot be used here is never replaced: back to Coach and sharing.
                    val confirmed = withContext(Dispatchers.Default) {
                        app.core.p2.identity.ensure(null)?.let { app.core.p2.identity.state()?.phraseConfirmed == true }
                    }
                    app.changed()
                    if (confirmed == null) {
                        navController.leave(entry)
                        // Only device sync used that identity, so Coach and sharing has no card about it.
                        if (app.p2.value.sync.problem == DeviceSync.Problem.KEYS) host.showSnackbar(getString(Res.string.devices_problem_keys))
                        return@launch
                    }
                    val next: Any = if (confirmed) CoachName(setup = true) else RecoveryPhrase(setup = true)
                    navController.replaceWith(entry, next)
                }
            },
            onNotNow = { navController.leave(entry) },
        )
    }
    composable<RecoveryPhrase> { entry ->
        val setup = entry.toRoute<RecoveryPhrase>().setup
        RecoveryPhraseRoute(
            onBack = { navController.leave(entry) },
            onNext = if (setup) ({ navController.navigate(ConfirmPhrase(setup = true)) }) else null,
        )
    }
    composable<ConfirmPhrase> { entry ->
        val setup = entry.toRoute<ConfirmPhrase>().setup
        ConfirmPhraseRoute(
            onBack = { navController.leave(entry) },
            onSeeAgain = { navController.navigate(RecoveryPhrase(setup = false)) },
            onConfirmed = {
                if (setup) navController.navigate(CoachName(setup = true)) { popUpTo<CoachSettings>() } else navController.leave(entry)
            },
            recheck = !setup,
        )
    }
    composable<CoachName> { entry ->
        val setup = entry.toRoute<CoachName>().setup
        val app = LocalAppCore.current
        val host = LocalSnackbarHostState.current
        val status by app.p2.collectAsState()
        CoachNameScreen(
            initial = status.identity?.displayName.orEmpty(),
            onBack = { navController.leave(entry) },
            onDone = { name ->
                app.scope.launch {
                    app.io {
                        p2.identity.setDisplayName(name)
                        if (setup) p2.identity.setCoachMode(true)
                    }
                    app.changed()
                    navController.leave(entry)
                    if (setup) host.showSnackbar(getString(Res.string.coach_ready))
                }
            },
        )
    }
}

/**
 * Three words asked back. [onConfirmed] runs after the phrase is marked confirmed; [recheck] also says "checked"
 * (the occasional re-check, which is reached from Coach and sharing and from the Students tab).
 */
@Composable
fun ConfirmPhraseRoute(onBack: () -> Unit, onSeeAgain: () -> Unit, onConfirmed: () -> Unit, recheck: Boolean) {
    val app = LocalAppCore.current
    val host = LocalSnackbarHostState.current
    var wrong by rememberSaveable { mutableStateOf(false) }
    val positions = rememberSaveable { (0 until 12).shuffled().take(3).sorted() }
    ConfirmPhraseScreen(
        positions = positions,
        wrong = wrong,
        onBack = onBack,
        onSeeAgain = onSeeAgain,
        onConfirm = { answers ->
            app.scope.launch {
                val ok = withContext(Dispatchers.Default) { app.core.p2.identity.confirmWords(answers) }
                if (!ok) {
                    wrong = true
                    return@launch
                }
                app.io { p2.identity.markPhraseConfirmed() }
                app.changed()
                onConfirmed()
                if (recheck) host.showSnackbar(getString(Res.string.recheck_ok))
            }
        },
    )
}

@Composable
private fun CoachSettingsRoute(
    onBack: () -> Unit,
    onTurnOn: () -> Unit,
    onContinueSetup: () -> Unit,
    onName: () -> Unit,
    onSeePhrase: () -> Unit,
    onFoodDatabases: () -> Unit,
    onScan: () -> Unit,
    onEnterPhrase: () -> Unit,
    onOpenCoachDiary: () -> Unit,
) {
    val app = LocalAppCore.current
    val host = LocalSnackbarHostState.current
    val format = LocalFormatters.current
    val status by app.p2.collectAsState()
    var busy by remember { mutableStateOf(false) }
    val identity = status.identity
    fun date(ms: Long?): String? = ms?.let {
        format.dates.shortDate(Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.currentSystemDefault()).date)
    }
    CoachSettingsScreen(
        state = CoachSettingsState(
            coachActive = status.coachActive,
            setupPending = status.setupPending,
            name = identity?.displayName.orEmpty(),
            since = date(identity?.createdAt),
            confirmedOn = date(identity?.phraseConfirmedAt),
            recheckOn = identity?.phraseRecheckOn ?: true,
            offlineOnly = status.offlineOnly,
            busy = busy,
            keysMissing = identity?.keysMissing == true,
            phonesLinked = status.sync.on && status.movedAt == null,
        ),
        onBack = onBack,
        onTurnOn = onTurnOn,
        onContinueSetup = onContinueSetup,
        onName = onName,
        onSeePhrase = onSeePhrase,
        onRecheck = { on -> app.write({ p2.identity.setRecheckOn(on) }) },
        onTurnOff = {
            busy = true
            app.scope.launch {
                val result = turnOff(app)
                busy = false
                host.showSnackbar(
                    getString(
                        when (result) {
                            P2Service.TurnOffResult.DONE -> Res.string.coach_turned_off
                            P2Service.TurnOffResult.OFFLINE_ONLY -> Res.string.coach_turn_off_offline
                            P2Service.TurnOffResult.UNREACHABLE -> Res.string.coach_turn_off_unreachable
                        },
                    ),
                )
            }
        },
        onFoodDatabases = onFoodDatabases,
        studentPart = { StudentPartRoute(onScan = onScan, onFoodDatabases = onFoodDatabases, onOpenCoachDiary = onOpenCoachDiary) },
        onEnterPhrase = onEnterPhrase,
        banner = {
            UpdateRequiredBanner()
            MovedCardRoute(androidx.compose.ui.Modifier.padding(16.dp))
        },
        onWithoutPhrase = {
            busy = true
            app.scope.launch {
                withContext(Dispatchers.Default) { app.core.p2.withoutPhrase() }
                app.changed()
                busy = false
            }
        },
    )
}

private suspend fun turnOff(app: AppCore): P2Service.TurnOffResult {
    val result = withContext(Dispatchers.Default) { app.core.p2.turnOff() }
    app.changed()
    return result
}

/** The words with Copy (marked sensitive) and Save as file (text, where the user picks). */
@Composable
fun RecoveryPhraseRoute(onBack: () -> Unit, onNext: (() -> Unit)?) {
    val app = LocalAppCore.current
    val host = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val copier = rememberSecretCopier()
    val saver = rememberFileSaver("text/plain") { ok -> if (ok) scope.launch { host.showSnackbar(getString(Res.string.phrase_saved)) } }
    val words by produceState<List<String>?>(null) { value = withContext(Dispatchers.Default) { app.core.p2.identity.keys()?.phrase } }
    val shown = words ?: return
    val label = stringResource(Res.string.phrase_title)
    val fileName = stringResource(Res.string.phrase_file_name)
    val fileText = stringResource(Res.string.phrase_file_text, shown.joinToString(" "))
    RecoveryPhraseScreen(
        words = shown,
        onBack = onBack,
        onCopy = {
            copier.copy(label, shown.joinToString(" "))
            scope.launch { host.showSnackbar(getString(Res.string.phrase_copied)) }
        },
        onSaveFile = { saver.save(fileName, fileText.encodeToByteArray()) },
        onNext = onNext,
    )
}
