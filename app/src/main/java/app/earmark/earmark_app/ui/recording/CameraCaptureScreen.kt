package app.earmark.earmark_app.ui.recording

import android.app.Activity
import android.content.Context
import android.graphics.Color as AndroidColor
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import app.earmark.earmark_app.data.PhotoAttachment
import app.earmark.earmark_app.data.RecordingController
import app.earmark.earmark_app.data.RecordingUiState
import app.earmark.earmark_app.data.LibraryRepository
import app.earmark.earmark_app.ui.components.PhotoImage
import app.earmark.earmark_app.util.TimeFormat
import app.earmark.earmark_app.util.Ulid
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val CameraBg = Color(0xFF090908)
private val CameraSurface = Color(0xFF24221E)
private val CameraCream = Color(0xFFF7F1E5)
private val CameraCoral = Color(0xFFF06A35)

@Composable
fun CameraCaptureScreen(
    state: RecordingUiState.Active,
    controller: RecordingController,
    library: LibraryRepository,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val imageCapture = remember {
        @Suppress("DEPRECATION")
        ImageCapture.Builder()
            .setTargetResolution(Size(1600, 1600))
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setJpegQuality(88)
            .build()
    }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var capturing by remember { mutableStateOf(false) }
    var lastThumb by remember { mutableStateOf<String?>(null) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var capturedCount by remember { mutableIntStateOf(state.photoCount) }

    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val controllerInsets = window?.let { WindowCompat.getInsetsController(it, view) }
        val wasLightStatus = controllerInsets?.isAppearanceLightStatusBars
        val wasLightNav = controllerInsets?.isAppearanceLightNavigationBars
        controllerInsets?.isAppearanceLightStatusBars = false
        controllerInsets?.isAppearanceLightNavigationBars = false
        onDispose {
            controllerInsets?.isAppearanceLightStatusBars = wasLightStatus ?: true
            controllerInsets?.isAppearanceLightNavigationBars = wasLightNav ?: true
        }
    }

    BackHandler { onDone() }

    LaunchedEffect(Unit) {
        try {
            val cameraProvider = awaitCameraProvider(context)
            provider = cameraProvider
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                imageCapture
            )
        } catch (e: Exception) {
            error = e.message ?: "Camera is unavailable."
        }
    }

    DisposableEffect(Unit) {
        onDispose { provider?.unbindAll() }
    }

    LaunchedEffect(flashMode) {
        runCatching { imageCapture.flashMode = flashMode }
    }

    fun takePhoto() {
        if (capturing || error != null) return
        val offsetMs = state.elapsedMs
        val wasPaused = state.paused
        val fileName = "photo_${offsetMs.toString().padStart(7, '0')}_${Ulid.new().take(8)}.jpg"
        val target = library.photoFile(state.folderName, fileName)
        capturing = true
        val options = ImageCapture.OutputFileOptions.Builder(target).build()
        imageCapture.takePicture(
            options,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    controller.addPhoto(
                        PhotoAttachment(
                            id = Ulid.new(),
                            fileName = fileName,
                            offsetMs = offsetMs,
                            duringPause = wasPaused,
                            createdAt = System.currentTimeMillis()
                        )
                    )
                    lastThumb = target.absolutePath
                    capturedCount = controller.pendingPhotos().size
                    capturing = false
                }

                override fun onError(exception: ImageCaptureException) {
                    capturing = false
                    error = exception.message ?: "Could not take the photo."
                    runCatching { target.delete() }
                }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(CameraBg)) {
        if (error == null) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Rounded.PhotoCamera,
                    contentDescription = null,
                    tint = CameraCream.copy(alpha = 0.5f),
                    modifier = Modifier.size(44.dp)
                )
                Spacer(Modifier.size(12.dp))
                Text(
                    "Camera unavailable",
                    style = MaterialTheme.typography.titleLarge,
                    color = CameraCream
                )
                Text(
                    error.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CameraCream.copy(alpha = 0.65f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp)
                )
                TextButton(onClick = onDone, modifier = Modifier.padding(top = 10.dp)) {
                    Text("Back to recording", color = CameraCoral)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDone) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close camera", tint = CameraCream)
                }
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.58f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (state.paused) CameraCream.copy(alpha = 0.4f) else CameraCoral)
                        )
                        Text(
                            if (state.paused) {
                                "PAUSED · ${TimeFormat.duration(state.elapsedMs)}"
                            } else {
                                "REC · ${TimeFormat.duration(state.elapsedMs)}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = CameraCream,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = MaterialTheme.typography.labelMedium.letterSpacing
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = {
                        flashMode = when (flashMode) {
                            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                            ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
                            else -> ImageCapture.FLASH_MODE_AUTO
                        }
                    },
                    enabled = error == null
                ) {
                    Icon(
                        when (flashMode) {
                            ImageCapture.FLASH_MODE_ON -> Icons.Rounded.FlashOn
                            ImageCapture.FLASH_MODE_OFF -> Icons.Rounded.FlashOff
                            else -> Icons.Rounded.FlashAuto
                        },
                        contentDescription = "Toggle flash",
                        tint = CameraCream
                    )
                }
                TextButton(onClick = onDone) {
                    Text("Done", color = CameraCream, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.weight(1f))

            if (error == null) {
                Text(
                    "Recording continues while you take photos",
                    style = MaterialTheme.typography.bodySmall,
                    color = CameraCream.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.dp, CameraCream.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    ) {
                        val thumb = lastThumb?.let { File(it) }
                        if (thumb != null && thumb.exists()) {
                            PhotoImage(
                                file = thumb,
                                contentDescription = "Last photo",
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(15.dp)),
                                maxDimension = 220
                            )
                        }
                    }
                    Surface(
                        onClick = { takePhoto() },
                        enabled = !capturing,
                        shape = CircleShape,
                        color = CameraCream,
                        modifier = Modifier.size(84.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (capturing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(30.dp),
                                    strokeWidth = 2.5.dp,
                                    color = CameraCoral
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(CameraCream)
                                        .border(2.dp, CameraBg.copy(alpha = 0.18f), CircleShape)
                                )
                            }
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = CameraSurface
                    ) {
                        Text(
                            if (capturedCount > 0) "$capturedCount photo${if (capturedCount == 1) "" else "s"}" else "0 photos",
                            style = MaterialTheme.typography.labelMedium,
                            color = CameraCream.copy(alpha = 0.9f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

private suspend fun awaitCameraProvider(context: Context): ProcessCameraProvider =
    suspendCancellableCoroutine { continuation ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                try {
                    continuation.resume(future.get())
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }
