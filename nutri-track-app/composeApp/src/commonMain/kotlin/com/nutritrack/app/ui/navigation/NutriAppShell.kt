package com.nutritrack.app.ui.navigation

import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
                        label = { Text(stringResource(destination.label)) },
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

/** Switches tabs: one copy of each tab, its inner back stack and state saved and restored. */
private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.graph) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
