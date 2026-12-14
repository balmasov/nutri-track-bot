package com.nutritrack.app.ui.onboarding

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The language picked on the Welcome screen switches the app on every supported Android version: on Android 8-12
 * (API 26-32) there is no per-app language in the system, so AppCompat applies it to its activities (the app's
 * `MainActivity` is one) and stores it; on 13 and later it is the system's per-app language.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 31, 34], manifest = Config.NONE)
class AppLanguageTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    /** Stands in for `MainActivity` (in :androidApp): an AppCompat activity with an AppCompat theme. */
    class LanguageActivity : AppCompatActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            setTheme(androidx.appcompat.R.style.Theme_AppCompat_DayNight_NoActionBar)
            super.onCreate(savedInstanceState)
        }
    }

    @AfterTest
    fun reset() = AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())

    @Test
    fun theChosenLanguageIsTheAppsLanguage() {
        setAppLanguage(context, "ru")
        assertEquals("ru", appLanguage())
        setAppLanguage(context, "en")
        assertEquals("en", appLanguage())
    }

    @Test
    fun systemDefaultClearsTheAppsLanguage() {
        assertNull(appLanguage(context))
        setAppLanguage(context, "ru")
        assertEquals("ru", appLanguage(context))
        setAppLanguage(context, null)
        assertNull(appLanguage(context))
        assertEquals("", appLanguage())
    }

    /** Below Android 13 AppCompat puts the language into the activity's configuration (13+: the system does). */
    @Test
    @Config(sdk = [26, 31])
    fun anActivityStartedAfterTheChoiceIsInThatLanguage() {
        setAppLanguage(context, "ru")
        val activity = Robolectric.buildActivity(LanguageActivity::class.java).setup().get()
        assertEquals("ru", activity.resources.configuration.locales[0].language)
    }

    private fun appLanguage(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags()
        } else {
            AppCompatDelegate.getApplicationLocales().toLanguageTags()
        }
}
