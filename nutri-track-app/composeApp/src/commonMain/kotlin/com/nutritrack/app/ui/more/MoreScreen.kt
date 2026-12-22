package com.nutritrack.app.ui.more

import com.nutritrack.shared.net.AppStatus
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.more_about
import com.nutritrack.app.resources.more_about_state
import com.nutritrack.app.resources.more_coach
import com.nutritrack.app.resources.more_backup
import com.nutritrack.app.resources.more_devices
import com.nutritrack.app.resources.more_food_databases
import com.nutritrack.app.resources.more_goals
import com.nutritrack.app.resources.more_goals_not_set
import com.nutritrack.app.resources.more_privacy
import com.nutritrack.app.resources.more_reminders
import com.nutritrack.app.resources.more_settings
import com.nutritrack.app.resources.nav_more
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.devices.DevicesRow
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme

/**
 * What the More rows show. [goalKcal] null = no calorie goal; [backupState] is `backupRowState(...)`;
 * [foodDatabases] is `foodDatabasesRowState(...)`, e.g. "Online · 1 pack on this phone"; [settings] e.g.
 * "English · grams".
 */
data class MoreRowsState(
    val goalKcal: Double?,
    val backupState: String,
    val backupFailed: Boolean,
    val foodDatabases: String,
    val appVersion: String,
    val settings: String = "",
    val privacy: String = "",
    val reminders: String = "",
    /** "Coach and sharing" state line; null hides the row (a build with no server). */
    val coach: String? = null,
    /** "Devices and sync"; null hides the row (a build with no server where nothing is linked). */
    val devices: DevicesRow? = null,
    /** What the server said about this version: an update it needs or offers, and its notice. */
    val appStatus: AppStatus = AppStatus(),
)

/**
 * The More tab (UX foundation 2.3, 8.2): one row per section, each with a state line so the user sees the state
 * without opening it. Only sections that work are listed.
 * A failed backup is shown on its row in the `error` colour (a failed operation), never as a pop-up.
 */
@Composable
fun MoreScreen(
    state: MoreRowsState,
    onGoals: () -> Unit,
    onBackup: () -> Unit,
    onFoodDatabases: () -> Unit,
    onAbout: () -> Unit,
    modifier: Modifier = Modifier,
    onSettings: () -> Unit = {},
    onPrivacy: () -> Unit = {},
    onReminders: () -> Unit = {},
    onCoach: () -> Unit = {},
    onDevices: () -> Unit = {},
    onOpenStore: () -> Unit = {},
    onDismissUpdate: () -> Unit = {},
) {
    val format = LocalFormatters.current
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.nav_more)) },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        LazyColumn(contentPadding = innerPadding) {
            if (state.appStatus.updateRequired) {
                item { UpdateRequiredCard(onOpenStore, Modifier.padding(16.dp)) }
            }
            noticeText(state.appStatus.noticeKey)?.let { notice ->
                item { ListItem(headlineContent = { Text(stringResource(notice), style = MaterialTheme.typography.bodyMedium) }) }
            }
            if (state.appStatus.updateAvailable) {
                item { UpdateAvailableRow(onOpenStore, onDismissUpdate) }
            }
            item {
                MoreRow(
                    title = stringResource(Res.string.more_goals),
                    state = state.goalKcal?.let { format.kcalWithUnit(it) }
                        ?: stringResource(Res.string.more_goals_not_set),
                    onClick = onGoals,
                )
            }
            item {
                MoreRow(
                    title = stringResource(Res.string.more_backup),
                    state = state.backupState,
                    failed = state.backupFailed,
                    onClick = onBackup,
                )
            }
            item {
                MoreRow(
                    title = stringResource(Res.string.more_food_databases),
                    state = state.foodDatabases,
                    onClick = onFoodDatabases,
                )
            }
            item {
                MoreRow(
                    title = stringResource(Res.string.more_reminders),
                    state = state.reminders,
                    onClick = onReminders,
                )
            }
            if (state.coach != null) {
                item {
                    MoreRow(
                        title = stringResource(Res.string.more_coach),
                        state = state.coach,
                        onClick = onCoach,
                    )
                }
            }
            if (state.devices != null) {
                item {
                    MoreRow(
                        title = stringResource(Res.string.more_devices),
                        state = state.devices.text,
                        failed = state.devices.problem,
                        onClick = onDevices,
                    )
                }
            }
            item {
                MoreRow(
                    title = stringResource(Res.string.more_privacy),
                    state = state.privacy,
                    onClick = onPrivacy,
                )
            }
            item {
                MoreRow(
                    title = stringResource(Res.string.more_settings),
                    state = state.settings,
                    onClick = onSettings,
                )
            }
            item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
            item {
                MoreRow(
                    title = stringResource(Res.string.more_about),
                    state = stringResource(Res.string.more_about_state, state.appVersion),
                    onClick = onAbout,
                )
            }
        }
    }
}

/** A section row: title and its state line, read as one item. */
@Composable
private fun MoreRow(title: String, state: String, onClick: () -> Unit, failed: Boolean = false) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = {
            Text(
                state,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@FoundationPreviews
@Composable
private fun MoreScreenPreview() = NutriTheme {
    MoreScreen(
        state = MoreRowsState(
            goalKcal = 2000.0,
            backupState = "Automatic · this phone only",
            backupFailed = false,
            foodDatabases = "Online · 1 pack on this phone",
            appVersion = "0.1",
            settings = "English · grams",
            privacy = "Food search: the NutriTrack server only",
            reminders = "Lunch, dinner",
            devices = DevicesRow("Linked phones: 1", problem = false),
        ),
        onGoals = {},
        onBackup = {},
        onFoodDatabases = {},
        onAbout = {},
    )
}
