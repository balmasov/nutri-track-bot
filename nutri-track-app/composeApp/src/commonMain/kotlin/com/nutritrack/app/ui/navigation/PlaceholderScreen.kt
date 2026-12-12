package com.nutritrack.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.nav_diary
import com.nutritrack.app.resources.placeholder_screen
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.theme.NutriTheme
import org.jetbrains.compose.resources.stringResource

/**
 * Stands in for a destination until its screen is built, and shows the frame a real screen uses: its own
 * `Scaffold` with a top bar and the shared snackbar host, content padded by the scaffold's insets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceholderScreen(title: String, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(title) }) },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding).padding(16.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(Res.string.placeholder_screen),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@FoundationPreviews
@Composable
private fun PlaceholderScreenPreview() = NutriTheme {
    PlaceholderScreen(stringResource(Res.string.nav_diary))
}
