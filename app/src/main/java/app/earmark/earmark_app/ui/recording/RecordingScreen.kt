package app.earmark.earmark_app.ui.recording

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.earmark.earmark_app.data.LibraryRepository
import app.earmark.earmark_app.data.PhotoAttachment
import app.earmark.earmark_app.data.RecordingController
import app.earmark.earmark_app.data.RecordingUiState
import app.earmark.earmark_app.ui.components.LiveWaveform
import app.earmark.earmark_app.ui.components.PhotoImage
import app.earmark.earmark_app.ui.components.ThinProgress
import app.earmark.earmark_app.ui.theme.Ink
import app.earmark.earmark_app.ui.theme.Tangerine
import app.earmark.earmark_app.ui.theme.TangerineBright
import app.earmark.earmark_app.util.TimeFormat
import kotlinx.coroutines.launch

private val StudioDark = Color(0xFF12110F)
private val StudioSurface = Color(0xFF23211D)
private val StudioCream = Color(0xFFF5EFE3)

@Composable
fun RecordingScreen(
    state: RecordingUiState.Active,
    controller: RecordingController,
    library: LibraryRepository,
    onMinimize: () -> Unit,
    onPhoto: () -> Unit = {}
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val photos by controller.photos.collectAsStateWithLifecycle()
    var viewingPhoto by remember { mutableStateOf<PhotoAttachment?>(null) }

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

    BackHandler {
        onMinimize()
    }

    val pulse by rememberInfiniteTransition(label = "rec").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recPulse"
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = StudioDark,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .alpha(if (state.paused) 0.35f else pulse)
                            .background(TangerineBright, CircleShape)
                    )
                    Text(
                        if (state.paused) "PAUSED" else "REC",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioCream.copy(alpha = 0.86f),
                        letterSpacing = 1.4.sp
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "Earmark",
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = app.earmark.earmark_app.ui.theme.Newsreader),
                    color = StudioCream.copy(alpha = 0.7f)
                )
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onMinimize) {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Minimize recording",
                        tint = StudioCream.copy(alpha = 0.8f)
                    )
                }
            }

            Spacer(Modifier.weight(0.55f))
            Text(
                text = TimeFormat.duration(state.elapsedMs),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 68.sp,
                    lineHeight = 70.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                ),
                color = StudioCream,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (state.paused) "Paused — the clock is waiting"
                else "Listening on this device",
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = StudioCream.copy(alpha = 0.56f),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))

            LiveWaveform(
                amplitudes = state.amplitudes,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .alpha(if (state.paused) 0.25f else 1f),
                color = StudioCream.copy(alpha = 0.9f),
                accent = TangerineBright
            )
            Spacer(Modifier.height(20.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StudioSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        state.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioCream,
                        maxLines = 1
                    )
                    Text(
                        buildString {
                            if (state.earmarks.isEmpty() && state.photoCount == 0) {
                                append("Tap Earmark or Photo to capture a moment.")
                            } else {
                                if (state.earmarks.isNotEmpty()) {
                                    append("${state.earmarks.size} earmark${if (state.earmarks.size == 1) "" else "s"}")
                                    append(" · ")
                                    append(state.earmarks.takeLast(3).joinToString("  ") { TimeFormat.timestamp(it) })
                                }
                                if (state.photoCount > 0) {
                                    if (state.earmarks.isNotEmpty()) append("  ·  ")
                                    append("${state.photoCount} photo${if (state.photoCount == 1) "" else "s"}")
                                }
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioCream.copy(alpha = 0.6f)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            if (photos.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp)
                ) {
                    items(photos, key = { it.id }) { photo ->
                        val file = library.photoFile(state.folderName, photo.fileName)
                        Surface(
                            onClick = { viewingPhoto = photo },
                            shape = RoundedCornerShape(14.dp),
                            color = StudioSurface,
                            modifier = Modifier.width(92.dp).height(92.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                PhotoImage(
                                    file = file,
                                    contentDescription = "Captured photo at ${TimeFormat.timestamp(photo.offsetMs)}",
                                    modifier = Modifier.fillMaxSize(),
                                    maxDimension = 320,
                                    contentScale = ContentScale.Crop
                                )
                                Text(
                                    TimeFormat.timestamp(photo.offsetMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(6.dp)
                                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Text(
                "Draft transcript is off while recording. Transcription runs after you stop.",
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = StudioCream.copy(alpha = 0.42f),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.weight(0.65f))

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RecorderControl(
                    icon = Icons.Rounded.PhotoCamera,
                    label = "Photo",
                    size = 62.dp,
                    container = StudioSurface,
                    content = StudioCream,
                    onClick = onPhoto
                )
                RecorderControl(
                    icon = Icons.Rounded.Bookmark,
                    label = "Earmark",
                    size = 62.dp,
                    container = StudioSurface,
                    content = StudioCream,
                    onClick = { controller.addEarmark() }
                )
                RecorderControl(
                    icon = Icons.Rounded.Stop,
                    label = "Stop",
                    size = 82.dp,
                    container = Tangerine,
                    content = Color.White,
                    onClick = { controller.stop() }
                )
                RecorderControl(
                    icon = if (state.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    label = if (state.paused) "Resume" else "Pause",
                    size = 62.dp,
                    container = StudioSurface,
                    content = StudioCream,
                    onClick = { controller.togglePause() }
                )
            }
        }
    }

    viewingPhoto?.let { photo ->
        Dialog(
            onDismissRequest = { viewingPhoto = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { viewingPhoto = null }
            ) {
                PhotoImage(
                    file = library.photoFile(state.folderName, photo.fileName),
                    contentDescription = "Captured photo at ${TimeFormat.timestamp(photo.offsetMs)}",
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    maxDimension = 1800,
                    contentScale = ContentScale.Fit
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Photo at ${TimeFormat.timestamp(photo.offsetMs)}" +
                            if (photo.duringPause) " · paused" else "",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    IconButton(onClick = { viewingPhoto = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close photo", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecorderControl(
    icon: ImageVector,
    label: String,
    size: androidx.compose.ui.unit.Dp,
    container: Color,
    content: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = container,
            modifier = Modifier.size(size)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = content,
                    modifier = Modifier.size(size * 0.4f)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = StudioCream.copy(alpha = 0.7f)
        )
    }
}

@Composable
fun RecordingFinishingScreen(state: RecordingUiState.Finishing) {
    Surface(modifier = Modifier.fillMaxSize(), color = StudioDark) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(color = TangerineBright, strokeWidth = 3.dp)
            Spacer(Modifier.height(24.dp))
            Text(
                "Saving recording",
                style = MaterialTheme.typography.headlineMedium,
                color = StudioCream
            )
            Text(
                "Finalising the audio file and writing it to the library on this device.",
                style = MaterialTheme.typography.bodyMedium,
                color = StudioCream.copy(alpha = 0.6f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

@Composable
fun RecordingFailureScreen(
    state: RecordingUiState.Failure,
    controller: RecordingController
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(52.dp)
            )
            Spacer(Modifier.height(18.dp))
            Text(
                "Recording stopped",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                state.message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp)
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { controller.reset() },
                shape = MaterialTheme.shapes.extraLarge
            ) {
                Text("Back to library")
            }
        }
    }
}
