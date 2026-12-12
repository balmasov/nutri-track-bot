package com.nutritrack.app.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import com.nutritrack.app.ui.backup.BackupController
import com.nutritrack.app.ui.onboarding.FirstRunController
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.backup.AutomaticBackup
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
 */
class AppCore(val core: NutriCore, automaticBackup: AutomaticBackup) {
    /** Outlives every screen; cancelled only with the process. */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _changes = MutableStateFlow(0L)

    /** Increases after every change of user data. Screens key their loading on it. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    val firstRun = FirstRunController(core, scope)

    val backup = BackupController(automaticBackup, core.backup, scope, onRestored = {
        // Not changed(): its firstRun.refresh() could finish after restored() and show Welcome again.
        _changes.update { it + 1 }
        firstRun.restored()
    })

    init {
        scope.launch {
            runCatching { backup.restoreSystemCopyIfEmpty() }
            firstRun.refresh()
            changed()
        }
    }

    /** Tell the screens that user data changed (after a log, an edit, a delete, an undo, a restore). */
    fun changed() {
        _changes.update { it + 1 }
        // The first-log and goal cards depend on whether the diary has entries.
        firstRun.refresh()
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
