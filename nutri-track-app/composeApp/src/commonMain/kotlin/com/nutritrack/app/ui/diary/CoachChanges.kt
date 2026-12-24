package com.nutritrack.app.ui.diary

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.coach_banner_close
import com.nutritrack.app.resources.coach_changed_day
import com.nutritrack.app.resources.coach_changed_today
import com.nutritrack.app.resources.coach_generic
import com.nutritrack.app.resources.coach_undo_all_text
import com.nutritrack.app.resources.coach_undo_all_title
import com.nutritrack.app.resources.coach_undo_changes
import com.nutritrack.app.resources.coach_undo_confirm
import com.nutritrack.app.resources.coach_undone_none
import com.nutritrack.app.resources.coach_undone_snack
import com.nutritrack.app.resources.days_count
import com.nutritrack.app.resources.entries_count
import com.nutritrack.app.resources.entry_added_by
import com.nutritrack.app.resources.entry_changed_by
import com.nutritrack.app.resources.ic_close
import com.nutritrack.app.ui.components.TopBarAction
import com.nutritrack.app.ui.components.UndoSnackbar
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.getPluralString
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.text.pluralStringResource
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.p2.P2Edits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import com.nutritrack.app.resources.coach_generic_start

/**
 * "Added by Maria" or "Changed by Maria" under an entry a coach added or last changed (S5-03 part 4). An entry the
 * user changed afterwards is the user's own again and says nothing. A coach who is no longer a contact is "your coach".
 */
@Composable
internal fun coachMark(entry: DiaryEntry, authors: Map<String, String>): String? {
    val author = entry.author ?: return null
    val name = authors[author] ?: stringResource(Res.string.coach_generic)
    return stringResource(if (entry.addedBy == author) Res.string.entry_added_by else Res.string.entry_changed_by, name)
}

/**
 * "Maria changed 3 entries today", with "Undo changes by Maria" and a way to close the note (the changes stay). Changes
 * that came together with changes on other days are taken back together, so Undo asks first and says how much goes.
 */
@Composable
internal fun CoachChangesBanner(
    banner: P2Edits.Banner,
    isToday: Boolean,
    onUndo: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val format = LocalFormatters.current
    val name = banner.coachName ?: stringResource(Res.string.coach_generic)
    var confirm by rememberSaveable(banner.coachId) { mutableStateOf(false) }
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
            Text(
                stringResource(
                    if (isToday) Res.string.coach_changed_today else Res.string.coach_changed_day,
                    // The sentence starts with the name.
                    banner.coachName ?: stringResource(Res.string.coach_generic_start),
                    pluralStringResource(Res.plurals.entries_count, banner.entries, format.numbers.whole(banner.entries.toDouble())),
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f).padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            TopBarAction(Res.drawable.ic_close, stringResource(Res.string.coach_banner_close), onClose)
        }
        // Under the sentence, not beside it: both keep their width with a long name or a large font.
        TextButton(onClick = { if (banner.allDays > 1) confirm = true else onUndo() }, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(stringResource(Res.string.coach_undo_changes, name))
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(Res.string.coach_undo_all_title, name)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(
                            Res.string.coach_undo_all_text,
                            pluralStringResource(Res.plurals.entries_count, banner.allEntries, format.numbers.whole(banner.allEntries.toDouble())),
                            pluralStringResource(Res.plurals.days_count, banner.allDays, format.numbers.whole(banner.allDays.toDouble())),
                        ),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onUndo()
                }) { Text(stringResource(Res.string.coach_undo_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
}

/** "Undo changes by Maria": runs in the app scope, so leaving the day does not lose it; says what was taken back. */
internal class CoachChangeActions(private val app: AppCore, private val undo: UndoSnackbar, private val format: Formatters) {
    fun undo(banner: P2Edits.Banner, date: LocalDate) = app.scope.launch {
        val undone = withContext(Dispatchers.Default) { app.core.p2.edits.undo(banner.coachId, date) }
        app.changed()
        undo.inform(
            if (undone.entries == 0) {
                getString(Res.string.coach_undone_none)
            } else {
                getString(Res.string.coach_undone_snack, getPluralString(Res.plurals.entries_count, undone.entries, format.numbers.whole(undone.entries.toDouble())))
            },
        )
    }
}
