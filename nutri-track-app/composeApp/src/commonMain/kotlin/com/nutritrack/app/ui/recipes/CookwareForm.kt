package com.nutritrack.app.ui.recipes

/**
 * A pot being added or changed: its name and its empty weight. The weight is typed in g or oz and kept in grams.
 *
 * @param id the pot that is changed, or null for a new one
 */
internal data class CookwareForm(val id: Long?, val name: String, val tareGrams: Double?) {
    val trimmedName: String get() = name.trim()

    /** A name and an empty weight above zero: a pot that weighs nothing subtracts nothing. */
    val canSave: Boolean get() = trimmedName.isNotEmpty() && trimmedName.length <= NAME_MAX && (tareGrams ?: 0.0) > 0

    companion object {
        /** As in the bot: a pot's name is short enough for a button. */
        const val NAME_MAX = 40

        /** What the name field keeps of the typed text: one line, at most [NAME_MAX] characters. */
        fun cleanName(input: String): String = input.replace('\n', ' ').take(NAME_MAX)
    }
}
