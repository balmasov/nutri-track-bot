package com.nutritrack.app.ui.onboarding

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberAppLanguageSetter(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { language: String ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // The activity is recreated in the new language; the profile already holds the choice.
                context.getSystemService(LocaleManager::class.java)?.applicationLocales = LocaleList.forLanguageTags(language)
            }
        }
    }
}
