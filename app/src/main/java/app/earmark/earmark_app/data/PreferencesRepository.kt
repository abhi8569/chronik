package app.earmark.earmark_app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PreferencesRepository(context: Context) {
    private val prefs = context.getSharedPreferences("earmark_prefs", Context.MODE_PRIVATE)
    private val _onboardingDone = MutableStateFlow(prefs.getBoolean("onboarding_done", false))
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    private val _autoTranscribe = MutableStateFlow(prefs.getBoolean("auto_transcribe", false))
    val autoTranscribe: StateFlow<Boolean> = _autoTranscribe.asStateFlow()

    private val _themeMode = MutableStateFlow(prefs.getString("theme_mode", "system") ?: "system")
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _recordingQuality = MutableStateFlow(prefs.getString("recording_quality", "standard") ?: "standard")
    val recordingQuality: StateFlow<String> = _recordingQuality.asStateFlow()

    private val _autoTitle = MutableStateFlow(prefs.getBoolean("auto_title", false))
    val autoTitle: StateFlow<Boolean> = _autoTitle.asStateFlow()

    private val _autoDayRecap = MutableStateFlow(prefs.getBoolean("auto_day_recap", false))
    val autoDayRecap: StateFlow<Boolean> = _autoDayRecap.asStateFlow()

    private val _autoWeekRecap = MutableStateFlow(prefs.getBoolean("auto_week_recap", false))
    val autoWeekRecap: StateFlow<Boolean> = _autoWeekRecap.asStateFlow()

    fun setOnboardingDone(done: Boolean) {
        prefs.edit().putBoolean("onboarding_done", done).apply()
        _onboardingDone.value = done
    }

    fun resetOnboarding() {
        setOnboardingDone(false)
    }

    fun setAutoTranscribe(enabled: Boolean) {
        prefs.edit().putBoolean("auto_transcribe", enabled).apply()
        _autoTranscribe.value = enabled
    }

    fun setAutoTitle(enabled: Boolean) {
        prefs.edit().putBoolean("auto_title", enabled).apply()
        _autoTitle.value = enabled
    }

    fun setAutoDayRecap(enabled: Boolean) {
        prefs.edit().putBoolean("auto_day_recap", enabled).apply()
        _autoDayRecap.value = enabled
    }

    fun setAutoWeekRecap(enabled: Boolean) {
        prefs.edit().putBoolean("auto_week_recap", enabled).apply()
        _autoWeekRecap.value = enabled
    }

    fun setThemeMode(mode: String) {
        val clean = mode.takeIf { it in setOf("system", "white", "dark") } ?: "system"
        prefs.edit().putString("theme_mode", clean).apply()
        _themeMode.value = clean
    }

    fun setRecordingQuality(quality: String) {
        val clean = quality.takeIf { it in setOf("low", "standard", "high") } ?: "standard"
        prefs.edit().putString("recording_quality", clean).apply()
        _recordingQuality.value = clean
    }

    /** Remember that the next detail visit for this recording should transcribe automatically. */
    fun queueAutoTranscribe(recordingId: String) {
        prefs.edit().putString("auto_transcribe_id", recordingId).apply()
    }

    /** True once, for the recording that was queued after a fresh recording finished. */
    fun consumeAutoTranscribe(recordingId: String): Boolean {
        val pending = prefs.getString("auto_transcribe_id", null)
        if (pending != recordingId) return false
        prefs.edit().remove("auto_transcribe_id").apply()
        return true
    }

    var lastRecipeId: String
        get() = prefs.getString("last_recipe", "meeting") ?: "meeting"
        set(value) = prefs.edit().putString("last_recipe", value).apply()
}
