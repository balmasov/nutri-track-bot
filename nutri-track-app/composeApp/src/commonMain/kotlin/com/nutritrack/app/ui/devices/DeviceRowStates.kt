package com.nutritrack.app.ui.devices

import androidx.compose.runtime.Composable
import com.nutritrack.app.core.P2Status
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.more_devices_gone
import com.nutritrack.app.resources.more_devices_lost
import com.nutritrack.app.resources.more_devices_off
import com.nutritrack.app.resources.more_devices_on
import com.nutritrack.app.resources.more_devices_paused
import com.nutritrack.app.resources.more_devices_problem
import com.nutritrack.app.resources.more_devices_removed
import com.nutritrack.app.resources.privacy_sync_on
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.stringResource

/** The state line of "Devices and sync" in More; [problem]: shown in the colour of a failed operation. */
data class DevicesRow(val text: String, val problem: Boolean)

@Composable
fun devicesRow(p2: P2Status): DevicesRow {
    val sync = p2.sync
    return when {
        sync.removedAt != null -> DevicesRow(stringResource(Res.string.more_devices_removed), true)
        sync.linkLost -> DevicesRow(stringResource(Res.string.more_devices_lost), true)
        !sync.on -> DevicesRow(stringResource(Res.string.more_devices_off), false)
        sync.problem != null -> DevicesRow(stringResource(Res.string.more_devices_problem), true)
        // The user's own choice, not a failure.
        p2.offlineOnly -> DevicesRow(stringResource(Res.string.more_devices_paused), false)
        sync.devices.any { !it.reachable } -> DevicesRow(stringResource(Res.string.more_devices_gone), true)
        else -> DevicesRow(stringResource(Res.string.more_devices_on, LocalFormatters.current.numbers.whole(sync.devices.size.toDouble())), false)
    }
}

/** Privacy's line: on (and through what), or why not. */
@Composable
fun privacySyncState(p2: P2Status): String {
    val works = p2.sync.on && p2.sync.problem == null && p2.sync.devices.any { it.reachable } && !p2.offlineOnly
    return if (works) stringResource(Res.string.privacy_sync_on) else devicesRow(p2).text
}
