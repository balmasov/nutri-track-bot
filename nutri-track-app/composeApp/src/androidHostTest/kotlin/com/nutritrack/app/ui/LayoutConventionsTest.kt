package com.nutritrack.app.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Layout rules that a phone at 200 % font size found broken (S3-02), checked on the source tree (the test runs in the
 * module directory). Each rule names the bug it keeps away.
 */
class LayoutConventionsTest {
    private val sources = File("src/commonMain/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }
        .associate { it.invariantSeparatorsPath to it.readText() }

    private fun filesCalling(call: String): List<String> =
        sources.filter { (_, text) -> Regex("""(?<![\w.])$call\(""").containsMatchIn(text) }.keys.sorted()

    @Test
    fun theSourcesAreFound() {
        assertTrue(sources.size > 50, "found ${sources.size} files under ${File("src/commonMain/kotlin").absolutePath}")
    }

    /**
     * Every sheet is a NutriSheet. A bare ModalBottomSheet did not scroll (Log was off the screen at 200 % font size
     * and under the keyboard) and closed on Back while the keyboard was up.
     */
    @Test
    fun everyBottomSheetIsANutriSheet() {
        assertEquals(
            listOf("src/commonMain/kotlin/com/nutritrack/app/ui/components/NutriSheet.kt"),
            filesCalling("ModalBottomSheet"),
        )
        val sheet = sources.getValue("src/commonMain/kotlin/com/nutritrack/app/ui/components/NutriSheet.kt")
        assertTrue("verticalScroll(" in sheet, "NutriSheet scrolls")
        assertTrue("imePadding()" in sheet, "NutriSheet keeps clear of the keyboard")
        assertTrue("shouldDismissOnBackPress = !keyboardUp" in sheet, "Back hides the keyboard first")
    }

    /** Tab rows scroll: a fixed row broke "Frequent" in the middle of the word at 200 % font size. */
    @Test
    fun tabRowsScroll() {
        for (fixed in listOf("TabRow", "PrimaryTabRow", "SecondaryTabRow")) {
            assertEquals(emptyList(), filesCalling(fixed), "$fixed: use PrimaryScrollableTabRow or SecondaryScrollableTabRow")
        }
    }

    /**
     * Texts come through the app's own stringResource and getString (ui/text), never the resource library's: only
     * those can be padded to a translation's length (the "Pad texts" debug setting), and a screen that imports the
     * library's would stay short and hide the layouts that break in Russian.
     */
    @Test
    fun textsComeThroughTheAppsOwnFunctions() {
        val direct = Regex("""^import org\.jetbrains\.compose\.resources\.(stringResource|getString|pluralStringResource|getPluralString)\b""", RegexOption.MULTILINE)
        val offenders = sources.filter { (path, text) -> !path.contains("/ui/text/") && direct.containsMatchIn(text) }.keys.sorted()
        assertEquals(emptyList(), offenders, "import com.nutritrack.app.ui.text.stringResource (and the like) instead")
    }
}
