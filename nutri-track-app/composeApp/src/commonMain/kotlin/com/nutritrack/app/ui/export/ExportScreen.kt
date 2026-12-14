package com.nutritrack.app.ui.export

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.export_count
import com.nutritrack.app.resources.export_date_row
import com.nutritrack.app.resources.export_from
import com.nutritrack.app.resources.export_none
import com.nutritrack.app.resources.export_note
import com.nutritrack.app.resources.export_preset_30
import com.nutritrack.app.resources.export_preset_7
import com.nutritrack.app.resources.export_preset_all
import com.nutritrack.app.resources.export_share
import com.nutritrack.app.resources.export_title
import com.nutritrack.app.resources.export_to
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.diary.DayPickerDialog
import com.nutritrack.app.ui.export.ExportRange.Preset
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.NutriTheme
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/**
 * Export CSV (U19): pick the days (a quick choice or two dates), see how many entries that is, and share the file
 * through the system share sheet. [count] null = still counting.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportScreen(
    range: ExportRange,
    selected: Preset?,
    count: Long?,
    onBack: () -> Unit,
    onPreset: (Preset) -> Unit,
    onRange: (ExportRange) -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val format = LocalFormatters.current
    var picking by remember { mutableStateOf<Boolean?>(null) } // true: From, false: To
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.export_title), onBack = onBack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    Preset.LAST_7_DAYS to Res.string.export_preset_7,
                    Preset.LAST_30_DAYS to Res.string.export_preset_30,
                    Preset.EVERYTHING to Res.string.export_preset_all,
                ).forEach { (preset, label) ->
                    FilterChip(selected = selected == preset, onClick = { onPreset(preset) }, label = { Text(stringResource(label)) })
                }
            }
            DateRow(stringResource(Res.string.export_from), format.dates.longDateWithYear(range.from)) { picking = true }
            DateRow(stringResource(Res.string.export_to), format.dates.longDateWithYear(range.to)) { picking = false }
            Text(
                when (count) {
                    null -> " "
                    0L -> stringResource(Res.string.export_none)
                    else -> stringResource(Res.string.export_count, format.numbers.whole(count.toDouble()))
                },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            Button(
                onClick = onShare,
                enabled = count != null && count > 0,
                modifier = Modifier.padding(horizontal = 16.dp),
            ) { Text(stringResource(Res.string.export_share)) }
            Text(
                stringResource(Res.string.export_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
    when (picking) {
        true -> DayPickerDialog(range.from, onPick = { onRange(range.withFrom(it)); picking = null }, onDismiss = { picking = null }, title = stringResource(Res.string.export_from))
        false -> DayPickerDialog(range.to, onPick = { onRange(range.withTo(it)); picking = null }, onDismiss = { picking = null }, title = stringResource(Res.string.export_to))
        null -> Unit
    }
}

/** "From: December 1, 2026" as one button. */
@Composable
private fun DateRow(label: String, date: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(Res.string.export_date_row, label, date)) },
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

@FoundationPreviews
@Composable
private fun ExportScreenPreview() = NutriTheme {
    ExportScreen(
        range = ExportRange(LocalDate(2026, 11, 14), LocalDate(2026, 12, 13)),
        selected = Preset.LAST_30_DAYS,
        count = 84,
        onBack = {}, onPreset = {}, onRange = {}, onShare = {},
    )
}
