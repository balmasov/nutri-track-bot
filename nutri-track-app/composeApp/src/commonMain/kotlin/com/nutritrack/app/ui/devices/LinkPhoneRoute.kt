package com.nutritrack.app.ui.devices

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.linkphone_lock_prompt
import com.nutritrack.app.resources.linkphone_title
import com.nutritrack.app.ui.scanner.QrCamera
import com.nutritrack.app.ui.scanner.rememberCameraPermission
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.LinkCode
import com.nutritrack.shared.p2.P2Devices
import com.nutritrack.shared.p2.RelayProblem
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The new phone answers within seconds: it asks every 3 seconds while its code is on the screen. */
private val ANSWER_POLL = 2.seconds
private const val ANSWER_POLLS = 15

/** What linking needs of the domain (`P2Devices` in the app, a script in the tests). */
internal interface PhoneLinker {
    /** Outlives the screen: a link that was started is finished. */
    val scope: CoroutineScope

    suspend fun scanned(text: String): P2Devices.Scanned

    suspend fun link(code: LinkCode, phone: NewPhone): P2Devices.Linked

    /** Asks the relay once; true when the phone of [code] has answered. */
    suspend fun answered(code: LinkCode): Boolean

    /** The screen was left. */
    fun left()
}

@Composable
internal fun LinkPhoneRoute(onBack: () -> Unit, onFoodDatabases: () -> Unit) {
    val app = LocalAppCore.current
    val status by app.p2.collectAsState()
    val linker = remember(app) {
        object : PhoneLinker {
            override val scope get() = app.scope

            override suspend fun scanned(text: String) = withContext(Dispatchers.Default) { app.core.p2.devices.scanned(text) }

            override suspend fun link(code: LinkCode, phone: NewPhone): P2Devices.Linked {
                val linked = try {
                    withContext(Dispatchers.Default) {
                        val from = if (phone.everything) null else app.core.diary.today()
                        app.core.p2.devices.link(code, phone.name, phone.ownName, from)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The keys could not be stored on this phone.
                    P2Devices.Linked.Failed(RelayProblem.REFUSED)
                }
                app.changed()
                return linked
            }

            override suspend fun answered(code: LinkCode): Boolean = withContext(Dispatchers.Default) {
                app.core.p2.sync.poll()
                app.core.p2.devices.devices().any { it.deviceId == code.keys.deviceId && it.lastActiveAt != null }
            }.also { if (it) app.changed() }

            override fun left() {
                app.scope.launch {
                    withContext(Dispatchers.Default) { app.core.p2.forgetUnusedIdentity() }
                    app.changed()
                }
            }
        }
    }
    LinkPhoneFlow(linker, ownName = status.sync.ownName.takeIf { status.sync.on }, suggestion = rememberPhoneName(), onBack, onFoodDatabases)
}

/**
 * Locked → scan → names → result. That the lock was passed is kept in memory only, never saved and never an argument of a
 * route: after a rotation, after the process was ended and after the app was left, the lock is asked again before the
 * scanner is there. Cancelling the lock goes back.
 */
@Composable
internal fun LinkPhoneFlow(
    linker: PhoneLinker,
    ownName: String?,
    suggestion: String,
    onBack: () -> Unit,
    onFoodDatabases: () -> Unit,
    camera: @Composable (onText: (String?) -> Unit, modifier: Modifier) -> Unit = { onText, modifier -> QrCamera(onText, modifier) },
) {
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var step by remember { mutableStateOf<LinkPhoneUi?>(null) }
    var code by remember { mutableStateOf<LinkCode?>(null) }
    // Passed since the app was last left. Every way to the scanner asks for it, also the one after a failed link.
    var unlocked by remember { mutableStateOf(false) }
    // The camera sends the same code with every frame: each is looked at once.
    var reading by remember { mutableStateOf<String?>(null) }
    // Saved: the system's lock screen may rebuild this one, which must not ask a second time over the first.
    var asked by rememberSaveable { mutableStateOf(false) }
    val lock = rememberScreenLock(stringResource(Res.string.linkphone_title), stringResource(Res.string.linkphone_lock_prompt)) { passed ->
        unlocked = passed
        if (passed) {
            reading = null
            step = LinkPhoneUi.Scan()
        } else {
            onBack()
        }
    }
    LaunchedEffect(lock.isSet) {
        if (lock.isSet && step == null && !asked) {
            asked = true
            lock.ask()
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_STOP) return@LifecycleEventObserver
            // The app was left: whoever comes back is asked again. A link that was confirmed before goes on.
            unlocked = false
            if (step is LinkPhoneUi.Scan || step is LinkPhoneUi.Names || step is LinkPhoneUi.Gone || step is LinkPhoneUi.Failed) {
                step = null
                code = null
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    OnLeave(linker::left)

    fun scan() {
        code = null
        reading = null
        step = if (unlocked) LinkPhoneUi.Scan() else null
    }

    fun read(text: String?) {
        if (text == null || text == reading || step !is LinkPhoneUi.Scan) return
        reading = text
        scope.launch {
            val found = linker.scanned(text)
            if (step !is LinkPhoneUi.Scan) return@launch
            if (found is P2Devices.Scanned.Ok) {
                code = found.code
                step = LinkPhoneUi.Names(ownName, suggestion)
            } else {
                step = LinkPhoneUi.Scan(found)
            }
        }
    }

    fun link(phone: NewPhone) {
        val scanned = code ?: return
        step = LinkPhoneUi.Linking
        linker.scope.launch {
            when (val linked = linker.link(scanned, phone)) {
                P2Devices.Linked.Gone -> step = LinkPhoneUi.Gone
                is P2Devices.Linked.Failed -> step = LinkPhoneUi.Failed(linked.problem)
                P2Devices.Linked.Done -> {
                    step = LinkPhoneUi.Waiting(phone.name)
                    repeat(ANSWER_POLLS) {
                        if (linker.answered(scanned)) {
                            step = LinkPhoneUi.Done(phone.name)
                            return@launch
                        }
                        delay(ANSWER_POLL)
                    }
                    step = LinkPhoneUi.NoAnswer(phone.name)
                }
            }
        }
    }
    LinkPhoneScreen(
        state = step ?: LinkPhoneUi.Locked(lock.isSet),
        onBack = onBack,
        onUnlock = lock::ask,
        onSecuritySettings = lock::openSettings,
        onLink = ::link,
        onScanAgain = ::scan,
        onFoodDatabases = onFoodDatabases,
        onDone = onBack,
        permission = rememberCameraPermission(),
        camera = { camera(::read, it) },
    )
}
