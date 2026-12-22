package com.nutritrack.app.ui.text

import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.nutritrack.app.core.DebugTools

/**
 * More → About → "Pad texts" of a debug build: every text in brackets and at a translation's length ([PseudoLength]),
 * to check layouts for long languages without switching the language. [store] keeps the choice across restarts.
 *
 * Its own two texts are written here and not in the string resources: they are for the developer, and the resources
 * are in every build.
 */
class PadTexts(on: Boolean, private val store: (Boolean) -> Unit) : DebugTools {
    init {
        set(on)
    }

    private fun set(on: Boolean) {
        textPadding = if (on) PseudoLength else null
    }

    @Composable
    override fun AboutRows() {
        val on = textPadding != null
        ListItem(
            headlineContent = { Text("Pad texts") },
            supportingContent = { Text("Debug build only: texts in brackets, at a translation’s length") },
            trailingContent = { Switch(checked = on, onCheckedChange = null) },
            modifier = Modifier.toggleable(value = on, role = Role.Switch) {
                set(it)
                store(it)
            },
        )
    }
}
