package com.nutritrack.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_add
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.theme.tabular
import com.nutritrack.shared.diary.model.DisplayUnit
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The row for diary entries, search results, recipes and settings: a name, an optional second line, and an
 * optional right-aligned number in tabular figures. Texts wrap; the row grows, nothing is clipped. At large font
 * sizes the number goes under the name, so a name never breaks inside a word.
 *
 * A screen reader reads the row as one item (name, second line, value). [trailingAction] stays a separate
 * 48 dp target; anything the row can do by swipe or long press must also be reachable from it or from a menu.
 *
 * @param value a formatted number with its unit, e.g. "228 kcal"
 * @param valueSupporting a second right-aligned line, e.g. "60 g"
 * @param trailingAction usually a [RowActionButton]
 * @param onLongClick e.g. starts multi-select; whatever it does must also be a custom action or a menu item
 */
@Composable
fun NutriListRow(
    headline: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    value: String? = null,
    valueSupporting: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val rowModifier = if (onClick != null && onLongClick != null) {
        modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = onLongClickLabel)
    } else if (onClick != null) {
        modifier.clickable(onClick = onClick)
    } else {
        modifier.semantics(mergeDescendants = true) {}
    }
    // From 1.5 times the font size up, a phone has no room for the amount beside the name: a long word of the name
    // ("ADIRONDACK") would break inside the word. The amount then goes under the name, the action stays on the right.
    val stacked = LocalDensity.current.fontScale >= STACKED_FONT_SCALE
    val values = listOfNotNull(value, valueSupporting)
    val hasTrailing = if (stacked) trailingAction != null else values.isNotEmpty() || trailingAction != null
    val hasSupporting = supporting != null || (stacked && values.isNotEmpty())
    ListItem(
        headlineContent = { Text(headline) },
        modifier = rowModifier,
        supportingContent = if (!hasSupporting) null else {
            {
                Column {
                    supporting?.let { Text(it) }
                    if (stacked && values.isNotEmpty()) {
                        Text(
                            values.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium.tabular,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        leadingContent = leading,
        trailingContent = if (!hasTrailing) null else {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!stacked && values.isNotEmpty()) {
                        // At most about a third of a phone's width: a long amount ("1 serving (60 ml)", "200 g cooked")
                        // wraps instead of squeezing the name into a column of letters.
                        Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(max = TRAILING_MAX_WIDTH)) {
                            if (value != null) {
                                Text(
                                    value,
                                    style = MaterialTheme.typography.bodyMedium.tabular,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.End,
                                )
                            }
                            if (valueSupporting != null) {
                                Text(
                                    valueSupporting,
                                    style = MaterialTheme.typography.bodyMedium.tabular,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.End,
                                )
                            }
                        }
                    }
                    trailingAction?.invoke()
                }
            }
        },
        // Transparent: the row takes the colour of the card or screen it sits on.
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

private val TRAILING_MAX_WIDTH = 144.dp

/** The font scale from which the amount goes under the name (NutriListRowLayoutTest). */
private const val STACKED_FONT_SCALE = 1.5f

/** An icon button for a row ("+", edit, menu). The icon is 24 dp, the touch target 48 dp. */
@Composable
fun RowActionButton(
    icon: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(icon, contentDescription = contentDescription)
    }
}

@FoundationPreviews
@Composable
private fun NutriListRowPreview() = PreviewSurface {
    val format = LocalFormatters.current
    Column {
        NutriListRow(
            headline = "Oatmeal, dry",
            supporting = "USDA Foundation",
            value = format.kcalWithUnit(228.0),
            valueSupporting = format.amountWithUnit(60.0, DisplayUnit.G),
            onClick = {},
        )
        NutriListRow(
            headline = "Гречка отварная с курицей и овощами",
            value = format.kcalWithUnit(1312.4),
            valueSupporting = format.amountWithUnit(1250.0, DisplayUnit.OZ),
            trailingAction = {
                RowActionButton(painterResource(Res.drawable.ic_add), stringResource(Res.string.action_add), onClick = {})
            },
            onClick = {},
        )
        NutriListRow(headline = "Banana", value = format.kcalWithUnit(null))
    }
}
