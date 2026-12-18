package com.nutritrack.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.nutritrack.app.ui.export.SecretClipboard
import com.nutritrack.shared.p2.invite.InviteToken

/**
 * The one activity. An `AppCompatActivity` so the language chosen in the app works on Android 8-12, which have no
 * per-app language: AppCompat applies it to this activity (ui/onboarding/AppLanguage.android.kt).
 */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val core = (application as NutriTrackApplication).appCore
        if (savedInstanceState == null) openInvite(intent)
        setContent { NutriApp(core) }
    }

    /** With focus the app may read the clipboard: a copied phrase still there from before is cleared now. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) SecretClipboard.clearLeftover(this)
    }

    /** `singleTask`: a link opened while the app runs comes here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openInvite(intent)
    }

    /** An invite link (`nutritrack://invite/<token>`, the QR code or a shared link) opens the accept screen. */
    private fun openInvite(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val link = intent.dataString ?: return
        if (InviteToken.fromLink(link) == null) return
        (application as NutriTrackApplication).appCore.openInviteLink(link)
    }
}
