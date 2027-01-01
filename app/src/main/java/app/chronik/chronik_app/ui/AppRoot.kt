package app.chronik.chronik_app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import app.chronik.chronik_app.ChronikApp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.chronik.chronik_app.data.RecordingUiState
import app.chronik.chronik_app.ui.MainScreen
import app.chronik.chronik_app.ui.detail.DetailScreen
import app.chronik.chronik_app.ui.onboarding.OnboardingScreen
import app.chronik.chronik_app.ui.recording.CameraCaptureScreen
import app.chronik.chronik_app.ui.recording.RecordingFailureScreen
import app.chronik.chronik_app.ui.recording.RecordingFinishingScreen
import app.chronik.chronik_app.ui.recording.RecordingScreen
import app.chronik.chronik_app.ui.settings.NextcloudScreen
import app.chronik.chronik_app.ui.settings.ProviderEditScreen
import app.chronik.chronik_app.util.TimeFormat
import kotlinx.coroutines.launch

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = (context.applicationContext as ChronikApp).container
    val onboardingDone by container.preferences.onboardingDone.collectAsStateWithLifecycle()
    val recordingState by container.recordingController.state.collectAsStateWithLifecycle()
    var showCamera by rememberSaveable { mutableStateOf(false) }
    var recordingExpanded by rememberSaveable { mutableStateOf(true) }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showCamera = true
        } else {
            Toast.makeText(context, "Camera permission is needed to take photos.", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(recordingState) {
        if (recordingState !is RecordingUiState.Active) showCamera = false
    }

    if (!onboardingDone) {
        OnboardingScreen(
            preferences = container.preferences,
            onFinished = {}
        )
        return
    }

    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val activeRecording = recordingState as? RecordingUiState.Active

    LaunchedEffect(activeRecording != null) {
        if (activeRecording != null) recordingExpanded = true
    }

    if (activeRecording == null) {
        when (val state = recordingState) {
            is RecordingUiState.Finishing -> {
                RecordingFinishingScreen(state = state)
                return
            }

            is RecordingUiState.Failure -> {
                RecordingFailureScreen(state = state, controller = container.recordingController)
                return
            }

            is RecordingUiState.Saved -> {
                LaunchedEffect(state.recordingId) {
                    navController.navigate("recording/${state.recordingId}") {
                        launchSingleTop = true
                    }
                    container.recordingController.reset()
                }
                Box(modifier = Modifier.fillMaxSize())
                return
            }

            RecordingUiState.Idle, is RecordingUiState.Active -> Unit
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    NavHost(
        navController = navController,
        startDestination = "main",
        enterTransition = {
            fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 10 }
        },
        exitTransition = {
            fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { -it / 20 }
        },
        popEnterTransition = {
            fadeIn(tween(150))
        },
        popExitTransition = {
            fadeOut(tween(110))
        }
    ) {
        composable("main") {
            MainScreen(
                container = container,
                onOpenRecording = { id -> navController.navigate("recording/$id") },
                onAddProvider = { capability, backend ->
                    navController.navigate("provider/$capability/new/$backend")
                },
                onEditProvider = { capability, id ->
                    navController.navigate("provider/$capability/$id")
                },
                onActivateProvider = { capability, id ->
                    scope.launch { container.providers.setActive(capability, id) }
                },
                onOpenNextcloud = { navController.navigate("nextcloud") },
                onOpenGoogleDrive = { navController.navigate("googledrive") },
                recordingActive = activeRecording != null
            )
        }
        composable(
            route = "recording/{id}",
            arguments = listOf(navArgument("id") { type = NavType.StringType })
        ) { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            DetailScreen(
                container = container,
                recordingId = id,
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            route = "provider/{capability}/new/{backend}",
            arguments = listOf(
                navArgument("capability") { type = NavType.StringType },
                navArgument("backend") { type = NavType.StringType }
            )
        ) { entry ->
            ProviderEditScreen(
                container = container,
                capability = entry.arguments?.getString("capability") ?: "chat",
                providerId = null,
                initialBackend = entry.arguments?.getString("backend"),
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }
        composable(
            route = "provider/{capability}/{id}",
            arguments = listOf(
                navArgument("capability") { type = NavType.StringType },
                navArgument("id") { type = NavType.StringType }
            )
        ) { entry ->
            ProviderEditScreen(
                container = container,
                capability = entry.arguments?.getString("capability") ?: "chat",
                providerId = entry.arguments?.getString("id"),
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }
        composable("nextcloud") {
            val config by container.nextcloud.config.collectAsStateWithLifecycle()
            val recordings by container.library.recordings.collectAsStateWithLifecycle()
            NextcloudScreen(
                container = container,
                config = config,
                recordings = recordings,
                onBack = { navController.popBackStack() }
            )
        }
        composable("googledrive") {
            val config by container.googleDrive.config.collectAsStateWithLifecycle()
            val recordings by container.library.recordings.collectAsStateWithLifecycle()
            app.chronik.chronik_app.ui.settings.GoogleDriveScreen(
                container = container,
                config = config,
                recordings = recordings,
                onBack = { navController.popBackStack() }
            )
        }
    }

    if (activeRecording != null) {
        if (recordingExpanded) {
            if (showCamera) {
                CameraCaptureScreen(
                    state = activeRecording,
                    controller = container.recordingController,
                    library = container.library,
                    onDone = { showCamera = false }
                )
            } else {
                RecordingScreen(
                    state = activeRecording,
                    controller = container.recordingController,
                    library = container.library,
                    onMinimize = { recordingExpanded = false },
                    onPhoto = {
                        if (ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            showCamera = true
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }
                )
            }
        } else {
            MiniRecordingBar(
                state = activeRecording,
                onOpen = { recordingExpanded = true }
            )
        }
    }
    }
}

@Composable
private fun BoxScope.MiniRecordingBar(
    state: RecordingUiState.Active,
    onOpen: () -> Unit
) {
    Surface(
        onClick = onOpen,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, bottom = 84.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .background(
                        if (state.paused) Color(0xFFB0A99A) else Color(0xFFE85D2A),
                        CircleShape
                    )
            )
            Icon(
                Icons.Rounded.Mic,
                contentDescription = null,
                modifier = Modifier.size(17.dp)
            )
            Text(
                if (state.paused) "Paused · ${TimeFormat.duration(state.elapsedMs)}"
                else "Recording · ${TimeFormat.duration(state.elapsedMs)}",
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                "Open",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.inversePrimary
            )
        }
    }
}
