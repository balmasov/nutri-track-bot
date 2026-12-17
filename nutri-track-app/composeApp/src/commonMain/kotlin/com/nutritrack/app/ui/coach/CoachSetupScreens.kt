package com.nutritrack.app.ui.coach

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.coach_name_done
import com.nutritrack.app.resources.coach_name_hint
import com.nutritrack.app.resources.coach_name_title
import com.nutritrack.app.resources.confirm_done
import com.nutritrack.app.resources.confirm_intro
import com.nutritrack.app.resources.confirm_see_again
import com.nutritrack.app.resources.confirm_title
import com.nutritrack.app.resources.confirm_word_label
import com.nutritrack.app.resources.confirm_wrong
import com.nutritrack.app.resources.phrase_copy
import com.nutritrack.app.resources.phrase_intro
import com.nutritrack.app.resources.phrase_keep
import com.nutritrack.app.resources.phrase_next
import com.nutritrack.app.resources.phrase_save_file
import com.nutritrack.app.resources.phrase_title
import com.nutritrack.app.resources.phrase_word_a11y
import com.nutritrack.app.resources.turn_on_confirm
import com.nutritrack.app.resources.turn_on_details
import com.nutritrack.app.resources.turn_on_intro
import com.nutritrack.app.resources.turn_on_next_phrase
import com.nutritrack.app.resources.turn_on_not_now
import com.nutritrack.app.resources.turn_on_off_anytime
import com.nutritrack.app.resources.turn_on_title
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.identity.Bip39

/**
 * "Turn on coach features" (UX 6.3): what the server will and will not see, equal-weight buttons, nothing ticked in
 * advance; leaving the screen is not consent. "Turn on" makes the keys on this phone only; the server is first
 * contacted when coach mode is complete and something is sent.
 */
@Composable
fun TurnOnCoachScreen(onTurnOn: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
    var details by rememberSaveable { mutableStateOf(false) }
    Scaffold(modifier = modifier, topBar = { NutriTopAppBar(stringResource(Res.string.turn_on_title), onBack = onNotNow) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Body(stringResource(Res.string.turn_on_intro), Modifier.padding(top = 8.dp))
            ServerSeesList()
            Body(stringResource(Res.string.turn_on_off_anytime), Modifier.padding(top = 12.dp))
            TextButton(onClick = { details = true }) { Text(stringResource(Res.string.turn_on_details)) }
            Body(stringResource(Res.string.turn_on_next_phrase), muted = true)
            Spacer(Modifier.height(16.dp))
            EqualButtons(stringResource(Res.string.turn_on_not_now), onNotNow, stringResource(Res.string.turn_on_confirm), onTurnOn)
            Spacer(Modifier.height(24.dp))
        }
    }
    if (details) ServerDetailsDialog(onDismiss = { details = false })
}

/** The 12 words, numbered, in a grid that wraps at large font sizes; each word is read with its number. */
@Composable
internal fun PhraseWords(words: List<String>, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
        FlowRow(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            words.forEachIndexed { i, word ->
                val label = stringResource(Res.string.phrase_word_a11y, i + 1, word)
                Text(
                    "${i + 1}. $word",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.widthIn(min = 132.dp).padding(4.dp).semantics { contentDescription = label },
                )
            }
        }
    }
}

/**
 * The recovery phrase (UX 6.5): what it is for, the words, Copy and Save as file, then the confirm step.
 * [onNext] null: "see the words again" from Coach and sharing, with no confirm step after it.
 */
@Composable
fun RecoveryPhraseScreen(
    words: List<String>,
    onBack: () -> Unit,
    onCopy: () -> Unit,
    onSaveFile: () -> Unit,
    onNext: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    SecureWindow()
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(stringResource(Res.string.phrase_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Body(stringResource(Res.string.phrase_intro), Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(8.dp))
            PhraseWords(words)
            Body(stringResource(Res.string.phrase_keep), Modifier.padding(top = 8.dp), muted = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCopy) { Text(stringResource(Res.string.phrase_copy)) }
                OutlinedButton(onClick = onSaveFile) { Text(stringResource(Res.string.phrase_save_file)) }
            }
            if (onNext != null) {
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(onClick = onNext) { Text(stringResource(Res.string.phrase_next)) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Asks three words of the phrase back (UX 6.5, "Enter the recovery key that you just recorded"), each field with
 * the BIP-39 words that start with what was typed. [onConfirm] returns false when they do not match.
 */
@Composable
fun ConfirmPhraseScreen(
    positions: List<Int>,
    onBack: () -> Unit,
    onConfirm: (Map<Int, String>) -> Unit,
    onSeeAgain: () -> Unit,
    wrong: Boolean,
    modifier: Modifier = Modifier,
) {
    SecureWindow()
    var answers by rememberSaveable { mutableStateOf(List(positions.size) { "" }) }
    Scaffold(modifier = modifier, topBar = { NutriTopAppBar(stringResource(Res.string.confirm_title), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            Body(stringResource(Res.string.confirm_intro), Modifier.padding(top = 8.dp))
            positions.forEachIndexed { i, position ->
                val typed = answers[i]
                NoImeLearning {
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { v -> answers = answers.toMutableList().also { it[i] = v.trim().lowercase() } },
                        label = { Text(stringResource(Res.string.confirm_word_label, position + 1)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Password,
                            imeAction = if (i == positions.lastIndex) ImeAction.Done else ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                val suggestions = Bip39.suggestions(typed).filter { it != typed }
                if (typed.length >= 2 && suggestions.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        suggestions.forEach { word ->
                            TextButton(onClick = { answers = answers.toMutableList().also { it[i] = word } }) { Text(word) }
                        }
                    }
                }
            }
            if (wrong) {
                Text(
                    stringResource(Res.string.confirm_wrong),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, androidx.compose.ui.Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = onSeeAgain) { Text(stringResource(Res.string.confirm_see_again)) }
                Button(
                    onClick = { onConfirm(positions.zip(answers).toMap()) },
                    enabled = answers.all { it.isNotBlank() },
                ) { Text(stringResource(Res.string.confirm_done)) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** The coach's display name, shown to students in invites (sent to them only, encrypted). */
@Composable
fun CoachNameScreen(initial: String, onBack: () -> Unit, onDone: (String) -> Unit, modifier: Modifier = Modifier) {
    var name by rememberSaveable { mutableStateOf(initial) }
    Scaffold(modifier = modifier, topBar = { NutriTopAppBar(stringResource(Res.string.coach_name_title), onBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Body(stringResource(Res.string.coach_name_hint), Modifier.padding(top = 8.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_NAME) },
                singleLine = true,
                label = { Text(stringResource(Res.string.coach_name_title)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(onClick = { onDone(name.trim()) }, enabled = name.isNotBlank()) { Text(stringResource(Res.string.coach_name_done)) }
            }
        }
    }
}

internal const val MAX_NAME = 60
