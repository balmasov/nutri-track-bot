package com.nutritrack.app.ui.plans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.coach_cancel
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.ic_delete
import com.nutritrack.app.resources.ic_remove
import com.nutritrack.app.resources.plan_create
import com.nutritrack.app.resources.plan_dates
import com.nutritrack.app.resources.plan_days_value
import com.nutritrack.app.resources.plan_default_name
import com.nutritrack.app.resources.plan_edit
import com.nutritrack.app.resources.plan_fewer_days
import com.nutritrack.app.resources.plan_from_empty
import com.nutritrack.app.resources.plan_more_days
import com.nutritrack.app.resources.plan_name
import com.nutritrack.app.resources.plan_new
import com.nutritrack.app.resources.plan_none
import com.nutritrack.app.resources.plan_not_connected
import com.nutritrack.app.resources.plan_save_template
import com.nutritrack.app.resources.plan_send
import com.nutritrack.app.resources.plan_send_again
import com.nutritrack.app.resources.plan_start
import com.nutritrack.app.resources.plan_start_from
import com.nutritrack.app.resources.plan_status_changes
import com.nutritrack.app.resources.plan_status_draft
import com.nutritrack.app.resources.plan_status_received
import com.nutritrack.app.resources.plan_status_waiting
import com.nutritrack.app.resources.plan_status_withdrawn
import com.nutritrack.app.resources.plan_template_delete
import com.nutritrack.app.resources.plan_withdraw
import com.nutritrack.app.resources.plan_withdraw_confirm
import com.nutritrack.app.resources.plan_withdraw_text
import com.nutritrack.app.resources.plan_withdraw_title
import com.nutritrack.app.resources.preview_carbs
import com.nutritrack.app.resources.preview_fat
import com.nutritrack.app.resources.preview_protein
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.diary.DayPickerDialog
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.students.dateTimeOf
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.P2Plans
import com.nutritrack.shared.p2.PlanEdits
import com.nutritrack.shared.p2.envelope.Macros
import com.nutritrack.shared.p2.envelope.PlanBody
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource

/** What the student detail's Plan tab shows of the current plan. */
data class PlanSummary(
    val planId: String,
    val name: String,
    val from: LocalDate,
    val to: LocalDate,
    val status: P2Plans.Status,
)

/** "1,800 kcal · protein 130 g · fat 60 g": the known values only. */
@Composable
internal fun macrosText(m: Macros, format: Formatters = LocalFormatters.current): String = listOfNotNull(
    m.kcal?.let { format.kcalWithUnit(it) },
    m.protein?.let { stringResource(Res.string.preview_protein, format.macroWithUnit(it)) },
    m.fat?.let { stringResource(Res.string.preview_fat, format.macroWithUnit(it)) },
    m.carbs?.let { stringResource(Res.string.preview_carbs, format.macroWithUnit(it)) },
).joinToString(" · ")

/** "Sent Dec 5, 18:02 · received" (UX 3.10). */
@Composable
internal fun planStatusText(status: P2Plans.Status): String {
    val format = LocalFormatters.current
    return when (status) {
        P2Plans.Status.Draft -> stringResource(Res.string.plan_status_draft)
        is P2Plans.Status.Sent -> stringResource(
            if (status.received) Res.string.plan_status_received else Res.string.plan_status_waiting,
            format.dateTimeOf(status.sentAt),
        )
        is P2Plans.Status.Withdrawn -> stringResource(Res.string.plan_status_withdrawn, format.dates.shortDate(status.on))
    }
}

/** "Withdraw the plan?" (`plan_withdraw`, §4.2): what the student keeps and that it can be sent again. */
@Composable
internal fun WithdrawPlanDialog(studentName: String, onWithdraw: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.plan_withdraw_title)) },
        text = { Text(stringResource(Res.string.plan_withdraw_text, studentName), Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { onDismiss(); onWithdraw() }) { Text(stringResource(Res.string.plan_withdraw_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_cancel)) } },
    )
}

/**
 * The student detail's Plan tab (UX 3.9, MVP): the current plan with its send state, Edit, Send, Save as template
 * and New plan. History is P3.
 */
