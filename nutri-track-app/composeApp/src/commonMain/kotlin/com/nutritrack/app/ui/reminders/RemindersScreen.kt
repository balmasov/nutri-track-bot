package com.nutritrack.app.ui.reminders

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.action_ok
import com.nutritrack.app.resources.more_reminders_off
import com.nutritrack.app.resources.reminders_around
import com.nutritrack.app.resources.reminders_change_time
import com.nutritrack.app.resources.reminders_intro
import com.nutritrack.app.resources.reminders_notifications_off
import com.nutritrack.app.resources.reminders_open_settings
import com.nutritrack.app.resources.reminders_skip_logged
import com.nutritrack.app.resources.reminders_time_title
import com.nutritrack.app.resources.reminders_title
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.reminder.MealReminder
import com.nutritrack.shared.reminder.ReminderSettings
import kotlinx.datetime.LocalTime

/** The More row's state: "Off", or the meals with a reminder ("Lunch, dinner"). */
@Composable
fun remindersRowState(settings: ReminderSettings?): String {
    val on = settings?.reminders?.filter { it.enabled }.orEmpty()
    if (on.isEmpty()) return stringResource(Res.string.more_reminders_off)
    val names = on.map { stringResource(DiaryTexts.mealName(it.meal)) }
    return (listOf(names.first()) + names.drop(1).map { it.lowercase() }).joinToString(", ")
}

/**
 * Reminders (UX foundation 5.4): one row per meal with a switch and its time ("around 13:00": the alarm is inexact),
 * and "Skip if I already logged this meal". All off by default. When a reminder is on but the app may not show
 * notifications, a line says so with a way to the system settings; nothing else asks.
 *
 * @param onEnable called when a reminder is switched on, before [onChange]: the place to ask for notifications
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(
    settings: ReminderSettings,
    notificationsEnabled: Boolean,
    onBack: () -> Unit,
    onChange: (MealReminder) -> Unit,
    onEnable: () -> Unit,
    onSkipLogged: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val format = LocalFormatters.current
    var editing by remember { mutableStateOf<MealReminder?>(null) }
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.reminders_title), onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            Text(
                stringResource(Res.string.reminders_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (settings.anyEnabled && !notificationsEnabled) {
                Text(
                    stringResource(Res.string.reminders_notifications_off),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                TextButton(onClick = onOpenNotificationSettings, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(stringResource(Res.string.reminders_open_settings))
                }
            }
            for (reminder in settings.reminders) {
                val name = stringResource(DiaryTexts.mealName(reminder.meal))
                val around = stringResource(Res.string.reminders_around, format.dates.time(reminder.time))
                val changeTime = stringResource(Res.string.reminders_change_time)
                ListItem(
                    headlineContent = { Text(name) },
                    supportingContent = {
                        // The same colour when it is off: a paler one is too faint to read (contrast below 4.5); the switch says "off".
                        Text(around, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    },
                    trailingContent = {
                        Switch(checked = reminder.enabled, onCheckedChange = null)
                    },
                    // The row switches the reminder; its time line opens the time picker (below).
                    modifier = Modifier.toggleable(reminder.enabled, role = Role.Switch) { on ->
                        if (on) onEnable()
                        onChange(reminder.copy(enabled = on))
                    },
                )
                TextButton(
                    onClick = { editing = reminder },
                    modifier = Modifier.padding(start = 8.dp).semantics { contentDescription = "$changeTime: $name, $around" },
                ) { Text(changeTime) }
            }
            HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            ListItem(
                headlineContent = { Text(stringResource(Res.string.reminders_skip_logged)) },
                trailingContent = { Switch(checked = settings.skipLogged, onCheckedChange = null) },
                modifier = Modifier.toggleable(settings.skipLogged, role = Role.Switch, onValueChange = onSkipLogged),
            )
        }
    }
    editing?.let { reminder ->
        TimeDialog(
            title = stringResource(Res.string.reminders_time_title, stringResource(DiaryTexts.mealName(reminder.meal)).lowercase()),
            initial = reminder.time,
            is24Hour = format.conventions.uses24Hour,
            onPick = { time ->
                editing = null
                // Picking a time is choosing to be reminded then.
                if (!reminder.enabled) onEnable()
                onChange(reminder.copy(time = time, enabled = true))
            },
            onDismiss = { editing = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(title: String, initial: LocalTime, is24Hour: Boolean, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { TimePicker(state) } },
        confirmButton = { TextButton(onClick = { onPick(LocalTime(state.hour, state.minute)) }) { Text(stringResource(Res.string.action_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

@FoundationPreviews
@Composable
private fun RemindersScreenPreview() = NutriTheme {
    RemindersScreen(
        settings = ReminderSettings(
            listOf(
                MealReminder(Meal.BREAKFAST, false, LocalTime(8, 0)),
                MealReminder(Meal.LUNCH, true, LocalTime(13, 0)),
                MealReminder(Meal.DINNER, true, LocalTime(19, 0)),
                MealReminder(Meal.SNACK, false, LocalTime(16, 0)),
            ),
            skipLogged = true,
        ),
        notificationsEnabled = true,
        onBack = {}, onChange = {}, onEnable = {}, onSkipLogged = {}, onOpenNotificationSettings = {},
    )
}
