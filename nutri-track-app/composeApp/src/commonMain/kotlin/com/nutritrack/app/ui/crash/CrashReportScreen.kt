package com.nutritrack.app.ui.crash

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.CrashReport
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.crash_copied
import com.nutritrack.app.resources.crash_copy
import com.nutritrack.app.resources.crash_delete
import com.nutritrack.app.resources.crash_none
import com.nutritrack.app.resources.crash_note
import com.nutritrack.app.resources.crash_offer_later
import com.nutritrack.app.resources.crash_offer_see
import com.nutritrack.app.resources.crash_offer_text
import com.nutritrack.app.resources.crash_offer_title
import com.nutritrack.app.resources.crash_save
import com.nutritrack.app.resources.crash_save_failed
import com.nutritrack.app.resources.crash_saved
import com.nutritrack.app.resources.crash_share
import com.nutritrack.app.resources.crash_title
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.export.rememberFileSaver
import com.nutritrack.app.ui.export.rememberFileSharer
import com.nutritrack.app.ui.export.rememberTextCopier
import com.nutritrack.app.ui.theme.NutriTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/**
 * The crash report (UX foundation 5.3): the full text, selectable, with Copy, Save, Share and Delete. The app sends
 * nothing; sharing goes through the system share sheet to an app the user picks. [report] null: there is none.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CrashReportScreen(
    report: CrashReport?,
    onBack: () -> Unit,
    onCopy: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.crash_title), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            if (report == null) {
                Text(stringResource(Res.string.crash_none), Modifier.padding(16.dp))
                return@Column
            }
            Text(
                stringResource(Res.string.crash_note),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = onShare) { Text(stringResource(Res.string.crash_share)) }
                OutlinedButton(onClick = onCopy) { Text(stringResource(Res.string.crash_copy)) }
                OutlinedButton(onClick = onSave) { Text(stringResource(Res.string.crash_save)) }
                TextButton(onClick = onDelete) { Text(stringResource(Res.string.crash_delete)) }
            }
            // Long stack trace lines scroll sideways instead of wrapping, as in any log viewer.
            SelectionContainer {
                Text(
                    report.text,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    softWrap = false,
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(16.dp),
                )
            }
        }
    }
}

/** [CrashReportScreen] wired to the app: the report, the clipboard, the file picker and the share sheet. */
@Composable
fun CrashReportRoute(app: AppCore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<CrashReport?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        report = withContext(Dispatchers.Default) { app.crashReports.latest() }
        loaded = true
    }
    val snackbar = remember { SnackbarHostState() }
    val copier = rememberTextCopier()
    val sharer = rememberFileSharer()
    val saver = rememberFileSaver("text/plain") { ok ->
        scope.launch { snackbar.showSnackbar(getString(if (ok) Res.string.crash_saved else Res.string.crash_save_failed)) }
    }
    val title = stringResource(Res.string.crash_title)
    if (!loaded) return
    CrashReportScreen(
        report = report,
        onBack = onBack,
        onCopy = {
            report?.let { copier.copy(title, it.text) }
            scope.launch { snackbar.showSnackbar(getString(Res.string.crash_copied)) }
        },
        onSave = { report?.let { saver.save(fileName(it), it.text.encodeToByteArray()) } },
        onShare = { report?.let { sharer.share(fileName(it), "text/plain", it.text.encodeToByteArray(), title) } },
        onDelete = {
            scope.launch {
                withContext(Dispatchers.Default) { app.crashReports.delete() }
                report = null
                onBack()
            }
        },
        snackbar = snackbar,
    )
}

/**
 * After a crash, the next start asks once: "Something went wrong last time. See the report?" Either answer marks it
 * seen; the report stays in About until deleted. "See the report" opens it full screen, over the app.
 */
@Composable
fun CrashOffer(app: AppCore) {
    var offer by remember { mutableStateOf(false) }
    var showing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        offer = withContext(Dispatchers.Default) {
            app.crashReports.unseen().also { if (it) app.crashReports.markSeen() }
        }
    }
    if (offer) {
        AlertDialog(
            onDismissRequest = { offer = false },
            title = { Text(stringResource(Res.string.crash_offer_title)) },
            text = { Text(stringResource(Res.string.crash_offer_text)) },
            confirmButton = {
                TextButton(onClick = { offer = false; showing = true }) { Text(stringResource(Res.string.crash_offer_see)) }
            },
            dismissButton = { TextButton(onClick = { offer = false }) { Text(stringResource(Res.string.crash_offer_later)) } },
        )
    }
    if (showing) {
        Dialog(onDismissRequest = { showing = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            CrashReportRoute(app, onBack = { showing = false })
        }
    }
}

private fun fileName(report: CrashReport): String =
    "nutritrack-crash-" + report.at.toString().take(19).replace(':', '-').replace('T', '-') + ".txt"

@FoundationPreviews
@Composable
private fun CrashReportScreenPreview() = NutriTheme {
    CrashReportScreen(
        report = CrashReport(
            "NutriTrack crash report\nApp version: 0.1\nSystem: Android 15 (API 35)\nTime (UTC): 2026-12-13T21:50:00Z\n" +
                "Thread: main\n\njava.lang.IllegalStateException: broken\n\tat com.nutritrack.app.Example.run(Example.kt:12)",
            Instant.parse("2026-12-13T21:50:00Z"),
        ),
        onBack = {}, onCopy = {}, onSave = {}, onShare = {}, onDelete = {},
    )
}
