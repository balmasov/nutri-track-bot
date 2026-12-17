package com.nutritrack.app.ui.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.ui.components.DatabaseBusyBanner
import com.nutritrack.app.ui.components.DatabaseBusyBannerInsets
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.diary.diaryGraph
import com.nutritrack.app.ui.more.Goals
import com.nutritrack.app.ui.more.moreGraph
import com.nutritrack.app.ui.recipes.RecipeCookedWeight
import com.nutritrack.app.ui.recipes.recipesGraph
import com.nutritrack.app.ui.report.reportGraph
import com.nutritrack.app.ui.students.studentsGraph
import com.nutritrack.app.ui.text.stringResource
import org.jetbrains.compose.resources.painterResource

/**
 * The frame around every screen: a navigation bar when the window is compact, a rail otherwise, and the
 * navigation host. Screens draw edge to edge; each screen's own `Scaffold` handles the status bar and keyboard.
 *
 * While a food database is imported or removed, a banner above the screens says that new entries appear a little
 * later ([DatabaseBusyBanner]); it then takes the status bar's place, so the screens do not leave it free again.
 */
@Composable
fun NutriAppShell(
    coachMode: Boolean = false,
    navController: NavHostController = rememberNavController(),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val destinations = visibleDestinations(coachMode)
    val app = LocalAppCore.current
    val packs by app.core.packs.state.collectAsState()
    val databaseBusy = packs.changingFoods

    // Coach mode turned off while Students is open: leave the tab that no longer exists.
    val onHiddenTab = TopLevelDestination.entries.any { it !in destinations && currentDestination.isIn(it) }
    LaunchedEffect(onHiddenTab) {
        if (onHiddenTab) navController.navigateToTopLevel(TopLevelDestination.DIARY)
    }

    // The app was opened with an invite link: the accept screen, on top of whatever is open.
    val inviteLink by app.inviteLink.collectAsState()
    LaunchedEffect(inviteLink) {
        val link = inviteLink ?: return@LaunchedEffect
        app.inviteLinkShown()
        navController.navigate(com.nutritrack.app.ui.coach.AcceptInvite(link))
    }

    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
        NavigationSuiteScaffold(
            navigationSuiteItems = {
                destinations.forEach { destination ->
                    item(
                        selected = currentDestination.isIn(destination),
                        onClick = { navController.navigateToTopLevel(destination) },
                        icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                        label = { NavigationLabel(stringResource(destination.label)) },
                    )
                }
            },
        ) {
            Column {
                if (databaseBusy) DatabaseBusyBanner()
                NavHost(
                    navController = navController,
                    startDestination = DiaryGraph,
                    modifier = Modifier.weight(1f)
                        .then(if (databaseBusy) Modifier.consumeWindowInsets(DatabaseBusyBannerInsets) else Modifier),
                ) {
                    diaryGraph(
                        navController,
                        onSetGoal = { navController.navigate(Goals) },
                        onEnterCookedWeight = { navController.navigate(RecipeCookedWeight) },
                    )
                    recipesGraph(navController)
                    reportGraph(navController, onOpenDay = { date ->
                        app.openDay(date)
                        navController.navigateToTopLevel(TopLevelDestination.DIARY)
                    })
                    studentsGraph(navController, onFoodDatabases = { navController.navigate(com.nutritrack.app.ui.more.FoodDatabases) })
                    moreGraph(navController)
                }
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

private fun NavDestination?.isIn(destination: TopLevelDestination): Boolean =
    this?.hierarchy?.any { it.hasRoute(destination.graph::class) } == true

/** Switches tabs: one copy of each tab, its inner back stack and state saved and restored. */
private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.graph) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
