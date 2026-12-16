package com.nutritrack.app.ui.text

import androidx.compose.runtime.Composable
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.locale_tag
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString as libPluralString
import org.jetbrains.compose.resources.getString as libString
import org.jetbrains.compose.resources.pluralStringResource as libPlural
import org.jetbrains.compose.resources.stringResource as libStringResource

/*
 * The app's texts: the resource library's functions of the same names, padded when [PseudoLength] is on (a debug
 * build only). UI code imports these, never org.jetbrains.compose.resources.stringResource and the like
 * (LayoutConventionsTest checks it), so that the padding reaches every screen.
 */

/**
 * Whether [resource] is padded now. Not a text that is data rather than shown: `locale_tag` picks the date and number
 * conventions and the search language, and a padded "[ru щщ]" turned a Russian screen's dates English.
 */
private fun padded(resource: StringResource): Boolean = PseudoLength.enabled && resource != Res.string.locale_tag

@Composable
fun stringResource(resource: StringResource): String {
    val text = libStringResource(resource)
    return if (padded(resource)) PseudoLength.pad(text) else text
}

@Composable
fun stringResource(resource: StringResource, vararg formatArgs: Any): String =
    if (padded(resource)) PseudoLength.format(PseudoLength.pad(libStringResource(resource)), formatArgs) else libStringResource(resource, *formatArgs)

@Composable
fun pluralStringResource(resource: PluralStringResource, quantity: Int, vararg formatArgs: Any): String =
    if (PseudoLength.enabled) {
        PseudoLength.format(PseudoLength.pad(libPlural(resource, quantity)), formatArgs)
    } else {
        libPlural(resource, quantity, *formatArgs)
    }

suspend fun getString(resource: StringResource): String {
    val text = libString(resource)
    return if (padded(resource)) PseudoLength.pad(text) else text
}

suspend fun getString(resource: StringResource, vararg formatArgs: Any): String =
    if (padded(resource)) PseudoLength.format(PseudoLength.pad(libString(resource)), formatArgs) else libString(resource, *formatArgs)

suspend fun getPluralString(resource: PluralStringResource, quantity: Int, vararg formatArgs: Any): String =
    if (PseudoLength.enabled) {
        PseudoLength.format(PseudoLength.pad(libPluralString(resource, quantity)), formatArgs)
    } else {
        libPluralString(resource, quantity, *formatArgs)
    }
