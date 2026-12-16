package com.nutritrack.app.ui.text

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Pads every text of the app to about the length a translation can reach, to test layouts for long languages
 * (UX foundation 6.4: Russian, and the "pads strings" debug setting; Android's `en-XA` pseudolocale does not reach
 * Compose Multiplatform resources). [pad] puts the text in brackets and adds filler words, so a text without brackets
 * on the screen is one that does not come from the string resources.
 *
 * Only a debug build can switch it on (More → About → Pad texts, from [com.nutritrack.app.core.DebugTools]); in a
 * release build [enabled] stays false and the texts are the resources' own.
 */
object PseudoLength {
    /** Read by every text of the app ([stringResource] and the others in this package), so a change redraws them. */
    var enabled: Boolean by mutableStateOf(false)

    private val placeholder = Regex("""%(\d+)\$[ds]""")

    /** Filler of the longest Russian words' width; spaces let it wrap the way a real translation does. */
    private const val FILLER_WORD = "щщщщщщ"

    /**
     * The length a text of [length] characters may grow to: W3C's article on text size in translation, lower bounds
     * of IBM's figures (short texts grow the most, 200 % up to 10 characters).
     */
    fun expandedLength(length: Int): Int {
        val percent = when {
            length <= 10 -> 200
            length <= 20 -> 180
            length <= 30 -> 160
            length <= 70 -> 140
            else -> 130
        }
        return (length * percent + 99) / 100 // rounded up, in whole numbers so no floating-point rest adds a character
    }

    /**
     * [template] in brackets, with filler words up to its [expandedLength]. Placeholders (`%1$s`) are left as they are
     * and do not count: what goes into them (a food's name, a number) is not translated, and a text put into them is
     * padded on its own. An empty text stays empty.
     */
    fun pad(template: String): String {
        if (template.isEmpty()) return template
        val own = placeholder.replace(template, "").length
        val missing = expandedLength(own) - own - 2 // the brackets count
        if (missing <= 0) return "[$template]"
        val filler = " $FILLER_WORD".repeat(missing / FILLER_WORD.length + 1).take(missing)
        // A last word of no letters would be a trailing space.
        return "[$template${if (filler.endsWith(' ')) filler.dropLast(1) + FILLER_WORD[0] else filler}]"
    }

    /** [template] with `%1$s`/`%1$d` replaced by [args], as the resource library formats them. */
    fun format(template: String, args: Array<out Any>): String =
        placeholder.replace(template) { match ->
            args.getOrNull(match.groupValues[1].toInt() - 1)?.toString() ?: match.value
        }
}
