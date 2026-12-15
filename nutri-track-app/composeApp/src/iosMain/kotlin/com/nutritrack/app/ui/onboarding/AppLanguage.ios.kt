package com.nutritrack.app.ui.onboarding

import androidx.compose.runtime.Composable

/** iOS comes later; the profile stores the choice. */
@Composable
actual fun rememberAppLanguageSetter(): (String?) -> Unit = {}

/** iOS sets an app's language in the system Settings (UX foundation 5.5); the app follows it. */
@Composable
actual fun currentAppLanguage(): String? = null
