package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.ic_hourglass
import com.nutritrack.app.resources.recipe_continue
import com.nutritrack.app.resources.recipe_enter_weight
import com.nutritrack.app.resources.recipe_ingredients_title
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.PreviewSurface
import com.nutritrack.shared.recipe.VersionStatus
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Diary's "cooking" banner: while a recipe waits for its cooked weight, it says so and opens step 3 of the
 * builder. Nothing is shown for a draft (it is on the Recipes list) or when nothing is cooking.
 */
@Composable
fun CookingBanner(onEnterWeight: () -> Unit, modifier: Modifier = Modifier) {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val cooking by produceState<Pair<UnfinishedRecipe, LocalDate>?>(null, version) {
        value = app.io { loadUnfinished()?.takeIf { it.cooking }?.let { it to diary.today() } }
    }
    cooking?.let { (unfinished, today) ->
        UnfinishedCard(unfinished, today, onResume = { onEnterWeight() }, modifier = modifier)
    }
}

/**
 * The unfinished version as a card: "Borscht", "cooking since 14:20" and the button that takes it up again
 * ("Enter weight", or "Continue" for a draft). The name and the state are read as one item; the button is its own.
 *
 * @param onResume opens the step the version waits at
 * @param onOpenAmounts opens its ingredients (while it cooks the amounts can still be changed); null: not offered
 */
@Composable
internal fun UnfinishedCard(
    unfinished: UnfinishedRecipe,
    today: LocalDate,
    onResume: (BuilderStep) -> Unit,
    modifier: Modifier = Modifier,
    onOpenAmounts: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            val texts = if (onOpenAmounts != null) {
                Modifier.clickable(onClickLabel = stringResource(Res.string.recipe_ingredients_title), onClick = onOpenAmounts)
            } else {
                Modifier.semantics(mergeDescendants = true) {}
            }
            Row(
                Modifier.fillMaxWidth().then(texts),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(painterResource(Res.drawable.ic_hourglass), contentDescription = null)
                Column(Modifier.weight(1f)) {
                    Text(unfinished.name, style = MaterialTheme.typography.titleMedium)
                    Text(unfinishedStateText(unfinished, today), style = MaterialTheme.typography.bodyMedium)
                }
            }
            FilledTonalButton(onClick = { onResume(unfinished.resumeAt) }, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(if (unfinished.cooking) Res.string.recipe_enter_weight else Res.string.recipe_continue))
            }
        }
    }
}

@FoundationPreviews
@Composable
private fun UnfinishedCardPreview() = PreviewSurface {
    val today = LocalDate(2026, 12, 5)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        UnfinishedCard(
            UnfinishedRecipe(1, 1, "Borscht", VersionStatus.COOKING, LocalDateTime(2026, 12, 5, 14, 20), 5),
            today, onResume = {}, onOpenAmounts = {},
        )
        UnfinishedCard(
            UnfinishedRecipe(2, 2, "Гречка с курицей и овощами", VersionStatus.COOKING, LocalDateTime(2026, 12, 4, 21, 5), 3),
            today, onResume = {},
        )
        UnfinishedCard(UnfinishedRecipe(3, 3, "Chicken soup", VersionStatus.DRAFT, null, 2), today, onResume = {})
    }
}
