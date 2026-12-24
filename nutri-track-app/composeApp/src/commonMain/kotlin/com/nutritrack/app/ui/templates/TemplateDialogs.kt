package com.nutritrack.app.ui.templates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_save
import com.nutritrack.app.resources.label_name
import com.nutritrack.app.resources.template_description_label
import com.nutritrack.app.resources.template_description_optional
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.templates.DayTemplate

/**
 * The name and the short description of a template (saving a day, and "Name and description"). The name has the
 * focus with its text selected, so typing replaces the suggestion. Save is off while the name is blank.
 */
@Composable
internal fun TemplateNameDialog(
    title: String,
    initialName: String,
    initialDescription: String,
    onSave: (name: String, description: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(TextFieldValue(initialName, TextRange(0, initialName.length))) }
    var description by rememberSaveable { mutableStateOf(initialDescription) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val usable = name.text.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            // Scrolls: with the keyboard open and a large font both fields do not fit.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.copy(text = it.text.replace('\n', ' ').take(DayTemplate.MAX_NAME)) },
                    label = { Text(stringResource(Res.string.label_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.replace('\n', ' ').take(DayTemplate.MAX_DESCRIPTION) },
                    // A short label: a long one, lifted above the text, runs into the field over it at a large font.
                    label = { Text(stringResource(Res.string.template_description_label)) },
                    supportingText = { Text(stringResource(Res.string.template_description_optional)) },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.text.trim(), description.trim().takeIf { it.isNotEmpty() }) }, enabled = usable) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
