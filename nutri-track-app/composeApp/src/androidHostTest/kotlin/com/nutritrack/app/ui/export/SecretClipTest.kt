package com.nutritrack.app.ui.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The copied recovery phrase is cleared after the delay, or at the next start if the process did not live that long. */
class SecretClipTest {
    private class FakeClipboard : SecretClip.Clipboard {
        var clip: SecretClip.Copy? = null
        var readable = true
        var clears = 0

        override fun current(): SecretClip.Copy? = clip.takeIf { readable }
        override fun clear() {
            clears++
            clip = null
        }
    }

    private class MemoryStore : SecretClip.Store {
        var saved: SecretClip.Copy? = null
        override fun save(copy: SecretClip.Copy) {
            saved = copy
        }
        override fun load(): SecretClip.Copy? = saved
        override fun forget() {
            saved = null
        }
    }

    private val clipboard = FakeClipboard()
    private val store = MemoryStore()

    /** A copy of the phrase, stamped by the system, then the process dies (the store survives, the delay does not). */
    private fun copiedThenKilled(stamp: Long = 1000L) {
        clipboard.clip = SecretClip.Copy(stamp, "Recovery phrase")
        SecretClip(clipboard, store).copied(stamp, "Recovery phrase")
    }

    @Test
    fun theNextStartClearsThePhraseThatIsStillThere() {
        copiedThenKilled()
        SecretClip(clipboard, store).clearLeftover()
        assertNull(clipboard.clip)
        assertEquals(1, clipboard.clears)
        assertNull(store.saved, "done: nothing left to check")
    }

    @Test
    fun theNextStartLeavesAnythingCopiedAfterIt() {
        copiedThenKilled()
        clipboard.clip = SecretClip.Copy(2000L, "Recovery phrase") // the user copied something else since
        SecretClip(clipboard, store).clearLeftover()
        assertEquals(0, clipboard.clears)
        assertNull(store.saved)
    }

    @Test
    fun theNextStartWithAnEmptyClipboardForgetsTheStamp() {
        copiedThenKilled()
        clipboard.clip = null
        SecretClip(clipboard, store).clearLeftover()
        assertEquals(0, clipboard.clears)
        assertNull(store.saved)
    }

    @Test
    fun theDelayClearsItEvenWhenTheClipboardCannotBeReadAndTheNextStartHasNothingToDo() {
        copiedThenKilled()
        clipboard.readable = false // the app is in the background
        SecretClip(clipboard, store).clearAfterDelay()
        assertEquals(1, clipboard.clears)
        assertNull(store.saved)
        clipboard.readable = true
        SecretClip(clipboard, store).clearLeftover()
        assertEquals(1, clipboard.clears)
    }

    @Test
    fun theDelayLeavesALaterCopy() {
        copiedThenKilled()
        clipboard.clip = SecretClip.Copy(2000L, "a recipe")
        SecretClip(clipboard, store).clearAfterDelay()
        assertEquals(0, clipboard.clears)
        assertNull(store.saved)
    }

    @Test
    fun withoutAStampTheLabelDecides() {
        clipboard.clip = SecretClip.Copy(null, "Recovery phrase")
        SecretClip(clipboard, store).copied(null, "Recovery phrase")
        SecretClip(clipboard, store).clearLeftover()
        assertEquals(1, clipboard.clears)
    }
}
