package com.nutritrack.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity

/**
 * The one activity. An `AppCompatActivity` so the language chosen in the app works on Android 8-12, which have no
 * per-app language: AppCompat applies it to this activity (ui/onboarding/AppLanguage.android.kt).
 */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val core = (application as NutriTrackApplication).appCore
        setContent { NutriApp(core) }
    }
}
