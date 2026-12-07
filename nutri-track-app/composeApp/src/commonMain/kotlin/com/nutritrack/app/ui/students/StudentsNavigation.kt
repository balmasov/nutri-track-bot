package com.nutritrack.app.ui.students

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.nav_students
import com.nutritrack.app.ui.navigation.PlaceholderScreen
import com.nutritrack.app.ui.navigation.StudentsGraph
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

/** The first screen of the Students tab (coach mode only). */
@Serializable
data object StudentsHome

/** Every screen of the Students tab (coach mode only). Add this tab's routes and `composable` entries here. */
@Suppress("UNUSED_PARAMETER") // used as soon as the tab has a second screen
fun NavGraphBuilder.studentsGraph(navController: NavHostController) {
    navigation<StudentsGraph>(startDestination = StudentsHome) {
        composable<StudentsHome> { PlaceholderScreen(stringResource(Res.string.nav_students)) }
    }
}
