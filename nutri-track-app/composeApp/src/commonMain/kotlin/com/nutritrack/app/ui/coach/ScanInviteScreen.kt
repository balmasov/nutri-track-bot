package com.nutritrack.app.ui.coach

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.scan_allow
import com.nutritrack.app.resources.scan_hint
import com.nutritrack.app.resources.scan_no_camera
import com.nutritrack.app.resources.scan_not_invite
import com.nutritrack.app.resources.scan_permission
import com.nutritrack.app.resources.scan_settings
import com.nutritrack.app.resources.scan_title
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.NutriTopAppBar
import com.nutritrack.app.ui.scanner.CameraAccess
import com.nutritrack.app.ui.scanner.QrCamera
import com.nutritrack.app.ui.scanner.rememberCameraPermission
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.invite.InviteToken

/**
 * Scanning the coach's invite QR code inside the app (UX 3.11; the phone's own camera app opens the link too). Only
 * an invite link goes on, to the accept screen; any other QR code just says so. Frames are decoded on the phone.
 */
@Composable
fun ScanInviteScreen(onBack: () -> Unit, onInvite: (String) -> Unit, modifier: Modifier = Modifier) {
    val permission = rememberCameraPermission()
    var notInvite by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val invite by rememberUpdatedState(onInvite)
    LaunchedEffect(permission.access) {
        if (permission.access == CameraAccess.ASK) permission.request()
    }
    Scaffold(
        modifier = modifier,
        topBar = { NutriTopAppBar(stringResource(Res.string.scan_title), onBack = onBack) },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
            when (permission.access) {
                CameraAccess.GRANTED -> {
                    Body(stringResource(Res.string.scan_hint))
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).padding(vertical = 16.dp)) {
                        QrCamera(
                            onText = { text ->
                                if (text == null || done) return@QrCamera
                                if (InviteToken.fromLink(text) != null) {
                                    done = true
                                    invite(text.trim())
                                } else {
                                    notInvite = true
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (notInvite) Body(stringResource(Res.string.scan_not_invite))
                }
                CameraAccess.UNAVAILABLE -> Body(stringResource(Res.string.scan_no_camera))
                CameraAccess.ASK -> {
                    Body(stringResource(Res.string.scan_permission))
                    Button(onClick = permission::request, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(Res.string.scan_allow)) }
                }
                CameraAccess.DENIED -> {
                    Body(stringResource(Res.string.scan_permission))
                    Button(onClick = permission::openSettings, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(Res.string.scan_settings)) }
                }
            }
        }
    }
}
