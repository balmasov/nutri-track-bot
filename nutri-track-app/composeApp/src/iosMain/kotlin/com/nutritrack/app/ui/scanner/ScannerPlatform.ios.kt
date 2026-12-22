package com.nutritrack.app.ui.scanner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/** iOS comes later: no camera scanner yet. The scanner offers "Type the barcode", which works without it. */
@Composable
actual fun rememberCameraPermission(): CameraPermission = remember {
    object : CameraPermission {
        override val access = CameraAccess.UNAVAILABLE

        override fun request() = Unit

        override fun openSettings() = Unit
    }
}

@Composable
actual fun BarcodeCamera(
    torch: Boolean,
    onFrame: (ScannedSymbol?) -> Unit,
    onTorchAvailable: (Boolean) -> Unit,
    modifier: Modifier,
) = Unit

@Composable
actual fun QrCamera(onText: (String?) -> Unit, modifier: Modifier) = Unit
