package com.singstudio.app.data.local.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.singstudio.app.domain.model.StudioSettings
import com.singstudio.app.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StudioPreferencesDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val VOICE_MONITORING = booleanPreferencesKey("voice_monitoring_enabled")
        val AEC_ENABLED = booleanPreferencesKey("aec_enabled")
        val NS_ENABLED = booleanPreferencesKey("noise_suppression_enabled")
        val AGC_ENABLED = booleanPreferencesKey("agc_enabled")
        val DEFAULT_MIC_GAIN = floatPreferencesKey("default_mic_gain")
        val FEEDBACK_PROTECTION = booleanPreferencesKey("feedback_protection_enabled")
        val FEEDBACK_THRESHOLD_DBFS = floatPreferencesKey("feedback_threshold_dbfs")
        val LYRICS_FONT_SIZE = floatPreferencesKey("lyrics_font_size_sp")
        val YOUTUBE_API_KEY = stringPreferencesKey("youtube_api_key")
    }

    val settingsFlow: Flow<StudioSettings> = dataStore.data
        .catch { ex ->
            if (ex is IOException) emit(emptyPreferences()) else throw ex
        }
        .map { prefs ->
            val themeName = prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name
            StudioSettings(
                themeMode = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.DARK),
                voiceMonitoringEnabled = prefs[Keys.VOICE_MONITORING] ?: false, // OFF by default
                aecEnabled = prefs[Keys.AEC_ENABLED] ?: true,
                noiseSuppressionEnabled = prefs[Keys.NS_ENABLED] ?: true,
                agcEnabled = prefs[Keys.AGC_ENABLED] ?: false,
                defaultMicGain = prefs[Keys.DEFAULT_MIC_GAIN] ?: 1.0f,
                feedbackProtectionEnabled = prefs[Keys.FEEDBACK_PROTECTION] ?: true,
                feedbackThresholdDbFs = prefs[Keys.FEEDBACK_THRESHOLD_DBFS] ?: -6.0f,
                lyricsFontSizeSp = prefs[Keys.LYRICS_FONT_SIZE] ?: 20f,
                youtubeApiKey = prefs[Keys.YOUTUBE_API_KEY] ?: ""
            )
        }

    suspend fun updateThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateVoiceMonitoring(enabled: Boolean) {
        dataStore.edit { it[Keys.VOICE_MONITORING] = enabled }
    }

    suspend fun updateAecEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AEC_ENABLED] = enabled }
    }

    suspend fun updateNoiseSuppressionEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NS_ENABLED] = enabled }
    }

    suspend fun updateAgcEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AGC_ENABLED] = enabled }
    }

    suspend fun updateDefaultMicGain(gain: Float) {
        dataStore.edit { it[Keys.DEFAULT_MIC_GAIN] = gain.coerceIn(0.2f, 3.0f) }
    }

    suspend fun updateFeedbackProtectionEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.FEEDBACK_PROTECTION] = enabled }
    }

    suspend fun updateFeedbackThresholdDbFs(thresholdDbFs: Float) {
        dataStore.edit { it[Keys.FEEDBACK_THRESHOLD_DBFS] = thresholdDbFs.coerceIn(-24f, -1f) }
    }

    suspend fun updateLyricsFontSizeSp(sizeSp: Float) {
        dataStore.edit { it[Keys.LYRICS_FONT_SIZE] = sizeSp.coerceIn(14f, 34f) }
    }

    suspend fun updateYoutubeApiKey(apiKey: String) {
        dataStore.edit { it[Keys.YOUTUBE_API_KEY] = apiKey.trim() }
    }
}
