package com.nutritrack.app.ui.coach

import com.nutritrack.app.ui.more.UpdateRequiredCard
import com.nutritrack.app.ui.more.rememberOpenStore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.accept_b1
import com.nutritrack.app.resources.accept_b2
import com.nutritrack.app.resources.accept_b3
import com.nutritrack.app.resources.accept_b4
import com.nutritrack.app.resources.accept_b5
import com.nutritrack.app.resources.accept_choose
import com.nutritrack.app.resources.accept_full
import com.nutritrack.app.resources.accept_gone
import com.nutritrack.app.resources.accept_heading
import com.nutritrack.app.resources.accept_loading
import com.nutritrack.app.resources.accept_name
import com.nutritrack.app.resources.accept_name_needed
import com.nutritrack.app.resources.accept_not_link
import com.nutritrack.app.resources.accept_nothing
import com.nutritrack.app.resources.accept_other_coach
import com.nutritrack.app.resources.accept_own
import com.nutritrack.app.resources.accept_preview
import com.nutritrack.app.resources.accept_recipes
import com.nutritrack.app.resources.accept_replaces
import com.nutritrack.app.resources.accept_start
import com.nutritrack.app.resources.accept_title
import com.nutritrack.app.resources.accept_totals
import com.nutritrack.app.resources.accept_also_student
import com.nutritrack.app.resources.coach_close
import com.nutritrack.app.resources.invite_failed
import com.nutritrack.app.resources.invite_retry
import com.nutritrack.app.resources.preview_empty
import com.nutritrack.app.resources.preview_intro
import com.nutritrack.app.resources.preview_nothing
import com.nutritrack.app.resources.preview_title
import com.nutritrack.app.resources.server_details_title
import com.nutritrack.app.resources.turn_on_not_now
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.SyncedDay
import com.nutritrack.app.resources.edit_perm_title
import com.nutritrack.app.resources.edit_perm_text
import com.nutritrack.app.resources.edit_perm_needs_full

/** What the accept screen shows. */
sealed interface AcceptUi {
    data object Loading : AcceptUi
    data class Consent(
        val coachName: String,
        val name: String,
        val level: AccessLevel,
        val recipes: Boolean,
        val nameMissing: Boolean = false,
        val busy: Boolean = false,
        /** Accepting replaces the connection with this coach (a new connection for a lost phone, UX 6.5). */
        val replacesCoach: String? = null,
        /** The coach is this phone's own student, under this name: both connections will exist (S5-03). */
        val alsoStudent: String? = null,
        /** "Can edit my diary" (S5-03 part 4): a choice of its own, unticked at first, only with the full diary. */
        val edit: Boolean = false,
    ) : AcceptUi
    data class Problem(val kind: Kind, val coachName: String = "") : AcceptUi {
        enum class Kind { GONE, OWN, OTHER_COACH, NOT_A_LINK, OFFLINE_ONLY, UPDATE_REQUIRED, UNREACHABLE }
    }
}

/**
 * Accepting an invite (UX 3.11, 6.4): the least sharing is preselected, the preview is built from the real last days,
 * "Not now" and "Start sharing" are equal, and the short "server sees" lines are on the screen. This is also the
 * student's server opt-in: nothing is registered before "Start sharing".
 */
@Composable
fun AcceptInviteScreen(
    state: AcceptUi,
    onBack: () -> Unit,
    onName: (String) -> Unit,
    onLevel: (AccessLevel) -> Unit,
    onRecipes: (Boolean) -> Unit,
    onPreview: () -> Unit,
    onServerDetails: () -> Unit,
    onStart: () -> Unit,
    onRetry: () -> Unit,
    onFoodDatabases: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: (Boolean) -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(stringResource(Res.string.accept_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
            when (state) {
                AcceptUi.Loading -> {
                    CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(24.dp))
                    Body(stringResource(Res.string.accept_loading), Modifier.align(Alignment.CenterHorizontally))
                }
                is AcceptUi.Problem -> ProblemContent(state, onBack, onRetry, onFoodDatabases)
                is AcceptUi.Consent -> ConsentContent(state, onBack, onName, onLevel, onRecipes, onEdit, onPreview, onServerDetails, onStart)
            }
        }
    }
}

@Composable
private fun ProblemContent(state: AcceptUi.Problem, onBack: () -> Unit, onRetry: () -> Unit, onFoodDatabases: () -> Unit) {
    when (state.kind) {
        AcceptUi.Problem.Kind.OFFLINE_ONLY -> OfflineBanner(onFoodDatabases)
        AcceptUi.Problem.Kind.UPDATE_REQUIRED -> UpdateRequiredCard(rememberOpenStore())
        AcceptUi.Problem.Kind.UNREACHABLE -> {
            Body(stringResource(Res.string.invite_failed))
            Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(Res.string.invite_retry)) }
        }
        else -> {
            Body(
                when (state.kind) {
                    AcceptUi.Problem.Kind.GONE -> stringResource(Res.string.accept_gone)
                    AcceptUi.Problem.Kind.OWN -> stringResource(Res.string.accept_own)
                    AcceptUi.Problem.Kind.OTHER_COACH -> stringResource(Res.string.accept_other_coach, state.coachName)
                    else -> stringResource(Res.string.accept_not_link)
                },
            )
            OutlinedButton(onClick = onBack, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(Res.string.coach_close)) }
        }
    }
}

