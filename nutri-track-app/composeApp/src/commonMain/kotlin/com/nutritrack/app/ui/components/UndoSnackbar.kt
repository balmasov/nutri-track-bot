package com.nutritrack.app.ui.components

import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_undo
import org.jetbrains.compose.resources.stringResource

/**
 * The one snackbar state of the app, provided by the navigation shell. Because it is shared, only one snackbar
 * shows at a time and it survives moving between screens.
 */
val LocalSnackbarHostState = staticCompositionLocalOf { SnackbarHostState() }

/** Put it into the `snackbarHost` slot of a screen's `Scaffold`, so snackbars sit above that screen's FAB. */
@Composable
fun NutriSnackbarHost(modifier: Modifier = Modifier) {
    SnackbarHost(LocalSnackbarHostState.current, modifier)
}

/** Shows "… · Undo" snackbars. Get it with [rememberUndoSnackbar]. */
class UndoSnackbar internal constructor(
    private val hostState: SnackbarHostState,
    private val undoLabel: String,
) {
    /**
     * Shows [message] with one "Undo" action and suspends until the snackbar is gone. Returns true if Undo was
     * pressed. A snackbar that is still on screen is replaced at once, not queued. The time on screen is
     * Material's long duration, which the system extends for accessibility timeouts.
     *
     * Call it from a scope that outlives the screen (e.g. a view model), not from one that is cancelled on
     * navigation, or the result is lost.
     */
    suspend fun show(message: String): Boolean {
        hostState.currentSnackbarData?.dismiss()
        val result = hostState.showSnackbar(
            message = message,
            actionLabel = undoLabel,
            withDismissAction = false,
            duration = SnackbarDuration.Long,
        )
        return result == SnackbarResult.ActionPerformed
    }

    /** Shows [message] without an action (nothing changed, so there is nothing to undo). */
    suspend fun inform(message: String) {
        hostState.currentSnackbarData?.dismiss()
        hostState.showSnackbar(message = message, withDismissAction = false, duration = SnackbarDuration.Short)
    }
}

@Composable
fun rememberUndoSnackbar(): UndoSnackbar {
    val hostState = LocalSnackbarHostState.current
    val undoLabel = stringResource(Res.string.action_undo)
    return remember(hostState, undoLabel) { UndoSnackbar(hostState, undoLabel) }
}

@FoundationPreviews
@Composable
private fun UndoSnackbarPreview() = PreviewSurface {
    val undoLabel = stringResource(Res.string.action_undo)
    Snackbar(
        snackbarData = object : SnackbarData {
            override val visuals = object : SnackbarVisuals {
                override val message = "Oatmeal, dry · 60 g"
                override val actionLabel = undoLabel
                override val withDismissAction = false
                override val duration = SnackbarDuration.Long
            }

            override fun performAction() = Unit
            override fun dismiss() = Unit
        },
    )
}
