package com.nutritrack.app.ui.more

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.about_crash
import com.nutritrack.app.resources.about_free
import com.nutritrack.app.resources.about_licences
import com.nutritrack.app.resources.about_licences_state
import com.nutritrack.app.resources.about_not_medical
import com.nutritrack.app.resources.about_policy
import com.nutritrack.app.resources.about_policy_state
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

/**
 * More → About (UX foundation 3.12, 6.6): version, the licences of what is in the app, the privacy policy (our server's page,
 * opened in the browser), source code, that the app is free, and the
 * "not a medical device" note that Google Play asks health apps to show.
 */
@Composable
fun AboutScreen(
    version: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    policyUrl: String? = null,
    onLicences: () -> Unit = {},
    crashReportState: String? = null,
    onCrashReport: () -> Unit = {},
    debugRows: (@Composable () -> Unit)? = null,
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
                    headlineContent = { Text(stringResource(Res.string.about_licences)) },
                    supportingContent = { Text(stringResource(Res.string.about_licences_state)) },
                    modifier = Modifier.clickable(onClick = onLicences),
                )
            }
            if (policyUrl != null) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(Res.string.about_policy)) },
                        supportingContent = { Text(stringResource(Res.string.about_policy_state)) },
                        modifier = Modifier.clickable { uriHandler.openUri(policyUrl) },
                    )
                }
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
            // A debug build's settings (DebugTools); a release build has none.
            if (debugRows != null) item { debugRows() }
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
private fun AboutScreenPreview() = NutriTheme { AboutScreen(version = "0.1", onBack = {}) }
