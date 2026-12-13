package com.nutritrack.app.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.recipe_cooking_again
import com.nutritrack.app.resources.recipe_discard
import com.nutritrack.app.resources.recipe_unfinished_cooking
import com.nutritrack.app.resources.recipe_unfinished_draft
import com.nutritrack.app.resources.recipe_unfinished_finish
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.recipe.RecipeVersion
import com.nutritrack.shared.recipe.UnfinishedRecipeException
import com.nutritrack.shared.recipe.VersionStatus
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/** What begins a new unfinished version: a new recipe, another cooking of one, or a change to one. */
internal sealed interface RecipeAction {
    data class New(val name: String) : RecipeAction

    data class CookAgain(val recipeId: Long) : RecipeAction

    data class Edit(val recipeId: Long) : RecipeAction
}

/**
 * Begins recipes, one unfinished version at a time. When another version is still unfinished the domain refuses
 * ([UnfinishedRecipeException]) and nothing is dropped silently: [question] is set and the user decides whether to
 * finish that one or to discard it ([UnfinishedQuestion] shows it).
 *
 * @param open opens a builder step for the version that is unfinished now
 */
@Stable
internal class RecipeStarter(
    private val app: AppCore,
    private val messages: SnackbarHostState,
    private val open: (BuilderStep) -> Unit,
) {
    /** The action that waits for the user's answer about [name], the version that is still unfinished. */
    data class Question(val action: RecipeAction, val name: String, val cooking: Boolean, val resumeAt: BuilderStep)

    var question by mutableStateOf<Question?>(null)
        private set

    fun run(action: RecipeAction, discardUnfinished: Boolean = false) {
        app.scope.launch {
            val outcome = app.io {
                try {
                    Outcome.Started(begin(action, discardUnfinished))
                } catch (e: UnfinishedRecipeException) {
                    Outcome.Refused(e.unfinished)
                }
            }
            when (outcome) {
                is Outcome.Refused -> {
                    val unfinished = outcome.unfinished
                    question = Question(action, unfinished.recipeName, unfinished.status == VersionStatus.COOKING, BuilderStep.resume(unfinished.status))
                }
                is Outcome.Started -> {
                    app.changed()
                    val version = outcome.version ?: return@launch
                    val next = if (action is RecipeAction.CookAgain) BuilderStep.afterCookAgain(version) else BuilderStep.INGREDIENTS
                    if (next != null) {
                        open(next)
                    } else {
                        // Cooking again needs no screen: the version waits on top of the list and on the Diary.
                        messages.currentSnackbarData?.dismiss()
                        messages.showSnackbar(getString(Res.string.recipe_cooking_again, version.recipeName))
                    }
                }
            }
        }
    }

    /** "Finish": take the unfinished version up again instead. */
    fun finish() {
        question?.let { open(it.resumeAt) }
        question = null
    }

    /** "Discard": drop the unfinished version and do what was asked. */
    fun discard() {
        question?.let { run(it.action, discardUnfinished = true) }
        question = null
    }

    fun cancel() {
        question = null
    }

    private fun NutriCore.begin(action: RecipeAction, discard: Boolean): RecipeVersion? = when (action) {
        is RecipeAction.New -> recipes.start(action.name, discard)
        is RecipeAction.CookAgain -> recipes.cookAgain(action.recipeId, discard)
        is RecipeAction.Edit -> recipes.edit(action.recipeId, discard)
    }

    private sealed interface Outcome {
        data class Started(val version: RecipeVersion?) : Outcome

        data class Refused(val unfinished: RecipeVersion) : Outcome
    }
}

@Composable
internal fun rememberRecipeStarter(open: (BuilderStep) -> Unit): RecipeStarter {
    val app = LocalAppCore.current
    val messages = LocalSnackbarHostState.current
    val currentOpen by rememberUpdatedState(open)
    return remember(app, messages) { RecipeStarter(app, messages) { currentOpen(it) } }
}

/** "Borscht is still waiting for its cooked weight. Finish it, or discard it?" */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UnfinishedQuestion(starter: RecipeStarter) {
    val question = starter.question ?: return
    AlertDialog(
        onDismissRequest = starter::cancel,
        text = {
            Text(stringResource(if (question.cooking) Res.string.recipe_unfinished_cooking else Res.string.recipe_unfinished_draft, question.name))
        },
        confirmButton = { TextButton(onClick = starter::finish) { Text(stringResource(Res.string.recipe_unfinished_finish)) } },
        dismissButton = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = starter::cancel) { Text(stringResource(Res.string.action_cancel)) }
                TextButton(onClick = starter::discard) { Text(stringResource(Res.string.recipe_discard)) }
            }
        },
    )
}
