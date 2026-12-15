package com.nutritrack.app.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.first_log_cooked_hint
import com.nutritrack.app.resources.first_log_quick_add
import com.nutritrack.app.resources.first_log_scan
import com.nutritrack.app.resources.first_log_search
import com.nutritrack.app.resources.first_log_title
import com.nutritrack.app.resources.goal_offer_error
import com.nutritrack.app.resources.goal_offer_field
import com.nutritrack.app.resources.goal_offer_logged
import com.nutritrack.app.resources.goal_offer_more
import com.nutritrack.app.resources.goal_offer_question
import com.nutritrack.app.resources.goal_offer_save
import com.nutritrack.app.resources.goal_offer_skip
import com.nutritrack.app.resources.lite_offer_no
import com.nutritrack.app.resources.lite_offer_text
import com.nutritrack.app.resources.lite_offer_title
import com.nutritrack.app.resources.lite_offer_try
import com.nutritrack.app.resources.ic_search
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.PreviewSurface
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The card the diary shows in place of its summary during the first run: [FirstLogCard] until the first entry,
 * then [GoalOfferCard]. Shows nothing in the other stages, so the diary can always call it.
 *
 * @param lastLogged the first entry as a row shows it ("Oatmeal, dry · 60 g · 228 kcal"), for the goal card
 */
@Composable
fun FirstRunCard(
    stage: FirstRunStage,
    lastLogged: String?,
    onSearch: () -> Unit,
    onScan: (() -> Unit)?,
    onQuickAdd: () -> Unit,
    onSaveGoal: (kcal: Int) -> Unit,
    onSkipGoal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (stage) {
        FirstRunStage.FIRST_LOG -> FirstLogCard(onSearch, onScan, onQuickAdd, modifier)
        FirstRunStage.GOAL_OFFER -> GoalOfferCard(lastLogged, onSaveGoal, onSkipGoal, modifier)
        FirstRunStage.WELCOME, FirstRunStage.DONE -> Unit
    }
}

/**
 * "What did you eat last?" (5.1, step 2): a question anyone can answer at any hour, with the three ways to log.
 * The search row opens Add food with the keyboard up.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirstLogCard(
    onSearch: () -> Unit,
    onScan: (() -> Unit)?,
    onQuickAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FirstRunSurface(modifier) {
        Text(
            stringResource(Res.string.first_log_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        OutlinedButton(
            onClick = onSearch,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        ) {
            Icon(painterResource(Res.drawable.ic_search), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(
                stringResource(Res.string.first_log_search),
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Hidden until the scanner exists: no button may lead to a feature that is not built.
            if (onScan != null) FilledTonalButton(onClick = onScan) { Text(stringResource(Res.string.first_log_scan)) }
            OutlinedButton(onClick = onQuickAdd) { Text(stringResource(Res.string.first_log_quick_add)) }
        }
        Text(
            stringResource(Res.string.first_log_cooked_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Right after the first entry (5.1, step 3): an optional daily kcal goal. The field shows a hint, never a
 * suggested number: the app knows nothing about the body to suggest one. Skip removes the card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalOfferCard(
    lastLogged: String?,
    onSave: (kcal: Int) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var showError by rememberSaveable { mutableStateOf(false) }
    val save: () -> Unit = {
        val kcal = GoalInput.parseKcal(text)
        if (kcal == null) {
            showError = true
        } else {
            onSave(kcal)
        }
    }

    FirstRunSurface(modifier) {
        if (lastLogged != null) {
            Text(stringResource(Res.string.goal_offer_logged, lastLogged), style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            stringResource(Res.string.goal_offer_question),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = GoalInput.sanitize(it)
                showError = false
            },
            label = { Text(stringResource(Res.string.goal_offer_field)) },
            isError = showError,
            supportingText = if (showError) {
                { Text(stringResource(Res.string.goal_offer_error)) }
            } else {
                null
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = onSkip) { Text(stringResource(Res.string.goal_offer_skip)) }
            Button(onClick = save) { Text(stringResource(Res.string.goal_offer_save)) }
        }
        Text(
            stringResource(Res.string.goal_offer_more),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The one-time "Want a lighter way to log?" card (UX foundation 8.3, `LiteOffer`): lite mode counts calories and
 * protein only. Neutral wording: it offers a shorter way to log, it judges neither the user nor the food.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiteOfferCard(onTry: () -> Unit, onNoThanks: () -> Unit, modifier: Modifier = Modifier) {
    FirstRunSurface(modifier) {
        Text(
            stringResource(Res.string.lite_offer_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(Res.string.lite_offer_text), style = MaterialTheme.typography.bodyMedium)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = onNoThanks) { Text(stringResource(Res.string.lite_offer_no)) }
            Button(onClick = onTry) { Text(stringResource(Res.string.lite_offer_try)) }
        }
    }
}

@Composable
private fun FirstRunSurface(modifier: Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@FoundationPreviews
@Composable
private fun FirstLogCardPreview() = PreviewSurface { FirstLogCard(onSearch = {}, onScan = {}, onQuickAdd = {}) }

@FoundationPreviews
@Composable
private fun LiteOfferCardPreview() = PreviewSurface { LiteOfferCard(onTry = {}, onNoThanks = {}) }

@FoundationPreviews
@Composable
private fun GoalOfferCardPreview() = PreviewSurface {
    GoalOfferCard(lastLogged = "Oatmeal, dry · 60 g · 228 kcal", onSave = {}, onSkip = {})
}
