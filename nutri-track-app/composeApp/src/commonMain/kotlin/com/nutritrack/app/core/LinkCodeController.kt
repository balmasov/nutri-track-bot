package com.nutritrack.app.core

import com.nutritrack.shared.p2.P2Devices
import com.nutritrack.shared.p2.P2Service
import com.nutritrack.shared.p2.RelayProblem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock

/** What "Link this phone" shows. */
sealed interface LinkCodeUi {
    data object Making : LinkCodeUi

    /** [expiresAt] in epoch ms. [connected] false: the last poll did not reach our server. */
    data class Ready(val text: String, val expiresAt: Long, val connected: Boolean = true) : LinkCodeUi

    data object Expired : LinkCodeUi

    data class Failed(val problem: RelayProblem) : LinkCodeUi

    /** The other phone scanned the code; [name] is what it is called. */
    data class Linked(val name: String) : LinkCodeUi
}

/** What showing a code needs of the domain (`P2Service` in the app, a script in the tests). */
interface NewPhoneLink {
    suspend fun showCode(): P2Devices.Code

    /** Asks our server for messages; false: it was not reached. */
    suspend fun poll(): Boolean

    /** The name of the phone that scanned the code; null: none has. */
    suspend fun linkedWith(): String?

    /** The code is worth nothing from now on. */
    fun hideCode()

    /** [hideCode], and an identity that was made for the code goes again when no phone is linked. */
    suspend fun leave()

    companion object {
        fun of(p2: P2Service): NewPhoneLink = object : NewPhoneLink {
            override suspend fun showCode() = withContext(Dispatchers.Default) { p2.devices.showCode() }

            override suspend fun poll() = withContext(Dispatchers.Default) { p2.sync.poll().failure == null }

            override suspend fun linkedWith() = withContext(Dispatchers.Default) { p2.devices.devices().minByOrNull { it.addedAt }?.name }

            override fun hideCode() = p2.devices.hideCode()

            override suspend fun leave() = withContext(Dispatchers.Default) { p2.forgetUnusedIdentity() }
        }
    }
}

/**
 * The code of a phone that wants to be linked (P2-DESIGN.md §7.2), from opening its screen until it is left. It is here
 * and not on the screen because a rotation or a look at another app must not make a new code, and because leaving has
 * to delete the identity that was made for it, whatever happens to the screen. The code is in memory only.
 */
class LinkCodeController(
    private val phone: NewPhoneLink,
    private val scope: CoroutineScope,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val changed: () -> Unit,
) {
    private val _state = MutableStateFlow<LinkCodeUi>(LinkCodeUi.Making)
    val state: StateFlow<LinkCodeUi> = _state.asStateFlow()

    private var open = false
    private var making: Job? = null
    private var closing: Job? = null

    /** The screen is there: the first time, or again after a rotation. */
    fun open() {
        if (open) return
        open = true
        newCode()
    }

    fun newCode() {
        making?.cancel()
        _state.value = LinkCodeUi.Making
        making = scope.launch {
            // Left and opened again at once: the clean-up of the last code must not take the new one with it.
            closing?.join()
            val made = try {
                phone.showCode()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The keys could not be stored on this phone.
                P2Devices.Code.Failed(RelayProblem.REFUSED)
            }
            _state.value = when (made) {
                is P2Devices.Code.Ready -> LinkCodeUi.Ready(made.text, made.expiresAt)
                is P2Devices.Code.Failed -> LinkCodeUi.Failed(made.problem)
            }
        }
    }

    /** The screen was left: the code is worth nothing any more, and an identity made for it goes again. */
    fun close() {
        if (!open) return
        open = false
        making?.cancel()
        _state.value = LinkCodeUi.Making
        closing = scope.launch {
            phone.leave()
            changed()
        }
    }

    /** Asks whether the other phone has scanned the code; called every few seconds while the screen is visible. */
    suspend fun poll() {
        if (_state.value !is LinkCodeUi.Ready || arrived()) return
        val connected = phone.poll()
        // Left, or another code was asked for in the meantime.
        val ready = _state.value as? LinkCodeUi.Ready ?: return
        if (arrived()) return
        if (now() >= ready.expiresAt) {
            phone.hideCode()
            _state.value = LinkCodeUi.Expired
        } else {
            _state.value = ready.copy(connected = connected)
        }
    }

    private suspend fun arrived(): Boolean {
        val other = phone.linkedWith() ?: return false
        if (_state.value !is LinkCodeUi.Ready) return true
        _state.value = LinkCodeUi.Linked(other)
        changed()
        return true
    }
}
