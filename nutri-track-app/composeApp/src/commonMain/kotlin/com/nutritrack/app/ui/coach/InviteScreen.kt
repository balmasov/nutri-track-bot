package com.nutritrack.app.ui.coach

import com.nutritrack.app.ui.more.UpdateRequiredCard
import com.nutritrack.app.ui.more.rememberOpenStore
import com.nutritrack.shared.p2.RelayProblem
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.invite_cancel
import com.nutritrack.app.resources.invite_copy
import com.nutritrack.app.resources.invite_failed
import com.nutritrack.app.resources.invite_how
import com.nutritrack.app.resources.invite_making
import com.nutritrack.app.resources.invite_qr_description
import com.nutritrack.app.resources.invite_retry
import com.nutritrack.app.resources.invite_share
import com.nutritrack.app.resources.invite_show
import com.nutritrack.app.resources.invite_title
import com.nutritrack.app.resources.invite_valid
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.util.QrCode

/** The invite screen's content. */
sealed interface InviteUi {
    data object Making : InviteUi
    data class Ready(val link: String, val validUntil: String, val busy: Boolean = false) : InviteUi
    data class Failed(val problem: RelayProblem) : InviteUi
}

/**
 * "Invite a student" (UX 3.8 [+]): the QR code and the link of one invite, valid once for 7 days. The link is
 * selectable; Copy and Share are equal; Cancel takes it back on the server.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InviteScreen(
    state: InviteUi,
    onBack: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onFoodDatabases: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(stringResource(Res.string.invite_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (state) {
                InviteUi.Making -> {
                    CircularProgressIndicator(Modifier.padding(24.dp))
                    Body(stringResource(Res.string.invite_making))
                }
                is InviteUi.Failed -> {
                    when (state.problem) {
                        RelayProblem.OFFLINE_ONLY -> OfflineBanner(onFoodDatabases)
                        RelayProblem.UPDATE_REQUIRED -> UpdateRequiredCard(rememberOpenStore())
                        RelayProblem.UNREACHABLE, RelayProblem.REFUSED -> {
                            Body(stringResource(Res.string.invite_failed), Modifier.fillMaxWidth())
                            Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(Res.string.invite_retry)) }
                        }
                    }
                }
                is InviteUi.Ready -> {
                    Body(stringResource(Res.string.invite_show), Modifier.fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                    val description = stringResource(Res.string.invite_qr_description)
                    QrImage(
                        QrCode.encode(state.link),
                        Modifier.widthIn(max = 320.dp).fillMaxWidth().semantics { contentDescription = description },
                    )
                    Spacer(Modifier.height(16.dp))
                    SelectionContainer {
                        Text(state.link, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(8.dp))
                    Body(stringResource(Res.string.invite_valid, state.validUntil), Modifier.fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = onCopy) { Text(stringResource(Res.string.invite_copy)) }
                        OutlinedButton(onClick = onShare) { Text(stringResource(Res.string.invite_share)) }
                    }
                    Spacer(Modifier.height(16.dp))
                    Body(stringResource(Res.string.invite_how), Modifier.fillMaxWidth(), muted = true)
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onCancel, enabled = !state.busy, modifier = Modifier.align(Alignment.Start)) {
                        Text(stringResource(Res.string.invite_cancel))
                    }
                }
            }
        }
    }
}

/** A QR code drawn black on white with its quiet zone, whatever the theme (scanners need the contrast). */
@Composable
fun QrImage(qr: QrCode, modifier: Modifier = Modifier) {
    Box(modifier.aspectRatio(1f).background(Color.White, RoundedCornerShape(8.dp))) {
        Canvas(Modifier.fillMaxSize()) {
            val quiet = 4
            val cells = qr.size + quiet * 2
            val cell = size.minDimension / cells
            for (row in 0 until qr.size) for (col in 0 until qr.size) {
                if (!qr.dark(row, col)) continue
                drawRect(
                    Color.Black,
                    topLeft = Offset((col + quiet) * cell, (row + quiet) * cell),
                    // A hair larger, so that neighbouring cells leave no seams at fractional sizes.
                    size = Size(cell + 0.5f, cell + 0.5f),
                )
            }
        }
    }
}
