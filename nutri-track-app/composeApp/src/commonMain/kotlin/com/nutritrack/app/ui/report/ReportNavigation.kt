package com.nutritrack.app.ui.report

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.nav_report
import com.nutritrack.app.ui.navigation.ReportGraph
import com.nutritrack.app.ui.navigation.PlaceholderScreen
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

/** The first screen of the Report tab. */
@Serializable
data object ReportHome

/** Every screen of the Report tab. Add this tab's routes and `composable` entries here. */
@Suppress("UNUSED_PARAMETER") // used as soon as the tab has a second screen
fun NavGraphBuilder.reportGraph(navController: NavHostController) {
    navigation<ReportGraph>(startDestination = ReportHome) {
        composable<ReportHome> { PlaceholderScreen(stringResource(Res.string.nav_report)) }
    }
}
