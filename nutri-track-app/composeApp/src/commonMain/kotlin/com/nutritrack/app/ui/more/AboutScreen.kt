package com.nutritrack.app.ui.more

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.about_crash
import com.nutritrack.app.resources.about_free
import com.nutritrack.app.resources.about_licence
import com.nutritrack.app.resources.about_licence_state
import com.nutritrack.app.resources.about_not_medical
import com.nutritrack.app.resources.about_pad_texts
import com.nutritrack.app.resources.about_pad_texts_note
import com.nutritrack.app.resources.about_source
import com.nutritrack.app.resources.about_title
import com.nutritrack.app.resources.about_version
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme

/** The public source code. Opened in the browser only when the user taps it; the app itself makes no request. */
const val SOURCE_CODE_URL = "https://github.com/balmasov/nutri-track-bot"

/** The version shown in About; keep in step with `versionName` in androidApp/build.gradle.kts. */
const val APP_VERSION = "0.1"

/**
 * More → About (UX foundation 3.12, 6.6): version, licence, source code, that the app is free, and the
 * "not a medical device" note that Google Play asks health apps to show.
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    version: String = APP_VERSION,
    crashReportState: String? = null,
    onCrashReport: () -> Unit = {},
    padTexts: Boolean? = null,
    onPadTexts: (Boolean) -> Unit = {},
) {
    val uriHandler = LocalUriHandler.current
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.about_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { innerPadding ->
        LazyColumn(contentPadding = innerPadding) {
            item {
                ListItem(
                    headlineContent = { Text(stringResource(Res.string.about_version)) },
                    supportingContent = { Text(version) },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(Res.string.about_licence)) },
                    supportingContent = { Text(stringResource(Res.string.about_licence_state)) },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(Res.string.about_source)) },
                    supportingContent = { Text(SOURCE_CODE_URL) },
                    modifier = Modifier.clickable { uriHandler.openUri(SOURCE_CODE_URL) },
                )
            }
            if (crashReportState != null) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(Res.string.about_crash)) },
                        supportingContent = { Text(crashReportState) },
                        modifier = Modifier.clickable(onClick = onCrashReport),
                    )
                }
            }
            if (padTexts != null) {
                // A debug build's setting (DebugTools); a release build has no such row.
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(Res.string.about_pad_texts)) },
                        supportingContent = { Text(stringResource(Res.string.about_pad_texts_note)) },
                        trailingContent = { Switch(checked = padTexts, onCheckedChange = null) },
                        modifier = Modifier.toggleable(value = padTexts, role = Role.Switch, onValueChange = onPadTexts),
                    )
                }
            }
            item {
                Text(
                    stringResource(Res.string.about_free),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            item {
                Text(
                    stringResource(Res.string.about_not_medical),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@FoundationPreviews
@Composable
private fun AboutScreenPreview() = NutriTheme { AboutScreen(onBack = {}) }
