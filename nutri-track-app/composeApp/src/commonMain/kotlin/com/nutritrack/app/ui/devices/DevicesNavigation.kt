package com.nutritrack.app.ui.devices

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.nutritrack.app.core.LinkCodeUi
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.coach_turn_off_unreachable
import com.nutritrack.app.resources.devices_removed_snack
import com.nutritrack.app.resources.devices_stop_offline
import com.nutritrack.app.resources.devices_stopped
import com.nutritrack.app.ui.coach.CoachSettings
import com.nutritrack.app.ui.coach.dateOf
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.more.UpdateRequiredBanner
import com.nutritrack.app.ui.navigation.leave
import com.nutritrack.app.ui.text.getString
import com.nutritrack.shared.p2.P2Devices
import com.nutritrack.shared.p2.P2Service
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable

/** More → Devices and sync. */
@Serializable
data object Devices

/** What the server will see, before the first use (UX 6.3). [thisIsNew]: goes on to the code, otherwise to the scanner. */
@Serializable
data class TurnOnSync(val thisIsNew: Boolean)

/** The new phone's code. */
@Serializable
data object ShowLinkCode

/** The screen lock, the scanner, the names and the result: one destination, so that nothing leads past the lock. */
@Serializable
data object LinkPhone

/** While the code is on the screen the phone asks this often whether the other one has scanned it. */
private val CODE_POLL = 3.seconds

/**
 * Device sync (UX 6.3, 6.5; P2-DESIGN.md §7), inside the More graph. [onFoodDatabases] opens Food databases (the
 * offline-only switch).
 */
fun NavGraphBuilder.deviceScreens(navController: NavHostController, onFoodDatabases: () -> Unit) {
    composable<Devices> { entry ->
        DevicesRoute(
            onBack = { navController.leave(entry) },
            onShowCode = { navController.navigate(TurnOnSync(thisIsNew = true)) },
            onLink = { linked -> navController.navigate(if (linked) LinkPhone else TurnOnSync(thisIsNew = false)) },
            onFoodDatabases = onFoodDatabases,
            onCoach = { navController.navigate(CoachSettings) },
        )
    }
    composable<TurnOnSync> { entry ->
        val thisIsNew = entry.toRoute<TurnOnSync>().thisIsNew
        TurnOnSyncScreen(
            onTurnOn = { navController.navigate(if (thisIsNew) ShowLinkCode else LinkPhone) { popUpTo<Devices>() } },
            onNotNow = { navController.leave(entry) },
        )
    }
    composable<ShowLinkCode> { entry ->
        LinkCodeRoute(onBack = { navController.leave(entry) }, onFoodDatabases = onFoodDatabases)
    }
    composable<LinkPhone> { entry ->
        LinkPhoneRoute(onBack = { navController.leave(entry) }, onFoodDatabases = onFoodDatabases)
    }
}

private fun Formatters.dateAndTime(ms: Long): String {
    val time = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault()).time
    return "${dateOf(ms)}, ${dates.time(time)}"
}

@Composable
private fun DevicesRoute(onBack: () -> Unit, onShowCode: () -> Unit, onLink: (Boolean) -> Unit, onFoodDatabases: () -> Unit, onCoach: () -> Unit) {
    val app = LocalAppCore.current
    val host = LocalSnackbarHostState.current
    val format = LocalFormatters.current
    val status by app.p2.collectAsState()
    var busy by remember { mutableStateOf(false) }
    // What the other phones sent meanwhile; without a linked phone nothing is asked.
    LaunchedEffect(Unit) { app.pollRelay() }
    val sync = status.sync

    fun act(block: suspend P2Service.() -> String?) {
        busy = true
        app.scope.launch {
            val said = withContext(Dispatchers.Default) { app.core.p2.block() }
            app.changed()
            busy = false
            if (said != null) host.showSnackbar(said)
        }
    }
    DevicesScreen(
        state = DevicesState(
            devices = sync.devices.map {
                DeviceRow(it.deviceId, it.name, format.dateOf(it.addedAt), it.lastActiveAt?.let { at -> format.dateAndTime(at) }, it.reachable)
            },
            ownName = sync.ownName,
            removedOn = sync.removedAt?.let { format.dateOf(it) },
            linkLost = sync.linkLost,
            problem = sync.problem,
            offlineOnly = status.offlineOnly,
            coaching = status.identity != null,
            canAdd = sync.devices.size < P2Devices.MAX_OTHERS,
            busy = busy,
        ),
        onBack = onBack,
        onShowCode = onShowCode,
        onLink = { onLink(sync.on) },
        onRename = { id, name -> app.write({ p2.devices.rename(id, name) }) },
        onRemove = { device ->
            act {
                removeDevice(device.id)
                getString(Res.string.devices_removed_snack, device.name)
            }
        },
        onStop = {
            act {
                getString(
                    when (stopDeviceSync()) {
                        P2Service.TurnOffResult.DONE -> Res.string.devices_stopped
                        P2Service.TurnOffResult.OFFLINE_ONLY -> Res.string.devices_stop_offline
                        P2Service.TurnOffResult.UNREACHABLE -> Res.string.coach_turn_off_unreachable
                    },
                )
            }
        },
        onDismissRemoved = { act { dismissRemoved(); null } },
        onDismissLost = { app.write({ p2.devices.dismissLinkLost() }) },
        onFoodDatabases = onFoodDatabases,
        onCoach = onCoach,
        banner = { UpdateRequiredBanner() },
    )
}

/** [LinkCodeScreen] with `AppCore.linkCode`, which keeps the code over a rotation and ends it when the screen is left. */
@Composable
private fun LinkCodeRoute(onBack: () -> Unit, onFoodDatabases: () -> Unit) {
    val controller = LocalAppCore.current.linkCode
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by controller.state.collectAsState()
    LaunchedEffect(controller) { controller.open() }
    OnLeave(controller::close)
    LaunchedEffect(controller, state is LinkCodeUi.Ready) {
        if (state !is LinkCodeUi.Ready) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                controller.poll()
                delay(CODE_POLL)
            }
        }
    }
    LinkCodeScreen(state, onBack = onBack, onNewCode = controller::newCode, onFoodDatabases = onFoodDatabases, onDone = onBack)
}
