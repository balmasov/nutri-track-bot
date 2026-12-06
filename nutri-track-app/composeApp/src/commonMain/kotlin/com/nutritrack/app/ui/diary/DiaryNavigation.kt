package com.nutritrack.app.ui.diary

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.nav_diary
import com.nutritrack.app.ui.navigation.DiaryGraph
import com.nutritrack.app.ui.navigation.PlaceholderScreen
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

/** The first screen of the Diary tab. */
@Serializable
data object DiaryHome

/** Every screen of the Diary tab. Add this tab's routes and `composable` entries here. */
@Suppress("UNUSED_PARAMETER") // used as soon as the tab has a second screen
fun NavGraphBuilder.diaryGraph(navController: NavHostController) {
    navigation<DiaryGraph>(startDestination = DiaryHome) {
        composable<DiaryHome> { PlaceholderScreen(stringResource(Res.string.nav_diary)) }
    }
}
