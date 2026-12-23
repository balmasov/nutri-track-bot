package com.nutritrack.app.ui.devices

import android.app.Activity
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** [KeyguardManager]: `createConfirmDeviceCredentialIntent` is the system's own PIN, pattern or password screen. */
@Composable
actual fun rememberScreenLock(title: String, text: String, onAnswer: (Boolean) -> Unit): ScreenLock {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val keyguard = remember(context) { context.getSystemService(KeyguardManager::class.java) }
    val answer by rememberUpdatedState(onAnswer)
    val texts by rememberUpdatedState(title to text)
    var isSet by remember { mutableStateOf(keyguard.isDeviceSecure) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        answer(it.resultCode == Activity.RESULT_OK)
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) isSet = keyguard.isDeviceSecure }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return remember(launcher, keyguard) {
        object : ScreenLock {
            override val isSet: Boolean get() = isSet

            override fun ask() {
                // Null when the lock was removed in the meantime: the screen then says to set one.
                @Suppress("DEPRECATION")
                val intent = keyguard.createConfirmDeviceCredentialIntent(texts.first, texts.second)
                isSet = keyguard.isDeviceSecure && intent != null
                if (intent == null) return
                try {
                    launcher.launch(intent)
                } catch (e: ActivityNotFoundException) {
                    answer(false)
                }
            }

            override fun openSettings() {
                for (action in listOf(Settings.ACTION_SECURITY_SETTINGS, Settings.ACTION_SETTINGS)) {
                    try {
                        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        return
                    } catch (e: ActivityNotFoundException) {
                        // The next, more general one.
                    }
                }
            }
        }
    }
}

@Composable
actual fun rememberPhoneName(): String {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        runCatching { Settings.Global.getString(resolver, Settings.Global.DEVICE_NAME) }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL.orEmpty()
    }
}

@Composable
actual fun OnLeave(onLeave: () -> Unit) {
    val activity = LocalContext.current.findActivity()
    val leave by rememberUpdatedState(onLeave)
    DisposableEffect(activity) {
        onDispose { if (activity?.isChangingConfigurations != true) leave() }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
