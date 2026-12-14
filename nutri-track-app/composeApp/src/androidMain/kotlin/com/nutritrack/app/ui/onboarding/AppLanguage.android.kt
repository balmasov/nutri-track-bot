package com.nutritrack.app.ui.onboarding

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.os.LocaleListCompat

@Composable
actual fun rememberAppLanguageSetter(): (String?) -> Unit {
    val context = LocalContext.current
    return remember(context) { { language: String? -> setAppLanguage(context, language) } }
}

@Composable
actual fun currentAppLanguage(): String? = appLanguage(LocalContext.current)

/** The app's own language ("en", "ru"), or null when it follows the system. */
fun appLanguage(context: Context): String? {
    val locales = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.getSystemService(LocaleManager::class.java)?.applicationLocales?.toLanguageTags()
    } else {
        AppCompatDelegate.getApplicationLocales().toLanguageTags()
    }
    return locales?.substringBefore(',')?.substringBefore('-')?.takeIf { it.isNotEmpty() }
}

/**
 * Makes [language] ("en", "ru") the app's language, or follows the system again with null; the activity is
 * recreated in it.
 *
 * - Android 13 and later: the system's per-app language (the same setting as Settings → Apps → NutriTrack →
 *   Language), set directly, so it does not depend on an activity being open.
 * - Android 8-12 have no per-app language. AppCompat applies it to its activities (`MainActivity` is an
 *   `AppCompatActivity`) and keeps it for the next start (`AppLocalesMetadataHolderService` with `autoStoreLocales`
 *   in the app's manifest). Call on the main thread.
 */
fun setAppLanguage(context: Context, language: String?) {
    val tags = language.orEmpty() // an empty list: the system's language
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.getSystemService(LocaleManager::class.java)?.applicationLocales = LocaleList.forLanguageTags(tags)
    } else {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags))
    }
}
