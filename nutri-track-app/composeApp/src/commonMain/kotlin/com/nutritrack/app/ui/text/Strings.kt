package com.nutritrack.app.ui.text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.locale_tag
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString as libPluralString
import org.jetbrains.compose.resources.getString as libString
import org.jetbrains.compose.resources.pluralStringResource as libPlural
import org.jetbrains.compose.resources.stringResource as libStringResource

/*
 * The app's texts: the resource library's functions of the same names, changed by [textPadding] when it is set (a
 * debug build only). UI code imports these, never org.jetbrains.compose.resources.stringResource and the like
 * (LayoutConventionsTest checks it), so that the padding reaches every screen.
 */

/** Changes every text of the app before it is shown. */
interface TextPadding {
    /** @param template the text of the resources, with its placeholders */
    fun pad(template: String): String

    /** [template] with its placeholders replaced by [args], as the resource library does it. */
    fun format(template: String, args: Array<out Any>): String
}

/** Null in every release build. Read by every text, so a change redraws them. */
var textPadding: TextPadding? by mutableStateOf(null)

/**
 * The padding for [resource] now. None for a text that is data rather than shown: `locale_tag` picks the date and
 * number conventions and the search language, and a padded "[ru щщ]" turned a Russian screen's dates English.
 */
private fun paddingOf(resource: StringResource): TextPadding? = textPadding?.takeIf { resource != Res.string.locale_tag }

@Composable
fun stringResource(resource: StringResource): String {
    val text = libStringResource(resource)
    return paddingOf(resource)?.pad(text) ?: text
}

@Composable
fun stringResource(resource: StringResource, vararg formatArgs: Any): String {
    val padding = paddingOf(resource) ?: return libStringResource(resource, *formatArgs)
    return padding.format(padding.pad(libStringResource(resource)), formatArgs)
}

@Composable
fun pluralStringResource(resource: PluralStringResource, quantity: Int, vararg formatArgs: Any): String {
    val padding = textPadding ?: return libPlural(resource, quantity, *formatArgs)
    return padding.format(padding.pad(libPlural(resource, quantity)), formatArgs)
}

suspend fun getString(resource: StringResource): String {
    val text = libString(resource)
    return paddingOf(resource)?.pad(text) ?: text
}

suspend fun getString(resource: StringResource, vararg formatArgs: Any): String {
    val padding = paddingOf(resource) ?: return libString(resource, *formatArgs)
    return padding.format(padding.pad(libString(resource)), formatArgs)
}

suspend fun getPluralString(resource: PluralStringResource, quantity: Int, vararg formatArgs: Any): String {
    val padding = textPadding ?: return libPluralString(resource, quantity, *formatArgs)
    return padding.format(padding.pad(libPluralString(resource, quantity)), formatArgs)
}