@Composable
private fun ConsentContent(
    state: AcceptUi.Consent,
    onNotNow: () -> Unit,
    onName: (String) -> Unit,
    onLevel: (AccessLevel) -> Unit,
    onRecipes: (Boolean) -> Unit,
    onEdit: (Boolean) -> Unit,
    onPreview: () -> Unit,
    onServerDetails: () -> Unit,
    onStart: () -> Unit,
) {
    val coach = state.coachName
    Text(stringResource(Res.string.accept_heading, coach), style = MaterialTheme.typography.headlineSmall)
    state.alsoStudent?.let { student ->
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.padding(top = 12.dp)) {
            Text(
                stringResource(Res.string.accept_also_student, student),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
    state.replacesCoach?.let { old ->
        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.padding(top = 12.dp)) {
            Text(
                stringResource(Res.string.accept_replaces, coach, old),
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    OutlinedTextField(
        value = state.name,
        onValueChange = { onName(it.take(MAX_NAME)) },
        label = { Text(stringResource(Res.string.accept_name, coach)) },
        isError = state.nameMissing,
        supportingText = if (state.nameMissing) ({ Text(stringResource(Res.string.accept_name_needed)) }) else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(16.dp))
    Text(stringResource(Res.string.accept_choose, coach), style = MaterialTheme.typography.titleMedium)
    Column(Modifier.selectableGroup()) {
        LevelOption(stringResource(Res.string.accept_nothing), state.level == AccessLevel.PLANS_ONLY) { onLevel(AccessLevel.PLANS_ONLY) }
        LevelOption(stringResource(Res.string.accept_totals), state.level == AccessLevel.TOTALS) { onLevel(AccessLevel.TOTALS) }
        LevelOption(stringResource(Res.string.accept_full), state.level == AccessLevel.FULL) { onLevel(AccessLevel.FULL) }
    }
    Row(
        Modifier.fillMaxWidth().toggleable(value = state.recipes, role = Role.Checkbox, onValueChange = onRecipes)
            .heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = state.recipes, onCheckedChange = null)
        Text(stringResource(Res.string.accept_recipes), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
    EditPermissionRow(coach, checked = state.edit, fullDiary = state.level == AccessLevel.FULL, onChange = onEdit)
    TextButton(onClick = onPreview) { Text(stringResource(Res.string.accept_preview, coach)) }
    Spacer(Modifier.height(8.dp))
    for (line in listOf(Res.string.accept_b1, Res.string.accept_b2, Res.string.accept_b3, Res.string.accept_b4, Res.string.accept_b5)) {
        Row(Modifier.padding(vertical = 2.dp)) {
            Text("•", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(line), style = MaterialTheme.typography.bodyMedium)
        }
    }
    TextButton(onClick = onServerDetails) { Text(stringResource(Res.string.server_details_title)) }
    Spacer(Modifier.height(16.dp))
    EqualButtons(
        first = stringResource(Res.string.turn_on_not_now),
        onFirst = onNotNow,
        second = stringResource(Res.string.accept_start),
        onSecond = onStart,
        secondEnabled = !state.busy,
    )
    Spacer(Modifier.height(24.dp))
}

/**
 * "Can edit my diary" on the accept screen: a tick of its own beside the level, never ticked for the user. What it
 * allows is said under it in plain words, and that it needs the full diary while that is not chosen.
 */
@Composable
private fun EditPermissionRow(coach: String, checked: Boolean, fullDiary: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked && fullDiary, enabled = fullDiary, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(checked = checked && fullDiary, onCheckedChange = null, enabled = fullDiary)
        Column(Modifier.padding(start = 12.dp)) {
            Text(
                stringResource(Res.string.edit_perm_title),
                style = MaterialTheme.typography.bodyLarge,
                color = if (fullDiary) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (fullDiary) stringResource(Res.string.edit_perm_text, coach) else stringResource(Res.string.edit_perm_needs_full),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LevelOption(text: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

/** "See exactly what Maria will get": the student's last days with entries at the chosen level, as `day_sync` sends them. */
@Composable
fun SharePreviewDialog(coachName: String, level: AccessLevel, days: List<SyncedDay>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.preview_title, coachName)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    level == AccessLevel.PLANS_ONLY -> Text(stringResource(Res.string.preview_nothing))
                    days.isEmpty() -> Text(stringResource(Res.string.preview_empty))
                    else -> {
                        Text(stringResource(Res.string.preview_intro))
                        days.forEachIndexed { i, day ->
                            if (i > 0) HorizontalDivider()
                            SyncedDayView(day)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_close)) } },
    )
}

