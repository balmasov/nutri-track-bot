package com.nutritrack.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.locale_tag
import com.nutritrack.app.resources.more_settings
import com.nutritrack.app.resources.settings_dynamic
import com.nutritrack.app.resources.settings_dynamic_hint
import com.nutritrack.app.resources.settings_kcal
import com.nutritrack.app.resources.settings_kcal_eaten
import com.nutritrack.app.resources.settings_kcal_left
import com.nutritrack.app.resources.settings_language_system
import com.nutritrack.app.resources.settings_language_system_current
import com.nutritrack.app.resources.settings_mode
import com.nutritrack.app.resources.settings_mode_full
import com.nutritrack.app.resources.settings_mode_lite
import com.nutritrack.app.resources.settings_theme
import com.nutritrack.app.resources.settings_theme_dark
import com.nutritrack.app.resources.settings_theme_light
import com.nutritrack.app.resources.settings_theme_system
import com.nutritrack.app.resources.settings_zone
import com.nutritrack.app.resources.settings_zone_hint
import com.nutritrack.app.resources.settings_zone_none
import com.nutritrack.app.resources.settings_zone_phone
import com.nutritrack.app.resources.settings_zone_search
import com.nutritrack.app.resources.welcome_language
import com.nutritrack.app.resources.welcome_language_en
import com.nutritrack.app.resources.welcome_language_ru
import com.nutritrack.app.resources.welcome_units
import com.nutritrack.app.resources.welcome_units_grams
import com.nutritrack.app.resources.welcome_units_ounces
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.onboarding.currentAppLanguage
import com.nutritrack.app.ui.onboarding.rememberAppLanguageSetter
import com.nutritrack.app.ui.theme.dynamicColorSupported
import com.nutritrack.shared.app.KcalDisplay
import com.nutritrack.shared.app.ThemeSetting
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.UserProfile
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * What Settings shows (UX foundation 3.12).
 *
 * @param language the app's own language ("en", "ru"), null when it follows the system
 * @param shownLanguage the language the app is in now ("en" or "ru"), for "System default (English)"
 * @param zoneId the diary's time zone; [followsPhone] when no zone was chosen and it is the phone's
 * @param lite lite mode: the diary, goals and the week show calories and protein only (UX foundation 8.3)
 */
internal data class SettingsState(
    val language: String?,
    val shownLanguage: String,
    val unit: DisplayUnit,
    val kcalDisplay: KcalDisplay,
    val theme: ThemeSetting,
    val dynamicColor: Boolean,
    val dynamicSupported: Boolean,
    val zoneId: String,
    val followsPhone: Boolean,
    val phoneZoneId: String,
    val lite: Boolean = false,
)

/** The settings the app stores; language, units, calories, theme, wallpaper colours and time zone take effect at once. */
@Composable
internal fun SettingsRoute(onBack: () -> Unit) {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val language = currentAppLanguage()
    val shown = stringResource(Res.string.locale_tag)
    val switchLanguage = rememberAppLanguageSetter()
    val state by produceState<SettingsState?>(null, version, language, shown) {
        value = app.io {
            val profile = profiles.get()
            val appState = appState.get()
            SettingsState(
                language = language,
                shownLanguage = shown,
                unit = profile.displayUnit,
                kcalDisplay = appState.kcalDisplay,
                theme = appState.theme,
                dynamicColor = appState.dynamicColor,
                dynamicSupported = dynamicColorSupported(),
                zoneId = profile.zone.id,
                followsPhone = profiles.followsDeviceZone(),
                phoneZoneId = TimeZone.currentSystemDefault().id,
                lite = profile.lite,
            )
        }
    }
    val s = state ?: return
    SettingsScreen(
        state = s,
        onBack = onBack,
        onLanguage = { lang ->
            // The profile first: switching recreates the screen, while the write runs in the app's scope.
            app.write({ profiles.setLanguage(lang) }, after = { switchLanguage(lang) })
        },
        onUnit = { unit -> app.write({ profiles.setDisplayUnit(unit) }) },
        onKcal = { display -> app.write({ appState.setKcalDisplay(display) }) },
        onTheme = { theme -> app.write({ appState.setTheme(theme) }) },
        onDynamic = { on -> app.write({ appState.setDynamicColor(on) }) },
        onZone = { zone -> app.write({ profiles.setZone(zone) }) },
        onLite = { lite -> app.write({ profiles.setTrackingMode(if (lite) UserProfile.LITE else UserProfile.FULL) }) },
    )
}

private enum class SettingsDialog { LANGUAGE, UNITS, KCAL, MODE, THEME, ZONE }

