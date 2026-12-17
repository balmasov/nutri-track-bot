package com.nutritrack.app.ui.coach

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.restore_phrase_done
import com.nutritrack.app.resources.restore_phrase_field
import com.nutritrack.app.resources.restore_phrase_hint
import com.nutritrack.app.resources.restore_phrase_invalid
import com.nutritrack.app.resources.restore_phrase_other
import com.nutritrack.app.resources.restore_phrase_restore
import com.nutritrack.app.resources.restore_phrase_title
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.P2Identity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Entering the recovery phrase after a restore (UX 6.5): the connections resume, the students re-send. */
@Composable
fun RestorePhraseRoute(onBack: () -> Unit, onDone: () -> Unit) {
    val app = LocalAppCore.current
    val host = LocalSnackbarHostState.current
    var error by remember { mutableStateOf<P2Identity.PhraseResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    RestorePhraseScreen(
        error = error,
        busy = busy,
        onBack = onBack,
        onRestore = { phrase ->
            busy = true
            app.scope.launch {
                val result = withContext(Dispatchers.Default) { app.core.p2.restoreWithPhrase(phrase) }
                busy = false
                if (result == P2Identity.PhraseResult.RESTORED) {
                    app.changed()
                    onDone()
                    host.showSnackbar(getString(Res.string.restore_phrase_done))
                } else {
                    error = result
                }
            }
        },
    )
}

/** One field for the 12 words; the screen blocks screenshots like every phrase screen. */
@Composable
fun RestorePhraseScreen(
    error: P2Identity.PhraseResult?,
    busy: Boolean,
    onBack: () -> Unit,
    onRestore: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    SecureWindow()
    var text by remember { mutableStateOf("") }
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(stringResource(Res.string.restore_phrase_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Body(stringResource(Res.string.restore_phrase_hint), Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(8.dp))
            val message = when (error) {
                P2Identity.PhraseResult.OTHER_IDENTITY -> stringResource(Res.string.restore_phrase_other)
                null, P2Identity.PhraseResult.RESTORED -> null
                else -> stringResource(Res.string.restore_phrase_invalid)
            }
            NoImeLearning {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(Res.string.restore_phrase_field)) },
                    isError = message != null,
                    supportingText = message?.let { { Text(it) } },
                    minLines = 3,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = { onRestore(text.trim().lowercase()) }, enabled = !busy && text.isNotBlank()) {
                Text(stringResource(Res.string.restore_phrase_restore))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
