package app.chronik.chronik_app.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chronik.chronik_app.AppContainer
import kotlinx.coroutines.launch

private enum class MainTab(
    val label: String,
    val icon: ImageVector
) {
    Home("Home", Icons.Rounded.Home),
    Tasks("Tasks", Icons.Rounded.CheckCircle),
    Recipes("Recipes", Icons.Rounded.AutoStories),
    Settings("Settings", Icons.Rounded.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    container: AppContainer,
    onOpenRecording: (String) -> Unit,
    onAddProvider: (String, String) -> Unit,
    onEditProvider: (String, String) -> Unit,
    onActivateProvider: (String, String) -> Unit,
    onOpenNextcloud: () -> Unit,
    onOpenGoogleDrive: () -> Unit,
    recordingActive: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var lastBackAt by remember { mutableLongStateOf(0L) }
    var defaultRecipeId by remember { mutableStateOf(container.preferences.lastRecipeId) }

    val recordings by container.library.recordings.collectAsStateWithLifecycle()
    val providers by container.providers.providers.collectAsStateWithLifecycle()
    val providerSelection by container.providers.selection.collectAsStateWithLifecycle()
    val nextcloud by container.nextcloud.config.collectAsStateWithLifecycle()
    val googleDrive by container.googleDrive.config.collectAsStateWithLifecycle()
    val autoTranscribe by container.preferences.autoTranscribe.collectAsStateWithLifecycle()
    val autoTitle by container.preferences.autoTitle.collectAsStateWithLifecycle()
    val autoDayRecap by container.preferences.autoDayRecap.collectAsStateWithLifecycle()
    val autoWeekRecap by container.preferences.autoWeekRecap.collectAsStateWithLifecycle()
    val recordingQuality by container.preferences.recordingQuality.collectAsStateWithLifecycle()
    val themeMode by container.preferences.themeMode.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val audioGranted = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        if (audioGranted) {
            container.recordingController.start()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission is needed to record.")
            }
        }
    }

    fun startRecording() {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) != PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isEmpty()) {
            container.recordingController.start()
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }
    BackHandler(enabled = selectedTab == 0) {
        val now = System.currentTimeMillis()
        if (now - lastBackAt < 2000L) {
            (context as? Activity)?.finish()
        } else {
            lastBackAt = now
            Toast.makeText(context, "Press back again to exit Chronik", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (selectedTab == MainTab.Home.ordinal && !recordingActive) {
                ExtendedFloatingActionButton(
                    onClick = { startRecording() },
                    shape = RoundedCornerShape(28.dp),
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                    icon = {
                        Icon(Icons.Rounded.Mic, contentDescription = null)
                    },
                    text = { Text("Record") }
                )
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 0.dp
            ) {
                MainTab.values().forEach { tab ->
                    val selected = selectedTab == tab.ordinal
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = tab.ordinal },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = MaterialTheme.colorScheme.tertiaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 28 })
                        .togetherWith(fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 36 })
                },
                label = "tab-content"
            ) { tabIndex ->
                when (MainTab.values()[tabIndex]) {
                MainTab.Home -> app.chronik.chronik_app.ui.home.HomeScreen(
                    recordings = recordings,
                    nextcloud = nextcloud,
                    container = container,
                    onOpenRecording = onOpenRecording,
                    onRecord = { startRecording() },
                    onAddProvider = { onAddProvider("chat", "openrouter") },
                    onOpenNextcloud = onOpenNextcloud,
                    modifier = Modifier.fillMaxSize()
                )

                MainTab.Tasks -> app.chronik.chronik_app.ui.tasks.TasksScreen(
                    recordings = recordings,
                    onOpenRecording = onOpenRecording,
                    onToggleTask = { recordingId, taskId, done ->
                        scope.launch {
                            container.library.update(recordingId) { recording ->
                                val updatedTasks = recording.tasks.map { task ->
                                    if (task.id == taskId) task.copy(done = done) else task
                                }
                                recording.copy(
                                    tasks = updatedTasks,
                                    summaryVersions = recording.effectiveSummaryVersions().map { version ->
                                        if (version.version == recording.summaryVersion) {
                                            version.copy(tasks = updatedTasks)
                                        } else {
                                            version
                                        }
                                    },
                                    backedUpAt = null
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                MainTab.Recipes -> app.chronik.chronik_app.ui.recipes.RecipesScreen(
                    defaultRecipeId = defaultRecipeId,
                    onUseRecipe = { id ->
                        container.preferences.lastRecipeId = id
                        defaultRecipeId = id
                        scope.launch {
                            snackbarHostState.showSnackbar("Default recipe set to ${app.chronik.chronik_app.data.recipeById(id).name}")
                        }
                    },
                    onCreateRecipe = { recipe ->
                        scope.launch {
                            container.recipes.save(recipe)
                            snackbarHostState.showSnackbar("Saved custom recipe “${recipe.name}”")
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                MainTab.Settings -> app.chronik.chronik_app.ui.settings.SettingsScreen(
                    providers = providers,
                    selection = providerSelection,
                    nextcloud = nextcloud,
                    googleDrive = googleDrive,
                    hasProviderKey = { container.providers.hasApiKey(it) },
                    autoTranscribe = autoTranscribe,
                    autoTitle = autoTitle,
                    autoDayRecap = autoDayRecap,
                    autoWeekRecap = autoWeekRecap,
                    recordingQuality = recordingQuality,
                    themeMode = themeMode,
                    onAutoTranscribe = { container.preferences.setAutoTranscribe(it) },
                    onAutoTitle = { container.preferences.setAutoTitle(it) },
                    onAutoDayRecap = { container.preferences.setAutoDayRecap(it) },
                    onAutoWeekRecap = { container.preferences.setAutoWeekRecap(it) },
                    onRecordingQuality = { container.preferences.setRecordingQuality(it) },
                    onThemeMode = { container.preferences.setThemeMode(it) },
                    onThemeModeChanged = { mode ->
                        app.chronik.chronik_app.applyAppNightMode(context, mode)
                    },
                    onAddProvider = onAddProvider,
                    onEditProvider = onEditProvider,
                    onActivateProvider = onActivateProvider,
                    onOpenNextcloud = onOpenNextcloud,
                    onOpenGoogleDrive = onOpenGoogleDrive,
                    modifier = Modifier.fillMaxSize()
                )
                }
            }
        }
    }
}
