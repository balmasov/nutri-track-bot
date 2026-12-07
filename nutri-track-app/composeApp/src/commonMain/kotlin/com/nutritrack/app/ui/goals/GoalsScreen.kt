package com.nutritrack.app.ui.goals

import androidx.compose.runtime.Composable
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.more_goals
import com.nutritrack.app.ui.navigation.PlaceholderScreen
import org.jetbrains.compose.resources.stringResource

/** TEMPORARY stub until the real Goals screen (stage1-goals) is merged; drop this commit at merge. */
@Composable
fun GoalsScreen(onBack: () -> Unit) {
    PlaceholderScreen(title = stringResource(Res.string.more_goals), onBack = onBack)
}
