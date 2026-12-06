package com.nutritrack.app.ui.more

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.nav_more
import com.nutritrack.app.ui.navigation.MoreGraph
import com.nutritrack.app.ui.navigation.PlaceholderScreen
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

/** The first screen of the More tab. */
@Serializable
data object MoreHome

/** Every screen of the More tab. Add this tab's routes and `composable` entries here. */
@Suppress("UNUSED_PARAMETER") // used as soon as the tab has a second screen
fun NavGraphBuilder.moreGraph(navController: NavHostController) {
    navigation<MoreGraph>(startDestination = MoreHome) {
        composable<MoreHome> { PlaceholderScreen(stringResource(Res.string.nav_more)) }
    }
}