@Composable
internal fun SettingsScreen(
    state: SettingsState,
    onBack: () -> Unit,
    onLanguage: (String?) -> Unit,
    onUnit: (DisplayUnit) -> Unit,
    onKcal: (KcalDisplay) -> Unit,
    onTheme: (ThemeSetting) -> Unit,
    onDynamic: (Boolean) -> Unit,
    onZone: (String?) -> Unit,
    onLite: (Boolean) -> Unit = {},
) {
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    val languages = listOf(
        null to stringResource(Res.string.settings_language_system),
        "en" to stringResource(Res.string.welcome_language_en),
        "ru" to stringResource(Res.string.welcome_language_ru),
    )
    val shownName = languages.first { it.first == state.shownLanguage }.second
    val languageValue = if (state.language == null) {
        stringResource(Res.string.settings_language_system_current, shownName)
    } else {
        languages.firstOrNull { it.first == state.language }?.second ?: shownName
    }
    val units = listOf(DisplayUnit.G to stringResource(Res.string.welcome_units_grams), DisplayUnit.OZ to stringResource(Res.string.welcome_units_ounces))
    val kcal = listOf(
        KcalDisplay.EATEN to stringResource(Res.string.settings_kcal_eaten),
        KcalDisplay.LEFT to stringResource(Res.string.settings_kcal_left),
    )
    val modes = listOf(
        false to stringResource(Res.string.settings_mode_full),
        true to stringResource(Res.string.settings_mode_lite),
    )
    val themes = listOf(
        ThemeSetting.SYSTEM to stringResource(Res.string.settings_theme_system),
        ThemeSetting.LIGHT to stringResource(Res.string.settings_theme_light),
        ThemeSetting.DARK to stringResource(Res.string.settings_theme_dark),
    )
    val zoneValue = if (state.followsPhone) stringResource(Res.string.settings_zone_phone, state.phoneZoneId) else state.zoneId

    Scaffold(topBar = { NutriTopAppBar(title = stringResource(Res.string.more_settings), onBack = onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SettingRow(stringResource(Res.string.welcome_language), languageValue) { dialog = SettingsDialog.LANGUAGE }
            SettingRow(stringResource(Res.string.welcome_units), units.first { it.first == state.unit }.second) { dialog = SettingsDialog.UNITS }
            SettingRow(stringResource(Res.string.settings_kcal), kcal.first { it.first == state.kcalDisplay }.second) { dialog = SettingsDialog.KCAL }
            SettingRow(stringResource(Res.string.settings_mode), modes.first { it.first == state.lite }.second) { dialog = SettingsDialog.MODE }
            SettingRow(stringResource(Res.string.settings_theme), themes.first { it.first == state.theme }.second) { dialog = SettingsDialog.THEME }
            if (state.dynamicSupported) {
                ListItem(
                    headlineContent = { Text(stringResource(Res.string.settings_dynamic)) },
                    supportingContent = { Text(stringResource(Res.string.settings_dynamic_hint)) },
                    trailingContent = { Switch(checked = state.dynamicColor, onCheckedChange = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.toggleable(value = state.dynamicColor, role = Role.Switch, onValueChange = onDynamic),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            SettingRow(stringResource(Res.string.settings_zone), zoneValue, stringResource(Res.string.settings_zone_hint)) {
                dialog = SettingsDialog.ZONE
            }
        }
    }

    when (dialog) {
        SettingsDialog.LANGUAGE -> ChoiceDialog(Res.string.welcome_language, languages, state.language, { dialog = null }) { onLanguage(it) }
        SettingsDialog.UNITS -> ChoiceDialog(Res.string.welcome_units, units, state.unit, { dialog = null }, onUnit)
        SettingsDialog.KCAL -> ChoiceDialog(Res.string.settings_kcal, kcal, state.kcalDisplay, { dialog = null }, onKcal)
        SettingsDialog.MODE -> ChoiceDialog(Res.string.settings_mode, modes, state.lite, { dialog = null }, onLite)
        SettingsDialog.THEME -> ChoiceDialog(Res.string.settings_theme, themes, state.theme, { dialog = null }, onTheme)
        SettingsDialog.ZONE -> ZoneDialog(state, onDismiss = { dialog = null }, onPick = { dialog = null; onZone(it) })
        null -> Unit
    }
}

/** A setting: its name and current value, read as one item; tap to change. */
@Composable
private fun SettingRow(title: String, value: String, hint: String? = null, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = {
            Column {
                Text(value)
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall)
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** One choice of a few, as radio buttons; a tap picks and closes. */
@Composable
private fun <T> ChoiceDialog(
    title: StringResource,
    options: List<Pair<T, String>>,
    selected: T,
    onDismiss: () -> Unit,
    onPick: (T) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.selectableGroup()) {
                options.forEach { (value, label) ->
                    RadioRow(label, value == selected) { onDismiss(); if (value != selected) onPick(value) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** The phone's zone, or one of all zones, found by typing part of its name ("mosc", "new york"). */
@Composable
private fun ZoneDialog(state: SettingsState, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val all = remember { TimeZone.availableZoneIds.filter { '/' in it && !it.startsWith("Etc/") }.sorted() }
    val matches = remember(query) { ZoneSearch.filter(all, query) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.settings_zone)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.selectableGroup()) {
                    RadioRow(stringResource(Res.string.settings_zone_phone, state.phoneZoneId), state.followsPhone) { onPick(null) }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(Res.string.settings_zone_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (matches.isEmpty()) {
                    Text(stringResource(Res.string.settings_zone_none), style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(Modifier.heightIn(max = 280.dp).selectableGroup(), contentPadding = PaddingValues(vertical = 4.dp)) {
                        items(matches, key = { it }) { id ->
                            RadioRow(ZoneSearch.label(id), !state.followsPhone && id == state.zoneId) { onPick(id) }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

/** Time zone search: ids match by any part, with spaces for underscores ("new york" finds America/New_York). */
internal object ZoneSearch {
    fun label(id: String): String = id.replace('_', ' ')

    fun filter(ids: List<String>, query: String): List<String> {
        val q = query.trim().replace('_', ' ')
        if (q.isEmpty()) return ids
        return ids.filter { label(it).contains(q, ignoreCase = true) }
    }
}
