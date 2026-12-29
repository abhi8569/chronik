package app.earmark.earmark_app

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.os.Build
import app.earmark.earmark_app.data.AiService
import app.earmark.earmark_app.data.DaybookRepository
import app.earmark.earmark_app.data.BundleExporter
import app.earmark.earmark_app.data.LibraryRepository
import app.earmark.earmark_app.data.NextcloudRepository
import app.earmark.earmark_app.data.PreferencesRepository
import app.earmark.earmark_app.data.ProviderRepository
import app.earmark.earmark_app.data.RecipeRepository
import app.earmark.earmark_app.data.RecordingController
import app.earmark.earmark_app.data.SecretStore
import app.earmark.earmark_app.data.TranscriptionManager

class EarmarkApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        applyAppNightMode(this, container.preferences.themeMode.value)
    }
}

/** Keep system splash/resources aligned with the in-app System / White / Dark choice. */
fun applyAppNightMode(context: Context, mode: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val manager = context.getSystemService(UiModeManager::class.java) ?: return
    val nightMode = when (mode) {
        "white" -> UiModeManager.MODE_NIGHT_NO
        "dark" -> UiModeManager.MODE_NIGHT_YES
        else -> UiModeManager.MODE_NIGHT_AUTO
    }
    runCatching { manager.setApplicationNightMode(nightMode) }
}

class AppContainer(context: android.content.Context) {
    val secrets = SecretStore(context)
    val library = LibraryRepository(context)
    val providers = ProviderRepository(context, secrets)
    val preferences = PreferencesRepository(context)
    val recipes = RecipeRepository(context)
    val daybook = DaybookRepository(context)
    val recordingController = RecordingController(context, library)
    val aiService = AiService(context, providers, secrets)
    val transcriptions = TranscriptionManager(library, providers, aiService, preferences)
    val exporter = BundleExporter(context, library)
    val nextcloud = NextcloudRepository(context, secrets, exporter, library)
}
