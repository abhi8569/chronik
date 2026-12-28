package app.earmark.earmark_app.ui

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
import app.earmark.earmark_app.EarmarkApp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import app.earmark.earmark_app.data.RecordingUiState
import app.earmark.earmark_app.ui.MainScreen
import app.earmark.earmark_app.ui.detail.DetailScreen
import app.earmark.earmark_app.ui.onboarding.OnboardingScreen
import app.earmark.earmark_app.ui.recording.CameraCaptureScreen
import app.earmark.earmark_app.ui.recording.RecordingFailureScreen
import app.earmark.earmark_app.ui.recording.RecordingFinishingScreen
import app.earmark.earmark_app.ui.recording.RecordingScreen
import app.earmark.earmark_app.ui.settings.NextcloudScreen
import app.earmark.earmark_app.ui.settings.ProviderEditScreen

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = (context.applicationContext as EarmarkApp).container
    val onboardingDone by container.preferences.onboardingDone.collectAsStateWithLifecycle()
    val recordingState by container.recordingController.state.collectAsStateWithLifecycle()
    var showCamera by rememberSaveable { mutableStateOf(false) }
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

    when (val state = recordingState) {
        is RecordingUiState.Active -> {
            if (showCamera) {
                CameraCaptureScreen(
                    state = state,
                    controller = container.recordingController,
                    library = container.library,
                    onDone = { showCamera = false }
                )
            } else {
                RecordingScreen(
                    state = state,
                    controller = container.recordingController,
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
            return
        }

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

        RecordingUiState.Idle -> Unit
    }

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
                onAddProvider = { navController.navigate("provider/new") },
                onEditProvider = { id -> navController.navigate("provider/$id") },
                onOpenNextcloud = { navController.navigate("nextcloud") }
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
        composable("provider/new") {
            ProviderEditScreen(
                container = container,
                providerId = null,
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }
        composable(
            route = "provider/{id}",
            arguments = listOf(navArgument("id") { type = NavType.StringType })
        ) { entry ->
            ProviderEditScreen(
                container = container,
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
    }
}
