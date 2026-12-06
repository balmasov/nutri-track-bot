package com.nutritrack.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.macro_protein
import com.nutritrack.app.resources.nutrient_calories
import com.nutritrack.app.resources.progress_description
import com.nutritrack.app.resources.progress_left
import com.nutritrack.app.resources.progress_of_goal
import com.nutritrack.app.resources.progress_over
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.format.SpokenUnit
import com.nutritrack.app.ui.format.spokenQuantity
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.app.ui.theme.tabular
import org.jetbrains.compose.resources.stringResource

object GoalProgressBarDefaults {
    /** Bar thickness for calories. */
    val CalorieThickness: Dp = 8.dp

    /** Bar thickness for one macro. */
    val MacroThickness: Dp = 4.dp

    internal val MarkWidth: Dp = 2.dp
    internal val MarkGap: Dp = 2.dp
    internal val MarkOverhang: Dp = 3.dp

    /** However far over the goal, the part up to the goal keeps at least this share of the width. */
    internal const val MIN_GOAL_FRACTION = 0.25f
}

/**
 * Where the parts of the bar are, as fractions of its width: solid fill from 0 to [fill], the goal mark at
 * [mark], and, when [over] is true, the striped over-goal part from [mark] to the end.
 */
internal data class GoalBarGeometry(val fill: Float, val mark: Float, val over: Boolean)

internal fun goalBarGeometry(value: Double?, goal: Double): GoalBarGeometry {
    val known = value?.takeIf { it.isFinite() && it > 0 } ?: 0.0
    if (!goal.isFinite() || goal <= 0) return GoalBarGeometry(fill = 0f, mark = 1f, over = false)
    if (known <= goal) return GoalBarGeometry(fill = (known / goal).toFloat(), mark = 1f, over = false)
    val mark = (goal / known).toFloat().coerceAtLeast(GoalProgressBarDefaults.MIN_GOAL_FRACTION)
    return GoalBarGeometry(fill = mark, mark = mark, over = true)
}

/**
 * A bar with a goal mark (a bullet graph). Under the goal the mark is at the end of the track. Over the goal
 * the scale changes so the mark moves left, and the part past it has the same hue with stripes: no red, no
 * warning. The numbers next to the bar carry the value; the bar is a glance aid.
 *
 * @param value the amount so far; `null` (unknown) draws an empty bar
 * @param goal the goal in the same unit, above zero
 * @param color `primary` for calories, `NutriTheme.macroColors` for a macro
 * @param contentDescription full words for screen readers, e.g. "Protein, 92 of 140 grams"; pass `null` when a
 * parent already describes the bar
 */
@Composable
fun GoalProgressBar(
    value: Double?,
    goal: Double,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    thickness: Dp = GoalProgressBarDefaults.CalorieThickness,
    contentDescription: String? = null,
) {
    val geometry = goalBarGeometry(value, goal)
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val markColor = MaterialTheme.colorScheme.onSurface
    val progress = if (geometry.over) 1f else geometry.fill

    Canvas(
        modifier
            .fillMaxWidth()
            .height(thickness + GoalProgressBarDefaults.MarkOverhang * 2)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                if (contentDescription != null) this.contentDescription = contentDescription
            },
    ) {
        if (layoutDirection == LayoutDirection.Rtl) {
            scale(scaleX = -1f, scaleY = 1f) { drawGoalBar(geometry, thickness, color, trackColor, markColor) }
        } else {
            drawGoalBar(geometry, thickness, color, trackColor, markColor)
        }
    }
}

