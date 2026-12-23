package com.nutritrack.app.ui.more

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.ic_close
import com.nutritrack.app.resources.notice_maintenance
import com.nutritrack.app.resources.update_available
import com.nutritrack.app.resources.update_dismiss
import com.nutritrack.app.resources.update_open_store
import com.nutritrack.app.resources.update_required_text
import com.nutritrack.app.resources.update_required_title
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme
import com.nutritrack.shared.net.AppStatus
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource

/** The app's page in the store. The app never requests it: it is handed to the system when the user taps the link. */
internal const val STORE_URL = "https://play.google.com/store/apps/details?id=com.nutritrack.app"

/** The text of a notice of the server operator (`noticeKey` of the status answer); null: this version has none. */
internal fun noticeText(key: String?): StringResource? = when (key) {
    "maintenance" -> Res.string.notice_maintenance
    else -> null
}

/** Opens the store page. A phone with neither a store nor a browser does nothing, instead of crashing. */
@Composable
internal fun rememberOpenStore(): () -> Unit {
    val uriHandler = LocalUriHandler.current
    return remember(uriHandler) { { runCatching { uriHandler.openUri(STORE_URL) } } }
}

/**
 * The server no longer supports this version of the app: what stopped, what still works, and the way out. It stays
 * until the app is updated or the server supports the version again, so it cannot be closed.
 */
@Composable
internal fun UpdateRequiredCard(onOpenStore: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(Res.string.update_required_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(Res.string.update_required_text),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            Button(onClick = onOpenStore, modifier = Modifier.padding(top = 12.dp)) {
                Text(stringResource(Res.string.update_open_store))
            }
        }
    }
}

/** [UpdateRequiredCard] when an update is required; otherwise nothing, and no space either. */
@Composable
internal fun UpdateRequiredBanner(padding: PaddingValues = PaddingValues(16.dp)) {
    val status by LocalAppCore.current.core.appStatus.state.collectAsState()
    if (status.updateRequired) UpdateRequiredCard(rememberOpenStore(), Modifier.padding(padding))
}

/** "A new version is available": one line that opens the store page and can be closed until the next version. */
@Composable
internal fun UpdateAvailableRow(onOpenStore: () -> Unit, onDismiss: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(Res.string.update_available)) },
        supportingContent = { Text(stringResource(Res.string.update_open_store)) },
        trailingContent = {
            IconButton(onClick = onDismiss) { Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.update_dismiss)) }
        },
        modifier = Modifier.clickable(onClick = onOpenStore),
    )
}

@FoundationPreviews
@Composable
private fun UpdateRequiredCardPreview() = NutriTheme { UpdateRequiredCard({}) }

@FoundationPreviews
@Composable
private fun UpdateAvailableRowPreview() = NutriTheme { UpdateAvailableRow({}, {}) }
