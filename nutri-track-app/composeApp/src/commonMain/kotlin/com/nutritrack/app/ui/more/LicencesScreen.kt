package com.nutritrack.app.ui.more

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nutritrack.app.licences.LibraryLicence
import com.nutritrack.app.licences.LicenceText
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.licences_data
import com.nutritrack.app.resources.licences_data_off
import com.nutritrack.app.resources.licences_data_usda
import com.nutritrack.app.resources.licences_font
import com.nutritrack.app.resources.licences_libraries
import com.nutritrack.app.resources.licences_no_text
import com.nutritrack.app.resources.licences_title
import com.nutritrack.app.resources.source_off
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.app.ui.theme.NutriTheme

/** Names are not translated. */
private const val USDA = "USDA FoodData Central"

/**
 * More → About → Open-source licences: the food data with the attribution each source asks for, the font, and every
 * library in this build. A tap shows the full licence.
 */
@Composable
fun LicencesScreen(
    font: LibraryLicence,
    libraries: List<LibraryLicence>,
    onBack: () -> Unit,
    onOpen: (LibraryLicence) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = stringResource(Res.string.licences_title), onBack = onBack) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item { Heading(stringResource(Res.string.licences_data)) }
            item { ListItem(headlineContent = { Text(USDA) }, supportingContent = { Text(stringResource(Res.string.licences_data_usda)) }) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(Res.string.source_off)) },
                    supportingContent = { Text(stringResource(Res.string.licences_data_off)) },
                )
            }
            item { Heading(stringResource(Res.string.licences_font)) }
            item { LibraryRow(font, onOpen) }
            item { Heading(stringResource(Res.string.licences_libraries)) }
            items(libraries) { LibraryRow(it, onOpen) }
        }
    }
}

/** The full licence texts of one library. */
@Composable
fun LicenceTextScreen(library: LibraryLicence, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(title = library.name, onBack = onBack) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            library.licences.forEach { licence ->
                item { Heading(licence.name) }
                // By paragraph: a screen reader reads and moves through a long licence in steps.
                items((licence.text ?: "").split(PARAGRAPHS).filter { it.isNotBlank() }) { Paragraph(it.trim('\n')) }
                if (licence.text == null) item { Paragraph(stringResource(Res.string.licences_no_text)) }
            }
        }
    }
}

private val PARAGRAPHS = Regex("""\n\s*\n""")

@Composable
private fun LibraryRow(library: LibraryLicence, onOpen: (LibraryLicence) -> Unit) {
    ListItem(
        headlineContent = { Text(listOf(library.name, library.version).filter { it.isNotEmpty() }.joinToString(" ")) },
        supportingContent = { Text(library.licences.joinToString { it.name }) },
        modifier = Modifier.clickable { onOpen(library) },
    )
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
private fun Paragraph(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
}

@FoundationPreviews
@Composable
private fun LicencesScreenPreview() = NutriTheme {
    LicencesScreen(
        font = LibraryLicence("Inter", "", listOf(LicenceText("SIL Open Font License 1.1", ""))),
        libraries = listOf(LibraryLicence("Ktor", "3.6.2", listOf(LicenceText("Apache License 2.0", "")))),
        onBack = {},
        onOpen = {},
    )
}
