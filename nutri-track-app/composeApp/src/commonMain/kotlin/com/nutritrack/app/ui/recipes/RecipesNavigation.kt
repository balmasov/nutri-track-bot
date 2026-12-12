package com.nutritrack.app.ui.recipes

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.nav_recipes
import com.nutritrack.app.ui.navigation.RecipesGraph
import com.nutritrack.app.ui.navigation.PlaceholderScreen
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

/** The first screen of the Recipes tab. */
@Serializable
data object RecipesHome

/** Every screen of the Recipes tab. Add this tab's routes and `composable` entries here. */
@Suppress("UNUSED_PARAMETER") // used as soon as the tab has a second screen
fun NavGraphBuilder.recipesGraph(navController: NavHostController) {
    navigation<RecipesGraph>(startDestination = RecipesHome) {
        composable<RecipesHome> { PlaceholderScreen(stringResource(Res.string.nav_recipes)) }
    }
}