@Composable
fun PlanPart(
    plan: PlanSummary?,
    studentName: String,
    canSend: Boolean,
    onNew: () -> Unit,
    onEdit: () -> Unit,
    onSend: () -> Unit,
    onSaveTemplate: () -> Unit,
    onWithdraw: () -> Unit = {},
) {
    val format = LocalFormatters.current
    var confirmWithdraw by rememberSaveable { mutableStateOf(false) }
    val pad = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!canSend) Text(stringResource(Res.string.plan_not_connected, studentName), pad)
        if (plan == null) {
            Text(stringResource(Res.string.plan_none), pad)
            Button(onClick = onNew, modifier = pad) { Text(stringResource(Res.string.plan_new)) }
            return@Column
        }
        ListItem(
            headlineContent = { Text(plan.name) },
            supportingContent = {
                Column {
                    Text(stringResource(Res.string.plan_dates, format.dates.shortDate(plan.from), format.dates.shortDate(plan.to)))
                    Text(planStatusText(plan.status))
                    if (plan.status.hasChanges) Text(stringResource(Res.string.plan_status_changes))
                }
            },
        )
        Button(onClick = onEdit, modifier = pad) { Text(stringResource(Res.string.plan_edit)) }
        when {
            plan.status.unsent -> Button(onClick = onSend, enabled = canSend, modifier = pad) { Text(stringResource(Res.string.plan_send)) }
            plan.status is P2Plans.Status.Withdrawn ->
                Button(onClick = onSend, enabled = canSend, modifier = pad) { Text(stringResource(Res.string.plan_send_again)) }
        }
        OutlinedButton(onClick = onSaveTemplate, modifier = pad) { Text(stringResource(Res.string.plan_save_template)) }
        OutlinedButton(onClick = onNew, modifier = pad) { Text(stringResource(Res.string.plan_new)) }
        if (plan.status is P2Plans.Status.Sent) {
            OutlinedButton(onClick = { confirmWithdraw = true }, enabled = canSend, modifier = pad) { Text(stringResource(Res.string.plan_withdraw)) }
        }
    }
    if (confirmWithdraw) WithdrawPlanDialog(studentName, onWithdraw, onDismiss = { confirmWithdraw = false })
}

/**
 * "New plan" (UX 3.10 "Start from", MVP: an empty plan or a template): name, start date and number of days. A
 * template is deleted at once; its "Undo" snackbar shows in the dialog, because one behind it could not be tapped.
 */
@Composable
fun NewPlanDialog(
    defaultStart: LocalDate,
    templates: List<P2Plans.Template>,
    onCreate: (name: String, start: LocalDate, days: Int, from: PlanBody?) -> Unit,
    onDeleteTemplate: (P2Plans.Template) -> Unit,
    onDismiss: () -> Unit,
) {
    val format = LocalFormatters.current
    var startText by rememberSaveable { mutableStateOf(defaultStart.toString()) }
    val start = LocalDate.parse(startText)
    var days by rememberSaveable { mutableIntStateOf(DEFAULT_DAYS) }
    var typedName by rememberSaveable { mutableStateOf<String?>(null) }
    var templateId by rememberSaveable { mutableStateOf<String?>(null) }
    var calendar by remember { mutableStateOf(false) }
    val name = typedName ?: stringResource(Res.string.plan_default_name, format.dates.shortDate(start))
    val template = templates.firstOrNull { it.id == templateId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.plan_new)) },
        text = {
            Column {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { typedName = it.take(PlanEdits.MAX_NAME) },
                        label = { Text(stringResource(Res.string.plan_name)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { calendar = true }) {
                        Text(stringResource(Res.string.plan_start, format.dates.longDate(start)))
                    }
                    DaysStepper(days, onChange = { days = it })
                    Text(stringResource(Res.string.plan_start_from), style = MaterialTheme.typography.titleSmall)
                    Column(Modifier.selectableGroup()) {
                        Choice(stringResource(Res.string.plan_from_empty), selected = templateId == null) { templateId = null }
                        templates.forEach { t ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Choice(t.name, selected = templateId == t.id, modifier = Modifier.weight(1f)) {
                                    templateId = t.id
                                    days = t.body.days.size
                                }
                                IconButton(onClick = { if (templateId == t.id) templateId = null; onDeleteTemplate(t) }) {
                                    Icon(painterResource(Res.drawable.ic_delete), stringResource(Res.string.plan_template_delete, t.name))
                                }
                            }
                        }
                    }
                }
                NutriSnackbarHost()
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name.trim(), start, days, template?.body) }, enabled = name.isNotBlank()) {
                Text(stringResource(Res.string.plan_create))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_cancel)) } },
    )
    if (calendar) {
        DayPickerDialog(start, onPick = { startText = it.toString(); calendar = false }, onDismiss = { calendar = false })
    }
}

/** "Days: 7" with − and + (1–14). */
@Composable
internal fun DaysStepper(days: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(days - 1) }, enabled = days > 1) {
            Icon(painterResource(Res.drawable.ic_remove), stringResource(Res.string.plan_fewer_days))
        }
        Text(stringResource(Res.string.plan_days_value, days), Modifier.semantics { stateDescription = days.toString() })
        IconButton(onClick = { onChange(days + 1) }, enabled = days < PlanBody.MAX_DAYS) {
            Icon(painterResource(Res.drawable.ic_add), stringResource(Res.string.plan_more_days))
        }
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text, Modifier.padding(start = 8.dp))
    }
}

private const val DEFAULT_DAYS = 7
