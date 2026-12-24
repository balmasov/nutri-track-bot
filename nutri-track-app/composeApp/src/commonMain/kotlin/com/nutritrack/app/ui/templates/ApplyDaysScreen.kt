package com.nutritrack.app.ui.templates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.days_bad_range
import com.nutritrack.app.resources.days_no_weekday
import com.nutritrack.app.resources.days_no_weeks
import com.nutritrack.app.resources.days_none
import com.nutritrack.app.resources.days_none_weeks
import com.nutritrack.app.resources.days_preview_entries
import com.nutritrack.app.resources.days_preview
import com.nutritrack.app.resources.days_preview_busy
import com.nutritrack.app.resources.days_too_many
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.templates.TemplateSchedule
import kotlinx.datetime.LocalDate

/**
 * What writing to the chosen days would do, said in one line before it happens ("26 days, 2,100 kcal a day").
 *
 * @property busyDays how many of the days have entries already
 * @property tooMany more days than can be written at once: refused
 * @property entries when the days do not all get the same (a week copied onto weeks): how many entries in all, said
 *   in place of the energy of a day ("4 days, entries: 8")
 */
internal data class DaysPreview(val days: Int, val kcalPerDay: Double?, val busyDays: Int, val tooMany: Boolean, val entries: Int? = null)

/**
 * The days something is written to, with the preview of what that does and the button that does it (S5-03): for a
 * day template here, and for copies in part 3.
 *
 * @param preview for the days chosen now; null while there are none or it is being worked out
 * @param onConfirm writes: called only when the preview allows it
 * @param header what is written, above the days (a copy says what it copies; a template is named in the title)
 */
@Composable
internal fun ApplyDaysScreen(
    title: String,
    confirm: String,
    choice: DaysChoice,
    today: LocalDate,
    preview: DaysPreview?,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
    header: (@Composable () -> Unit)? = null,
) {
    val format = LocalFormatters.current
    val missing = choice.missing
    val canApply = missing == null && preview != null && !preview.tooMany && preview.days > 0
    Scaffold(
        topBar = { NutriTopAppBar(title = title, onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(
                    Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Said again whenever the days change, also to a screen reader.
                    Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                        when {
                            missing == DaysChoice.Missing.WEEKDAY -> Problem(stringResource(Res.string.days_no_weekday))
                            missing == DaysChoice.Missing.WEEKS -> Problem(stringResource(Res.string.days_no_weeks))
                            missing == DaysChoice.Missing.RANGE -> Problem(stringResource(Res.string.days_bad_range))
                            missing == DaysChoice.Missing.WEEK_STARTS -> Problem(stringResource(Res.string.days_none_weeks))
                            missing != null -> Problem(stringResource(Res.string.days_none))
                            preview == null -> Text("", style = MaterialTheme.typography.bodyLarge)
                            preview.tooMany -> Problem(stringResource(Res.string.days_too_many, TemplateSchedule.MAX_DAYS))
                            preview.days == 0 -> Problem(stringResource(Res.string.days_none))
                            else -> {
                                Text(
                                    if (preview.entries != null) {
                                        stringResource(Res.string.days_preview_entries, daysText(preview.days), format.numbers.whole(preview.entries.toDouble()))
                                    } else {
                                        stringResource(Res.string.days_preview, daysText(preview.days), format.kcalWithUnit(preview.kcalPerDay))
                                    },
                                    style = MaterialTheme.typography.bodyLarge.tabular,
                                )
                                if (preview.busyDays > 0) {
                                    Text(
                                        stringResource(Res.string.days_preview_busy, preview.busyDays),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    Button(onClick = onConfirm, enabled = canApply, modifier = Modifier.fillMaxWidth()) { Text(confirm) }
                }
            }
        },
    ) { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            header?.invoke()
            DaysPicker(choice, today)
        }
    }
}

@Composable
private fun Problem(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
}
