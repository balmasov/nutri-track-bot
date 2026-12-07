package com.nutritrack.app.ui.more

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.ui.backup.BackupController
import com.nutritrack.app.ui.backup.BackupScreen
import com.nutritrack.app.ui.backup.backupRowState
import com.nutritrack.app.ui.backup.rememberBackupFileActions
import com.nutritrack.app.ui.goals.GoalsScreen
import com.nutritrack.app.ui.navigation.MoreGraph
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.time.Clock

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

/** Every screen of the More tab. */
fun NavGraphBuilder.moreGraph(navController: NavHostController) {
    navigation<MoreGraph>(startDestination = MoreHome) {
        composable<MoreHome> {
            MoreHomeRoute(
                onGoals = { navController.navigate(Goals) },
                onBackup = { navController.navigate(Backup) },
                onAbout = { navController.navigate(About) },
            )
        }
        composable<Goals> { GoalsScreen(onBack = { navController.popBackStack() }) }
        composable<Backup> { BackupRoute(onBack = { navController.popBackStack() }) }
        composable<About> { AboutScreen(onBack = { navController.popBackStack() }) }
    }
}

/** [MoreScreen] with its state: the calorie goal (reloaded after every data change) and the backup state. */
@Composable
private fun MoreHomeRoute(onGoals: () -> Unit, onBackup: () -> Unit, onAbout: () -> Unit) {
    val app = LocalAppCore.current
    val dataVersion by rememberDataVersion()
    val goalKcal by produceState<Double?>(null, dataVersion) {
        value = app.io { goals.get()?.kcal }
    }
    LaunchedEffect(Unit) { app.backup.refresh() }
    val backupState = app.backup.state
    MoreScreen(
        state = MoreRowsState(
            goalKcal = goalKcal,
            backupState = backupRowState(backupState),
            backupFailed = backupState.failed,
            appVersion = APP_VERSION,
        ),
        onGoals = onGoals,
        onBackup = onBackup,
        onAbout = onAbout,
    )
}

/** [BackupScreen] wired to the app's [BackupController] and the system file picker. */
@Composable
private fun BackupRoute(onBack: () -> Unit) {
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
        onCancelRestore = backup::cancelRestore,
        onDismissOpenError = backup::dismissOpenError,
        onDoneShown = backup::consumeDone,
    )
}
