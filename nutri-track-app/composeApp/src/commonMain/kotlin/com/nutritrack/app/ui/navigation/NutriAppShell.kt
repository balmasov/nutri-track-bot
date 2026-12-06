package com.nutritrack.app.ui.navigation

import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.diary.diaryGraph
import com.nutritrack.app.ui.more.moreGraph
import com.nutritrack.app.ui.recipes.recipesGraph
import com.nutritrack.app.ui.report.reportGraph
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The frame around every screen: a navigation bar when the window is compact, a rail otherwise, and the
 * navigation host. Screens draw edge to edge; each screen's own `Scaffold` handles the status bar and keyboard.
 */
@Composable
fun NutriAppShell(navController: NavHostController = rememberNavController()) {
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
        NavigationSuiteScaffold(
            navigationSuiteItems = {
                TopLevelDestination.entries.forEach { destination ->
                    item(
                        selected = currentDestination?.hierarchy?.any { it.hasRoute(destination.graph::class) } == true,
                        onClick = { navController.navigateToTopLevel(destination) },
                        icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                        label = { NavigationLabel(stringResource(destination.label)) },
                    )
                }
            },
        ) {
            NavHost(navController = navController, startDestination = DiaryGraph) {
                diaryGraph(navController)
                recipesGraph(navController)
                reportGraph(navController)
                moreGraph(navController)
            }
        }
    }
}

/**
 * A destination label. Four or five labels share the width of a phone, so their font scale is capped: beyond
 * it a word like «Дневник» would break in the middle. Everything inside the screens still scales to 200 %.
 */
@Composable
private fun NavigationLabel(text: String) {
    val density = LocalDensity.current
    val capped = remember(density) {
        Density(density.density, density.fontScale.coerceAtMost(MAX_LABEL_FONT_SCALE))
    }
    CompositionLocalProvider(LocalDensity provides capped) {
        Text(text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

private const val MAX_LABEL_FONT_SCALE = 1.3f

/** Switches tabs: one copy of each tab, its inner back stack and state saved and restored. */
private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.graph) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
