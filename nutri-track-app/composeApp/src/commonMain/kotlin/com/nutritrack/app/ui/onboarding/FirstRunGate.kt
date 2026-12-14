package com.nutritrack.app.ui.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.locale_tag
import com.nutritrack.app.ui.backup.BackupController
import com.nutritrack.app.ui.backup.RestoreDialogs
import com.nutritrack.app.ui.backup.rememberBackupFileActions
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.diary.model.DisplayUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/**
 * The first run for the UI: [stage] as Compose state, computed by [FirstRun] from `core.appState` and
 * `core.goals`; database work on [io].
 */
class FirstRunController(
    private val core: NutriCore,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.Default,
) {
    /** Null until the first [refresh] finished: show nothing (or the splash) until then. */
    var stage by mutableStateOf<FirstRunStage?>(null)
        private set

    /** The unit Welcome preselects: the profile's (grams until changed). */
    var unit by mutableStateOf(DisplayUnit.G)
        private set

    /** Call at start (after `AutomaticBackup.restoreSystemCopyIfEmpty`) and after an entry was logged or undone. */
    fun refresh() = update {}

    /** Welcome → Start. */
    fun start() = update { core.appState.markOnboarded() }

    fun changeUnit(unit: DisplayUnit) = update { core.profiles.setDisplayUnit(unit) }

    /** Stores the language override ("en" or "ru"); switching the UI itself is the platform's ([rememberAppLanguageSetter]). */
    fun changeLanguage(language: String) = update { core.profiles.setLanguage(language) }

    /** The goal card's Save. */
    fun saveGoal(kcal: Int) = update {
        core.goals.setKcal(kcal.toDouble())
        core.appState.markGoalPrompted()
    }

    /** The goal card's Skip: the summary keeps its "Set a goal" line. */
    fun skipGoal() = update { core.appState.markGoalPrompted() }

    /** A backup was restored from Welcome. */
    fun restored() = update { core.appState.markOnboarded() }

    private fun update(change: () -> Unit) {
        scope.launch {
            val (newStage, newUnit) = withContext(io) {
                change()
                val state = core.appState.get()
                FirstRun.stage(
                    onboarded = state.onboarded,
                    goalPrompted = state.goalPromptedAt != null,
                    hasGoal = core.goals.get()?.kcal != null,
                    hasAnyEntry = core.appState.hasAnyEntry(),
                ) to core.profiles.get().displayUnit
            }
            stage = newStage
            unit = newUnit
        }
    }
}

/**
 * Shows Welcome while the first run needs it, else [content]. "Restore from a backup" on Welcome opens the system
 * file picker, shows what the backup holds and restores after confirmation; create [backup] with
 * `onRestored = firstRun::restored`.
 */
@Composable
fun FirstRunGate(
    firstRun: FirstRunController,
    backup: BackupController,
    content: @Composable () -> Unit,
) {
    when (firstRun.stage) {
        null -> Unit
        FirstRunStage.WELCOME -> {
            val files = rememberBackupFileActions(onOpened = backup::openFile, onSaved = {})
            val switchLanguage = rememberAppLanguageSetter()
            WelcomeScreen(
                language = stringResource(Res.string.locale_tag),
                unit = firstRun.unit,
                onLanguageChange = {
                    firstRun.changeLanguage(it)
                    switchLanguage(it)
                },
                onUnitChange = firstRun::changeUnit,
                onStart = firstRun::start,
                onRestore = files::open,
            )
            RestoreDialogs(
                state = backup.state,
                onConfirm = backup::confirmRestore,
                onCancel = backup::cancelRestore,
                onDismissError = backup::dismissOpenError,
            )
        }
        else -> content()
    }
}

/**
 * Switches the UI language for this app ("en" or "ru"). Android 13 and later: the per-app language of the system
 * (the same setting as Settings → Apps → NutriTrack → Language); Android 8-12: AppCompat's app language, stored by
 * the app.
 */
@Composable
expect fun rememberAppLanguageSetter(): (String?) -> Unit

/**
 * The app's own language ("en", "ru") as the platform keeps it, or null when it follows the system (Settings →
 * Language → System default).
 */
@Composable
expect fun currentAppLanguage(): String?
