package com.nutritrack.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_back
import com.nutritrack.app.resources.diary_add_food
import com.nutritrack.app.resources.diary_scan_barcode
import com.nutritrack.app.resources.ic_add
import com.nutritrack.app.resources.ic_arrow_back
import com.nutritrack.app.resources.ic_scan
import com.nutritrack.app.ui.text.stringResource
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/**
 * The top bar of every screen: the title (`titleLarge`, Material's default), a Back button when [onBack] is
 * given, and up to two [TopBarAction]s. A top-level screen (the first screen of a tab) has no Back button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NutriTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    TopAppBar(
        title = { Text(title) },
        modifier = modifier,
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(Res.drawable.ic_arrow_back), stringResource(Res.string.action_back))
                }
            }
        },
        actions = actions,
        scrollBehavior = scrollBehavior,
    )
}

/** An icon action in a top bar. [label] is what a screen reader says, so it is required. 48 dp target. */
@Composable
fun TopBarAction(icon: DrawableResource, label: String, onClick: () -> Unit) = TopBarAction(icon, label, enabled = true, onClick)

/**
 * A [TopBarAction] that is not always there to use.
 *
 * @param enabled false: it keeps its place, dimmed, and does nothing (a selection bar with nothing selected yet)
 */
@Composable
fun TopBarAction(icon: DrawableResource, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), contentDescription = label)
    }
}

/** The Diary's scan action: a barcode log goes straight to the scanner, not through search (UX foundation 2.2). */
@Composable
fun ScanBarcodeAction(onClick: () -> Unit) {
    TopBarAction(Res.drawable.ic_scan, stringResource(Res.string.diary_scan_barcode), onClick)
}

/**
 * The one floating button of a screen, extended with a label. [expanded] false shrinks it to the icon (for
 * example while a list scrolls down); the label stays as its accessibility name.
 */
@Composable
fun PrimaryActionFab(
    text: String,
    icon: DrawableResource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean = true,
) {
    // The icon carries the button's name: the label sits in an animated container that the accessibility tree did
    // not show (uiautomator found an unnamed button), and it is gone entirely while collapsed. The icon is always there.
    ExtendedFloatingActionButton(
        text = { Text(text, Modifier.clearAndSetSemantics {}) },
        icon = { Icon(painterResource(icon), contentDescription = text) },
        onClick = onClick,
        modifier = modifier,
        expanded = expanded,
    )
}

/** The Diary's "Add food" button. */
@Composable
fun AddFoodFab(onClick: () -> Unit, modifier: Modifier = Modifier, expanded: Boolean = true) {
    PrimaryActionFab(stringResource(Res.string.diary_add_food), Res.drawable.ic_add, onClick, modifier, expanded)
}

@FoundationPreviews
@Composable
private fun TopBarAndFabPreview() = PreviewSurface {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        NutriTopAppBar(
            title = stringResource(Res.string.diary_add_food),
            onBack = {},
            actions = { ScanBarcodeAction {} },
        )
        AddFoodFab(onClick = {})
    }
}
