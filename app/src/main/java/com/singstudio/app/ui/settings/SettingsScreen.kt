package com.singstudio.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.singstudio.app.domain.model.ThemeMode
import java.util.Locale

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    var apiKeyDraft by remember(settings.youtubeApiKey) { mutableStateOf(settings.youtubeApiKey) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineLarge)
        }

        // Theme Selector
        item {
            SettingsCard(title = "Appearance") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
            }
        }

        // Feedback Protection & Audio Processing
        item {
            SettingsCard(title = "Audio & Feedback Protection") {
                ToggleRow(
                    title = "Feedback Protection",
                    subtitle = "Detects sustained high-energy howling and attenuates/auto-mutes mic.",
                    checked = settings.feedbackProtectionEnabled,
                    onCheckedChange = viewModel::setFeedbackProtection
                )
                Text(
                    text = String.format(Locale.US, "Feedback Threshold: %.1f dBFS", settings.feedbackThresholdDbFs),
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = settings.feedbackThresholdDbFs,
                    onValueChange = viewModel::setFeedbackThreshold,
                    valueRange = -20f..-1f
                )
                ToggleRow(
                    title = "Acoustic Echo Cancellation (AEC)",
                    subtitle = if (state.effectSupport.aecSupported)
                        "Supported on this device. Helps reduce speaker bleed (not guaranteed complete removal)."
                    else
                        "Not reported as available on this device.",
                    checked = settings.aecEnabled,
                    onCheckedChange = viewModel::setAec
                )
                ToggleRow(
                    title = "Noise Suppression (NS)",
                    subtitle = if (state.effectSupport.nsSupported)
                        "Supported on this device."
                    else
                        "Not reported as available on this device.",
                    checked = settings.noiseSuppressionEnabled,
                    onCheckedChange = viewModel::setNs
                )
                ToggleRow(
                    title = "Automatic Gain Control (AGC)",
                    subtitle = if (state.effectSupport.agcSupported)
                        "Optional. Keep OFF for more natural singing dynamics."
                    else
                        "Not reported as available on this device.",
                    checked = settings.agcEnabled,
                    onCheckedChange = viewModel::setAgc
                )
                ToggleRow(
                    title = "Voice Monitoring (Default OFF)",
                    subtitle = "Never enable with a Bluetooth speaker to avoid screeching feedback loops.",
                    checked = settings.voiceMonitoringEnabled,
                    onCheckedChange = viewModel::setVoiceMonitoring
                )
            }
        }

        // Bluetooth Routing Status & Limitations
        item {
            SettingsCard(title = "Bluetooth Speaker & Mic Routing") {
                Text(
                    text = "Output: ${state.audioRoute.outputDeviceName} (${state.audioRoute.outputTypeLabel})",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Input: ${state.audioRoute.inputDeviceName}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = state.audioRoute.bluetoothLimitationNote.ifBlank {
                        "Bluetooth speaker output and phone built-in mic run independently. Some Android OEMs may vary in A2DP latency and hardware AEC effectiveness."
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Optional YouTube Data API v3 Search Key
        item {
            SettingsCard(title = "YouTube Integration (Terms-Compliant)") {
                Text(
                    text = "Playback always uses the official YouTube IFrame Player API. Provide your own YouTube Data API v3 key only if you want in-app keyword search.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = apiKeyDraft,
                    onValueChange = {
                        apiKeyDraft = it
                        viewModel.setYoutubeApiKey(it)
                    },
                    label = { Text("Optional YouTube Data API v3 Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
