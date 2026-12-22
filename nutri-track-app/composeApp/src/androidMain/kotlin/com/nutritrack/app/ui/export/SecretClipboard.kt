package com.nutritrack.app.ui.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import kotlin.concurrent.thread

/**
 * The recovery phrase on the clipboard (P2-DESIGN.md §2.3): copied marked sensitive, cleared [SECRET_CLIP_SECONDS]
 * later, and, if the process did not live that long (the app swiped away), cleared at the next start when the app
 * has focus again. Each copy's system stamp is kept in the app's preferences (no backup holds them) until then, so
 * only that copy is ever cleared, never something copied after it.
 */
object SecretClipboard {
    private const val PREFS = "secret_clip"
    private const val LABEL = "label"

    fun copy(context: Context, label: String, text: String) {
        val app = context.applicationContext
        val clipboard = app.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply {
            // ClipDescription.EXTRA_IS_SENSITIVE (API 33); the key is read by older versions' keyboards too.
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        clipboard.setPrimaryClip(clip)
        val secret = secret(app, clipboard)
        // The system stamps the clip when it becomes the primary one: that stamp tells it apart from a later copy.
        secret.copied(runCatching { clipboard.primaryClipDescription?.timestamp }.getOrNull(), label)
        Handler(Looper.getMainLooper()).postDelayed({ secret.clearAfterDelay() }, SECRET_CLIP_SECONDS * 1000L)
    }

    /** At start, once the app has focus (only then may it read the clipboard): a copy the delay did not clear. */
    fun clearLeftover(context: Context) {
        val app = context.applicationContext
        val clipboard = app.getSystemService(ClipboardManager::class.java) ?: return
        // The first look at the preferences reads a file, and nearly always there is no copy to clear.
        thread(name = "secret-clip") {
            if (app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(LABEL)) {
                Handler(Looper.getMainLooper()).post { secret(app, clipboard).clearLeftover() }
            }
        }
    }

    private fun secret(app: Context, clipboard: ClipboardManager): SecretClip {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return SecretClip(
            object : SecretClip.Clipboard {
                override fun current(): SecretClip.Copy? = runCatching { clipboard.primaryClipDescription }.getOrNull()
                    ?.let { SecretClip.Copy(it.timestamp, it.label?.toString()) }

                override fun clear() {
                    runCatching {
                        if (Build.VERSION.SDK_INT >= 28) clipboard.clearPrimaryClip()
                        else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                }
            },
            object : SecretClip.Store {
                override fun save(copy: SecretClip.Copy) {
                    prefs.edit().putLong("stamp", copy.stamp ?: NO_STAMP).putString(LABEL, copy.label).apply()
                }

                override fun load(): SecretClip.Copy? {
                    if (!prefs.contains(LABEL)) return null
                    val stamp = prefs.getLong("stamp", NO_STAMP)
                    return SecretClip.Copy(stamp.takeIf { it != NO_STAMP }, prefs.getString(LABEL, null))
                }

                override fun forget() {
                    prefs.edit().clear().apply()
                }
            },
        )
    }

    private const val NO_STAMP = Long.MIN_VALUE
}

/** How long a copied secret stays on the clipboard. */
internal const val SECRET_CLIP_SECONDS = 60L

/** The rules of [SecretClipboard], apart from Android, so a host test can check them. */
internal class SecretClip(private val clipboard: Clipboard, private val store: Store) {
    /** A clip: its system stamp (null if it could not be read) and its label. */
    data class Copy(val stamp: Long?, val label: String?)

    interface Clipboard {
        /** The primary clip; null when there is none, or when the app may not read it now (in the background). */
        fun current(): Copy?
        fun clear()
    }

    interface Store {
        fun save(copy: Copy)
        fun load(): Copy?
        fun forget()
    }

    fun copied(stamp: Long?, label: String) = store.save(Copy(stamp, label))

    /**
     * [SECRET_CLIP_SECONDS] after the copy, while the process still runs. In the background Android may not let the
     * app read the clipboard: then it is cleared anyway, since the secret may still be there.
     */
    fun clearAfterDelay() {
        val saved = store.load() ?: return
        val now = clipboard.current()
        if (now == null || same(now, saved)) clipboard.clear()
        store.forget()
    }

    /** At the next start, with focus (the clipboard can be read): clears the copy if it is still there. */
    fun clearLeftover() {
        val saved = store.load() ?: return
        val now = clipboard.current()
        if (now != null && same(now, saved)) clipboard.clear()
        store.forget()
    }

    private fun same(now: Copy, saved: Copy): Boolean =
        if (saved.stamp != null) now.stamp == saved.stamp else now.label == saved.label
}
