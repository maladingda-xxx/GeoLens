package com.example.geolens.feature.lens

import android.content.Context
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.camera.core.FocusMeteringAction
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.geolens.data.media.DraftImageStore
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RecordId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

class CameraCaptureController(
    private val context: Context,
    private val store: DraftImageStore,
    private val scope: CoroutineScope,
) {
    private var boundCamera: androidx.camera.core.Camera? = null
    private var provider: ProcessCameraProvider? = null
    private var capture: ImageCapture? = null
    private var active = true

    fun bind(previewView: PreviewView, owner: LifecycleOwner, onError: (Failure) -> Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (!active) return@addListener
            try {
                val cameraProvider = future.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val imageCapture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                cameraProvider.unbindAll()
                boundCamera = cameraProvider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
                provider = cameraProvider; capture = imageCapture
            } catch (_: SecurityException) { onError(Failure.DENIED) }
              catch (_: Exception) { onError(Failure.CAMERA_UNAVAILABLE) }
        }, ContextCompat.getMainExecutor(context))
    }

    fun capture(onResult: (Outcome<RecordId>) -> Unit, onError: (Failure) -> Unit) {
        val imageCapture = capture ?: run { onError(Failure.BUSY); return }
        scope.launch {
            val raw = when (val created = store.createCameraTempFile()) {
                is Outcome.Error -> { onError(created.reason); return@launch }
                is Outcome.Success -> created.value
            }
            try {
                imageCapture.takePicture(
                    ImageCapture.OutputFileOptions.Builder(raw).build(), ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                            scope.launch {
                                val imported = store.importFile(raw)
                                store.discardCameraTempFile(raw)
                                onResult(imported)
                            }
                        }
                        override fun onError(exception: ImageCaptureException) {
                            scope.launch { store.discardCameraTempFile(raw) }
                            onError(Failure.INVALID_IMAGE)
                        }
                    },
                )
            } catch (_: SecurityException) {
                store.discardCameraTempFile(raw); onError(Failure.DENIED)
            } catch (_: IllegalStateException) {
                store.discardCameraTempFile(raw); onError(Failure.BUSY)
            }
        }
    }

    fun focus(view: PreviewView, tap: Offset) {
        val camera = boundCamera ?: return
        val point = view.meteringPointFactory.createPoint(tap.x, tap.y)
        val action = FocusMeteringAction.Builder(point).build()
        if (camera.cameraInfo.isFocusMeteringSupported(action)) camera.cameraControl.startFocusAndMetering(action)
    }

    fun release() {
        boundCamera = null
        active = false; capture = null; provider?.unbindAll(); provider = null
    }
}

@Composable
fun CameraPreview(
    controller: CameraCaptureController,
    modifier: Modifier = Modifier,
    onError: (Failure) -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val preview = remember { PreviewView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        scaleType = PreviewView.ScaleType.FILL_CENTER
    } }
    DisposableEffect(controller, owner) {
        controller.bind(preview, owner, onError)
        onDispose { controller.release() }
    }
    var focusAt by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(focusAt) {
        if (focusAt != null) {
            kotlinx.coroutines.delay(1250)
            focusAt = null
        }
    }
    Box(modifier) {
        AndroidView(factory = { preview }, modifier = Modifier.matchParentSize())
        Canvas(Modifier.matchParentSize().pointerInput(controller) {
            detectTapGestures { tap -> controller.focus(preview, tap); focusAt = tap }
        }) {
            focusAt?.let { point ->
                for (x in listOf(-1, 1)) for (y in listOf(-1, 1)) {
                    val origin = point + Offset(x * 39.dp.toPx(), y * 39.dp.toPx())
                    val ink = Color(0xFFFFDF6D)
                    drawLine(ink, origin, origin - Offset(x * 16.dp.toPx(), 0f), 2.dp.toPx())
                    drawLine(ink, origin, origin - Offset(0f, y * 16.dp.toPx()), 2.dp.toPx())
                }
            }
        }
    }
}
