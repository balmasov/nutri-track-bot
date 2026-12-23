package com.nutritrack.app.ui.navigation

import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController

/**
 * Leaves [entry]'s screen once. A second call does nothing: a double tap (a screen still takes taps while it fades
 * out), or a reload that finds nothing after the screen has been left already, must not take the screen under it along.
 * Every screen is left this way; a bare `popBackStack()` can leave the tab empty.
 */
internal fun NavHostController.leave(entry: NavBackStackEntry) {
    if (currentBackStackEntry?.id == entry.id) popBackStack()
}

/** Goes on to [route] in place of [entry]'s screen, so that Back does not return into a step that is done. */
internal fun NavHostController.replaceWith(entry: NavBackStackEntry, route: Any) {
    if (currentBackStackEntry?.id != entry.id) return
    navigate(route) { popUpTo(entry.destination.id) { inclusive = true } }
}
