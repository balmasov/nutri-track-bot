package com.nutritrack.app.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.welcome_language
import com.nutritrack.app.resources.welcome_language_en
import com.nutritrack.app.resources.welcome_language_ru
import com.nutritrack.app.resources.welcome_point_free
import com.nutritrack.app.resources.welcome_point_local
import com.nutritrack.app.resources.welcome_restore
import com.nutritrack.app.resources.welcome_start
import com.nutritrack.app.resources.welcome_system_backup
import com.nutritrack.app.resources.welcome_title
import com.nutritrack.app.resources.welcome_units
import com.nutritrack.app.resources.welcome_units_grams
import com.nutritrack.app.resources.welcome_units_ounces
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.diary.model.DisplayUnit
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Step 1 of the first run (UX foundation 5.1): what the app is, where the diary lives, language and units
 * (preselected from the device), Start, and "Restore from a backup". No account, no permissions, no quiz.
 *
 * @param language "en" or "ru": the language the UI shows now
 */
@Composable
fun WelcomeScreen(
    language: String,
    unit: DisplayUnit,
    onLanguageChange: (String) -> Unit,
    onUnitChange: (DisplayUnit) -> Unit,
    onStart: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier, snackbarHost = { NutriSnackbarHost() }) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(Res.string.welcome_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Bullet(stringResource(Res.string.welcome_point_local))
            Bullet(stringResource(Res.string.welcome_point_free))
            Text(
                stringResource(Res.string.welcome_system_backup),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(8.dp))
            Choice(
                label = Res.string.welcome_language,
                options = listOf("en" to Res.string.welcome_language_en, "ru" to Res.string.welcome_language_ru),
                selected = language,
                onSelect = onLanguageChange,
            )
            Choice(
                label = Res.string.welcome_units,
                options = listOf(DisplayUnit.G to Res.string.welcome_units_grams, DisplayUnit.OZ to Res.string.welcome_units_ounces),
                selected = unit,
                onSelect = onUnitChange,
            )

            Spacer(Modifier.height(16.dp))
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.welcome_start))
            }
            TextButton(onClick = onRestore, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(Res.string.welcome_restore))
            }
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // A dot drawn, not typed: a screen reader reads only the sentence.
        Box(
            Modifier
                .padding(top = 10.dp)
                .size(6.dp)
                .background(MaterialTheme.colorScheme.onSurface, CircleShape),
        )
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choice(label: StringResource, options: List<Pair<T, StringResource>>, selected: T, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (value, text) ->
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                ) {
                    Text(stringResource(text))
                }
            }
        }
    }
}

@FoundationPreviews
@Composable
private fun WelcomeScreenPreview() = NutriTheme {
    WelcomeScreen(
        language = "en",
        unit = DisplayUnit.G,
        onLanguageChange = {},
        onUnitChange = {},
        onStart = {},
        onRestore = {},
    )
}
