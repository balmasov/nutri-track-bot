package com.nutritrack.app.ui.coach

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.copy_day
import com.nutritrack.app.resources.copy_named
import com.nutritrack.app.resources.copy_week
import com.nutritrack.app.resources.diary_quick_add_name
import com.nutritrack.app.resources.ic_copy
import com.nutritrack.app.resources.preview_carbs
import com.nutritrack.app.resources.preview_entries
import com.nutritrack.app.resources.preview_fat
import com.nutritrack.app.resources.preview_no_items
import com.nutritrack.app.resources.preview_protein
import com.nutritrack.app.ui.diary.DiaryTexts
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.P2Copy
import com.nutritrack.shared.p2.envelope.SyncedDay
import com.nutritrack.shared.p2.envelope.SyncedItem
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource

/** The name of a shared entry: a quick add is stored under a fixed English name and translated on screen. */
@Composable
internal fun sharedItemName(item: SyncedItem): String =
    if (item.grams == null && item.name == DiaryService.QUICK_ADD_DESCRIPTION) stringResource(Res.string.diary_quick_add_name) else item.name

/**
 * A day another phone shared, by meal (S5-03 part 3): a student's day on the coach's phone, the coach's own day on
 * a student's phone. Read-only. With the full diary every entry and every meal has "Copy to my diary".
 *
 * @param onCopy null: nothing can be copied from here
 */
@Composable
internal fun SharedDayView(
    day: SyncedDay,
    date: LocalDate,
    modifier: Modifier = Modifier,
    onCopy: ((P2Copy.What) -> Unit)? = null,
) {
    val format = LocalFormatters.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxWidth()) {
        // A macro the diary does not know is left out, not shown as "– g".
        Text(
            listOfNotNull(
                format.kcalWithUnit(day.kcal),
                day.protein?.let { stringResource(Res.string.preview_protein, format.macroWithUnit(it)) },
                day.fat?.let { stringResource(Res.string.preview_fat, format.macroWithUnit(it)) },
                day.carbs?.let { stringResource(Res.string.preview_carbs, format.macroWithUnit(it)) },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyLarge.tabular,
        )
        Text(stringResource(Res.string.preview_entries, day.entries), style = MaterialTheme.typography.bodySmall, color = muted)
        val items = day.items
        if (items == null) {
            Text(stringResource(Res.string.preview_no_items), style = MaterialTheme.typography.bodySmall, color = muted)
            return@Column
        }
        val indexed = items.withIndex().toList()
        for (meal in Meal.entries) {
            val ofMeal = indexed.filter { it.value.meal == meal.dbValue }
            if (ofMeal.isEmpty()) continue
            val mealName = stringResource(DiaryTexts.mealName(meal))
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(mealName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                    val kcal = ofMeal.mapNotNull { it.value.kcal }.takeIf { it.isNotEmpty() }?.sum()
                    Text(format.kcalWithUnit(kcal), style = MaterialTheme.typography.bodySmall.tabular, color = muted)
                }
                if (onCopy != null) CopyButton(stringResource(Res.string.copy_named, mealName)) { onCopy(P2Copy.What.MealOf(date, meal)) }
            }
            for ((index, item) in ofMeal) {
                val name = sharedItemName(item)
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            listOfNotNull(item.grams?.let { format.amountWithUnit(it, DisplayUnit.G) }, format.kcalWithUnit(item.kcal)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall.tabular,
                            color = muted,
                        )
                    }
                    if (onCopy != null) CopyButton(stringResource(Res.string.copy_named, name)) { onCopy(P2Copy.What.Entry(date, index)) }
                }
            }
        }
    }
}

@Composable
private fun CopyButton(label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(painterResource(Res.drawable.ic_copy), contentDescription = label) }
}

/** "Copy day to my diary" and "Copy week to my diary", under a shared day. [onCopyDay] null: the day has nothing to copy. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CopyDayButtons(onCopyDay: (() -> Unit)?, onCopyWeek: () -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (onCopyDay != null) OutlinedButton(onClick = onCopyDay) { Text(stringResource(Res.string.copy_day)) }
        TextButton(onClick = onCopyWeek) { Text(stringResource(Res.string.copy_week)) }
    }
}
