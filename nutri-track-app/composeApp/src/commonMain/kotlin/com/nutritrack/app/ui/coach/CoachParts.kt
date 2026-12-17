package com.nutritrack.app.ui.coach

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.coach_offline_banner
import com.nutritrack.app.resources.coach_offline_open
import com.nutritrack.app.resources.recheck_later
import com.nutritrack.app.resources.recheck_now
import com.nutritrack.app.resources.recheck_text
import com.nutritrack.app.resources.recheck_title
import com.nutritrack.app.resources.server_cannot_title
import com.nutritrack.app.resources.server_cannot_what
import com.nutritrack.app.resources.server_details
import com.nutritrack.app.resources.server_details_title
import com.nutritrack.app.resources.server_sees_id
import com.nutritrack.app.resources.server_sees_ip
import com.nutritrack.app.resources.server_sees_meta
import com.nutritrack.app.resources.server_sees_title
import com.nutritrack.app.resources.coach_close
import com.nutritrack.app.ui.text.stringResource

/** A section title inside a coach screen. */
@Composable
internal fun CoachHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
internal fun Body(text: String, modifier: Modifier = Modifier, muted: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(vertical = 4.dp),
    )
}

@Composable
private fun Bullet(text: String) {
    Row(Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp)) {
        Text("•  ", style = MaterialTheme.typography.bodyMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** "Our server will see / cannot see" of UX 6.3: the same list on the Turn on screen, Privacy and the invite. */
@Composable
internal fun ServerSeesList(modifier: Modifier = Modifier) {
    Column(modifier) {
        CoachHeading(stringResource(Res.string.server_sees_title))
        Bullet(stringResource(Res.string.server_sees_id))
        Bullet(stringResource(Res.string.server_sees_meta))
        Bullet(stringResource(Res.string.server_sees_ip))
        CoachHeading(stringResource(Res.string.server_cannot_title))
        Bullet(stringResource(Res.string.server_cannot_what))
    }
}

/** "Details": the full text of what the server keeps and for how long. */
@Composable
internal fun ServerDetailsDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.server_details_title)) },
        text = {
            // Scrolls: at large font sizes the list and the paragraph are taller than the dialog.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ServerSeesList()
                Body(stringResource(Res.string.server_details), Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.coach_close)) } },
    )
}

/**
 * Two actions of equal weight (UX 6.3, 3.11: the least-sharing choice is never the weaker-looking one): both are
 * outlined buttons of the same size. They wrap under each other at large font sizes.
 */
@Composable
internal fun EqualButtons(
    first: String,
    onFirst: () -> Unit,
    second: String,
    onSecond: () -> Unit,
    modifier: Modifier = Modifier,
    secondEnabled: Boolean = true,
) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, androidx.compose.ui.Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = onFirst, modifier = Modifier.widthIn(min = 140.dp)) { Text(first) }
        OutlinedButton(onClick = onSecond, enabled = secondEnabled, modifier = Modifier.widthIn(min = 140.dp)) { Text(second) }
    }
}

/** Offline-only mode blocks the relay: coach screens say so, with the way out (UX 5.3). */
@Composable
internal fun OfflineBanner(onFoodDatabases: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp)) {
            Body(stringResource(Res.string.coach_offline_banner))
            TextButton(onClick = onFoodDatabases) { Text(stringResource(Res.string.coach_offline_open)) }
        }
    }
}

/** The occasional re-check of the recovery phrase (UX 6.5): snoozable, with the reason stated. */
@Composable
internal fun RecheckCard(onCheck: () -> Unit, onLater: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(Res.string.recheck_title), style = MaterialTheme.typography.titleMedium)
            Body(stringResource(Res.string.recheck_text))
            EqualButtons(stringResource(Res.string.recheck_later), onLater, stringResource(Res.string.recheck_now), onCheck)
        }
    }
}
