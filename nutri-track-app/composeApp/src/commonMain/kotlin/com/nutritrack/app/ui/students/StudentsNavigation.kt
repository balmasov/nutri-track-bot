package com.nutritrack.app.ui.students

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.nav_students
import com.nutritrack.app.resources.students_empty
import com.nutritrack.app.ui.coach.ConfirmPhraseRoute
import com.nutritrack.app.ui.coach.OfflineBanner
import com.nutritrack.app.ui.coach.RecheckCard
import com.nutritrack.app.ui.coach.RecoveryPhraseRoute
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.navigation.StudentsGraph
import com.nutritrack.app.ui.text.stringResource
import kotlinx.serialization.Serializable

/** The first screen of the Students tab (coach mode only). */
@Serializable
data object StudentsHome

/** The occasional phrase re-check, started from the Students tab. */
@Serializable
data object StudentsRecheck

/** "See the words again" from the re-check. */
@Serializable
data object StudentsPhrase

/** Every screen of the Students tab (coach mode only). Add this tab's routes and `composable` entries here. */
fun NavGraphBuilder.studentsGraph(navController: NavHostController, onFoodDatabases: () -> Unit = {}) {
    navigation<StudentsGraph>(startDestination = StudentsHome) {
        composable<StudentsHome> {
            val app = LocalAppCore.current
            val status by app.p2.collectAsState()
            StudentsHomeScreen(
                recheckDue = status.recheckDue,
                offlineOnly = status.offlineOnly,
                onRecheck = { navController.navigate(StudentsRecheck) },
                onRecheckLater = { app.write({ p2.identity.snoozeRecheck() }) },
                onFoodDatabases = onFoodDatabases,
            )
        }
        composable<StudentsRecheck> {
            ConfirmPhraseRoute(
                onBack = { navController.popBackStack() },
                onSeeAgain = { navController.navigate(StudentsPhrase) },
                onConfirmed = { navController.popBackStack() },
                recheck = true,
            )
        }
        composable<StudentsPhrase> { RecoveryPhraseRoute(onBack = { navController.popBackStack() }, onNext = null) }
    }
}

/** Students (UX 3.8). The list comes with invites; for now the empty state, the phrase re-check and offline-only. */
@Composable
fun StudentsHomeScreen(
    recheckDue: Boolean,
    offlineOnly: Boolean,
    onRecheck: () -> Unit,
    onRecheckLater: () -> Unit,
    onFoodDatabases: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(stringResource(Res.string.nav_students)) },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
            if (offlineOnly) OfflineBanner(onFoodDatabases, Modifier.padding(bottom = 12.dp))
            if (recheckDue) RecheckCard(onCheck = onRecheck, onLater = onRecheckLater, modifier = Modifier.padding(bottom = 12.dp))
            Text(stringResource(Res.string.students_empty), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
