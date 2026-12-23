package com.nutritrack.app.ui.scanner

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@Composable
actual fun rememberCameraPermission(): CameraPermission {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var access by remember { mutableStateOf(currentAccess(context, asked = false)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        access = currentAccess(context, asked = true)
    }
    // Back from the system settings (or a permission changed while the app was away): read it again.
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = currentAccess(context, asked = access == CameraAccess.DENIED)
                if (now == CameraAccess.GRANTED || access == CameraAccess.GRANTED) access = now
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return remember(launcher) {
        object : CameraPermission {
            override val access: CameraAccess get() = access

            override fun request() = launcher.launch(Manifest.permission.CAMERA)

            override fun openSettings() {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
        }
    }
}

/**
 * Granted, or not: before the first request Android cannot tell "never asked" from "denied for good" (both have
 * no rationale), so it is ASK until a request has answered. After a denied request without a rationale the system
 * will not show its dialog again: DENIED.
 */
private fun currentAccess(context: Context, asked: Boolean): CameraAccess {
    if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) return CameraAccess.UNAVAILABLE
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
        return CameraAccess.GRANTED
    }
    val activity = context.findActivity()
    val rationale = activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true
    return if (asked && !rationale) CameraAccess.DENIED else CameraAccess.ASK
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
actual fun BarcodeCamera(
    torch: Boolean,
    onFrame: (ScannedSymbol?) -> Unit,
    onTorchAvailable: (Boolean) -> Unit,
    modifier: Modifier,
) = AnalyzingCamera(torch, { RetailBarcodeDecoder().let { d -> d::read } }, onFrame, onTorchAvailable, modifier)

@Composable
actual fun QrCamera(onText: (String?) -> Unit, modifier: Modifier) =
    AnalyzingCamera(false, { QrDecoder().let { d -> d::read } }, onText, {}, modifier)

/** The back camera with a preview, each analysed frame given to the decoder that [decoder] makes. */
@Composable
private fun <T> AnalyzingCamera(
    torch: Boolean,
    decoder: () -> (ImageProxy) -> T?,
    onFrame: (T?) -> Unit,
    onTorchAvailable: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val frame by rememberUpdatedState(onFrame)
    val torchAvailable by rememberUpdatedState(onTorchAvailable)
    var camera by remember { mutableStateOf<Camera?>(null) }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val analysis: ExecutorService = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(lifecycleOwner) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        providerFuture.addListener({
            val cameraProvider = runCatching { providerFuture.get() }.getOrNull() ?: return@addListener
            provider = cameraProvider
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            // Made on the analysis thread, with the first frame: it loads a native library.
            val decode by lazy(LazyThreadSafetyMode.NONE) { decoder() }
            // 1280×720 frames, not CameraX's 640×480: a barcode a third of the frame wide still has about three
            // pixels a bar, and a slightly blurred one is read (DecoderRobustnessTest). The newest frame only.
            val imageAnalysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                        .setResolutionStrategy(
                            ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                        )
                        .build(),
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            imageAnalysis.setAnalyzer(analysis) { image ->
                val symbol = image.use { decode(it) }
                mainExecutor.execute { frame(symbol) }
            }
            val selector = if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                CameraSelector.DEFAULT_BACK_CAMERA
            } else {
                CameraSelector.DEFAULT_FRONT_CAMERA
            }
            runCatching {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, imageAnalysis)
            }.onSuccess {
                camera = it
                torchAvailable(it.cameraInfo.hasFlashUnit())
            }
        }, mainExecutor)
        onDispose {
            provider?.unbindAll()
            camera = null
        }
    }
    DisposableEffect(Unit) { onDispose { analysis.shutdown() } }

    LaunchedEffect(camera, torch) {
        val current = camera ?: return@LaunchedEffect
        if (current.cameraInfo.hasFlashUnit()) current.cameraControl.enableTorch(torch)
    }

    // The picture fills the view and is larger than it: without the clip it covers the text above and below.
    AndroidView(factory = { previewView }, modifier = modifier.clipToBounds())
}
