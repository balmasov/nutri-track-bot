package com.nutritrack.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The app's bottom sheet: Material's [ModalBottomSheet] with a column that scrolls and keeps clear of the keyboard.
 * Every sheet goes through it (a test checks), because without it:
 * - at 200 % font size, or with the keyboard up, the sheet's last rows (Log, Save) are off the screen with no way to
 *   reach them;
 * - Back with the keyboard up closed the whole sheet and lost what was typed. Material's sheet takes Back before the
 *   keyboard does; here, while the keyboard is up, Back only hides it, as everywhere else on Android.
 *
 * @param spacing the space between the column's children
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun NutriSheet(
    onDismiss: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    spacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    // The keyboard belongs to the sheet's own window, so it is measured inside the sheet and handed out here.
    var keyboardUp by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !keyboardUp),
    ) {
        keyboardUp = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val keyboard = LocalSoftwareKeyboardController.current
        val focus = LocalFocusManager.current
        BackHandler(enabled = keyboardUp) {
            keyboard?.hide()
            focus.clearFocus()
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
                .padding(bottom = 16.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}