private fun DrawScope.drawGoalBar(geometry: GoalBarGeometry, thickness: Dp, color: Color, track: Color, mark: Color) {
    val barHeight = thickness.toPx()
    val top = (size.height - barHeight) / 2
    val markWidth = GoalProgressBarDefaults.MarkWidth.toPx()
    val gap = GoalProgressBarDefaults.MarkGap.toPx()
    val markCenter = (geometry.mark * size.width).coerceIn(markWidth / 2, size.width - markWidth / 2)
    val radius = CornerRadius(barHeight / 2)

    // Up to the goal: track, then the solid fill. A gap keeps the mark clear of both.
    val beforeMark = Rect(0f, top, markCenter - markWidth / 2 - gap, top + barHeight)
    if (beforeMark.width > 0) {
        clipPath(Path().apply { addRoundRect(RoundRect(beforeMark, radius)) }) {
            drawRect(track, beforeMark.topLeft, beforeMark.size)
            val fillWidth = if (geometry.over) beforeMark.width else geometry.fill * beforeMark.width
            drawRect(color, beforeMark.topLeft, Size(fillWidth, barHeight))
        }
    }

    // Past the goal: the same hue, lighter, with diagonal stripes.
    val afterMark = Rect(markCenter + markWidth / 2 + gap, top, size.width, top + barHeight)
    if (geometry.over && afterMark.width > 0) {
        clipPath(Path().apply { addRoundRect(RoundRect(afterMark, radius)) }) {
            drawRect(color.copy(alpha = STRIPE_BASE_ALPHA), afterMark.topLeft, afterMark.size)
            val step = barHeight.coerceAtLeast(MIN_STRIPE_STEP.toPx())
            var x = afterMark.left - barHeight
            while (x < afterMark.right) {
                drawLine(color, Offset(x, afterMark.bottom), Offset(x + barHeight, afterMark.top), strokeWidth = step * 0.4f)
                x += step
            }
        }
    }

    drawRoundRect(
        color = mark,
        topLeft = Offset(markCenter - markWidth / 2, 0f),
        size = Size(markWidth, size.height),
        cornerRadius = CornerRadius(markWidth / 2),
    )
}

private const val STRIPE_BASE_ALPHA = 0.35f
private val MIN_STRIPE_STEP = 6.dp

/**
 * A labelled bar: name, numbers, then the bar. The texts wrap instead of clipping at large font sizes.
 *
 * @param valueText formatted by the caller, e.g. "1,450 of 2,000 kcal" (`progress_of_goal`)
 * @param statusText e.g. "550 left" or "140 over" (`progress_left`, `progress_over`), in the normal text colour
 * @param contentDescription replaces the texts for screen readers ("Protein, 92 of 140 grams")
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalProgressRow(
    label: String,
    value: Double?,
    goal: Double,
    valueText: String,
    modifier: Modifier = Modifier,
    statusText: String? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    thickness: Dp = GoalProgressBarDefaults.CalorieThickness,
    contentDescription: String? = null,
) {
    val geometry = goalBarGeometry(value, goal)
    val semantics = if (contentDescription != null) {
        Modifier.clearAndSetSemantics {
            this.contentDescription = contentDescription
            progressBarRangeInfo = ProgressBarRangeInfo(if (geometry.over) 1f else geometry.fill, 0f..1f)
        }
    } else {
        Modifier.semantics(mergeDescendants = true) {}
    }
    Column(modifier.fillMaxWidth().then(semantics), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(valueText, style = MaterialTheme.typography.bodyMedium.tabular)
            if (statusText != null) {
                Text(
                    statusText,
                    style = MaterialTheme.typography.bodyMedium.tabular,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        GoalProgressBar(value, goal, color = color, thickness = thickness)
    }
}

@FoundationPreviews
@Composable
private fun GoalProgressPreview() = PreviewSurface {
    val format = LocalFormatters.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        GoalProgressRow(
            label = stringResource(Res.string.nutrient_calories),
            value = 1450.0,
            goal = 2000.0,
            valueText = stringResource(Res.string.progress_of_goal, format.kcal(1450.0), format.kcalWithUnit(2000.0)),
            statusText = stringResource(Res.string.progress_left, format.kcal(550.0)),
        )
        GoalProgressRow(
            label = stringResource(Res.string.nutrient_calories),
            value = 2140.0,
            goal = 2000.0,
            valueText = stringResource(Res.string.progress_of_goal, format.kcal(2140.0), format.kcalWithUnit(2000.0)),
            statusText = stringResource(Res.string.progress_over, format.kcal(140.0)),
        )
        GoalProgressRow(
            label = stringResource(Res.string.macro_protein),
            value = 92.5,
            goal = 140.0,
            valueText = stringResource(Res.string.progress_of_goal, format.macro(92.5), format.macroWithUnit(140.0)),
            statusText = stringResource(Res.string.progress_left, format.macroWithUnit(47.5)),
            color = NutriTheme.macroColors.protein,
            thickness = GoalProgressBarDefaults.MacroThickness,
            contentDescription = stringResource(
                Res.string.progress_description,
                stringResource(Res.string.macro_protein),
                format.macro(92.5),
                spokenQuantity(140.0, SpokenUnit.GRAMS),
            ),
        )
    }
}
