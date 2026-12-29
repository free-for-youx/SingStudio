package com.singstudio.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.singstudio.app.audio.AudioEffectSupport
import com.singstudio.app.audio.AudioRoutingManager
import com.singstudio.app.domain.model.AudioRouteStatus
import com.singstudio.app.domain.model.StudioSettings
import com.singstudio.app.domain.model.ThemeMode
import com.singstudio.app.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val settings: StudioSettings = StudioSettings(),
    val audioRoute: AudioRouteStatus = AudioRouteStatus(),
    val effectSupport: AudioEffectSupport = AudioEffectSupport()
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    audioRoutingManager: AudioRoutingManager
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        audioRoutingManager.routeStatus
    ) { settings, route ->
        SettingsUiState(
            settings = settings,
            audioRoute = route,
            effectSupport = AudioEffectSupport()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsRepository.updateThemeMode(mode) }
    fun setAec(enabled: Boolean) = viewModelScope.launch { settingsRepository.updateAecEnabled(enabled) }
    fun setNs(enabled: Boolean) = viewModelScope.launch { settingsRepository.updateNoiseSuppressionEnabled(enabled) }
    fun setAgc(enabled: Boolean) = viewModelScope.launch { settingsRepository.updateAgcEnabled(enabled) }
    fun setVoiceMonitoring(enabled: Boolean) = viewModelScope.launch { settingsRepository.updateVoiceMonitoring(enabled) }
    fun setFeedbackProtection(enabled: Boolean) = viewModelScope.launch { settingsRepository.updateFeedbackProtectionEnabled(enabled) }
    fun setFeedbackThreshold(db: Float) = viewModelScope.launch { settingsRepository.updateFeedbackThresholdDbFs(db) }
    fun setDefaultMicGain(gain: Float) = viewModelScope.launch { settingsRepository.updateDefaultMicGain(gain) }
    fun setLyricsFontSize(size: Float) = viewModelScope.launch { settingsRepository.updateLyricsFontSizeSp(size) }
    fun setYoutubeApiKey(key: String) = viewModelScope.launch { settingsRepository.updateYoutubeApiKey(key) }
}
