package com.nutritrack.app.ui.scanner

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The camera and its permission: platform code, kept out of `commonMain` (UI conventions). Android: CameraX with
 * the zxing-cpp decoder, both on the phone (ScannerPlatform.android.kt). iOS: not built yet; the camera is reported
 * unavailable, so the scanner offers "Type the barcode" only.
 */

/** Whether the scanner may use the camera. */
enum class CameraAccess {
    /** Granted: the camera view runs. */
    GRANTED,

    /** Not granted yet (or denied once, may be asked again): one line of explanation, then the system dialog. */
    ASK,

    /** Denied for good ("Don't ask again"): only the system settings can turn it on. */
    DENIED,

    /** No camera here (or the platform has no scanner yet): the barcode can be typed. */
    UNAVAILABLE,
}

/** The camera permission. [access] is state: it changes after [request] and when the user comes back from settings. */
interface CameraPermission {
    val access: CameraAccess

    /** Shows the system's permission dialog. */
    fun request()

    /** Opens the app's page in the system settings, where the camera can be turned on. */
    fun openSettings()
}

/** A symbol read from a frame: its digits as decoded, and whether it was a UPC-E (8 digits that stand for a UPC-A). */
data class ScannedSymbol(val text: String, val upcE: Boolean)

@Composable
expect fun rememberCameraPermission(): CameraPermission

/**
 * The camera view, reading EAN-13, EAN-8, UPC-A and UPC-E from every frame it analyses. [onFrame] gets the symbol
 * of a frame, or null when the frame had none (so that "read twice in a row" means two frames in a row). Called on
 * the main thread.
 *
 * @param torch the flashlight; ignored when the camera has none
 * @param onTorchAvailable told once the camera runs whether it has a flashlight (the torch button shows only then)
 */
@Composable
expect fun BarcodeCamera(
    torch: Boolean,
    onFrame: (ScannedSymbol?) -> Unit,
    onTorchAvailable: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
)


/**
 * The camera view for an invite QR code (UX 3.11): [onText] gets the text of a QR code in a frame, or null. Decoded on
 * the phone like the barcodes. Called on the main thread.
 */
@Composable
expect fun QrCamera(onText: (String?) -> Unit, modifier: Modifier = Modifier)
