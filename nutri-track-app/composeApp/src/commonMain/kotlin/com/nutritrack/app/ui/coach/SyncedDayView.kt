package com.nutritrack.app.ui.coach

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.preview_entries
import com.nutritrack.app.resources.preview_no_items
import com.nutritrack.app.resources.preview_totals
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.envelope.SyncedDay
import kotlinx.datetime.LocalDate

/**
 * One shared day as the coach gets it (§4.1): the totals, and the foods with `full`. The student's consent preview
 * and the coach's view of a student show it the same way.
 */
@Composable
fun SyncedDayView(day: SyncedDay, modifier: Modifier = Modifier) {
    val format = LocalFormatters.current
    Column(modifier) {
        val date = runCatching { LocalDate.parse(day.date) }.getOrNull()
        Text(date?.let(format.dates::dayTitle) ?: day.date, style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(
                Res.string.preview_totals,
                format.kcal(day.kcal), format.macro(day.protein), format.macro(day.fat), format.macro(day.carbs),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(Res.string.preview_entries, day.entries),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val items = day.items
        if (items == null) {
            Text(
                stringResource(Res.string.preview_no_items),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            for (item in items) {
                val meal = Meal.entries.firstOrNull { it.dbValue == item.meal }
                Row(Modifier.padding(top = 4.dp)) {
                    Text(
                        listOfNotNull(
                            meal?.let { stringResource(DiaryTexts.mealName(it)) },
                            item.name,
                            item.grams?.let { format.amountWithUnit(it, DisplayUnit.G) },
                            format.kcalWithUnit(item.kcal),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
