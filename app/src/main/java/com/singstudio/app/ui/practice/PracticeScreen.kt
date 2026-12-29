package com.singstudio.app.ui.practice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.PlayerView
import com.singstudio.app.core.theme.StudioRecordRed
import com.singstudio.app.core.theme.StudioSecondary
import com.singstudio.app.core.util.LrcParser
import com.singstudio.app.core.util.TimeFormatter
import com.singstudio.app.domain.model.MediaType
import com.singstudio.app.ui.components.AudioRouteBadge
import com.singstudio.app.ui.components.FeedbackAlertBanner
import com.singstudio.app.ui.components.WaveformVisualizer
import com.singstudio.app.ui.components.YouTubeIFramePlayer
import com.singstudio.app.ui.components.YouTubePlayerHandle
import java.util.Locale

@Composable
fun PracticeScreen(
    mediaId: Long?,
    viewModel: PracticeViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ytHandle = remember { YouTubePlayerHandle() }
    var quickYtUrl by remember { mutableStateOf("") }

    LaunchedEffect(mediaId) {
        if (mediaId != null && mediaId > 0L) {
            viewModel.loadMediaById(mediaId)
        }
    }

    var pendingMonitorPermission by remember { mutableStateOf(false) }

    val recordPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingMonitorPermission) {
                pendingMonitorPermission = false
                viewModel.setVoiceMonitoring(true)
            } else {
                viewModel.startRecording()
            }
        } else {
            pendingMonitorPermission = false
        }
    }

    val lyricsPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.loadLyricsFromUri(uri)
        }
    }

    val isYouTube = state.activeMedia?.type == MediaType.YOUTUBE
    val positionMs = if (isYouTube) state.ytPositionMs else state.localPlayback.currentPositionMs
    val durationMs = if (isYouTube) state.ytDurationMs else state.localPlayback.durationMs
    val isPlaying = if (isYouTube) state.ytIsPlaying else state.localPlayback.isPlaying

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Bluetooth Route Badge
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = state.activeMedia?.title ?: "Practice Studio",
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 2
                )
                AudioRouteBadge(status = state.audioRoute)
            }
        }

        // Info Banner
        state.infoMessage?.let { msg ->
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::clearInfoMessage) { Text("OK") }
                    }
                }
            }
        }

        // Feedback Protection Alert Banner
        item {
            FeedbackAlertBanner(alert = state.recorder.feedbackAlert)
        }

        // Live Recorder / Speaker Output Error Banner
        state.recorder.errorMessage?.let { err ->
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StudioRecordRed.copy(alpha = 0.16f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StudioRecordRed.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioRecordRed,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // Player Surface (YouTube IFrame OR Local Media3 Video/Audio)
        item {
            when {
                state.activeMedia == null -> {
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
                            Text(
                                text = "Select a track from Library, or paste a YouTube URL below:",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = quickYtUrl,
                                onValueChange = { quickYtUrl = it },
                                placeholder = { Text("https://youtu.be/...") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    viewModel.loadYouTubeDirectly(quickYtUrl)
                                    quickYtUrl = ""
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Load YouTube Video")
                            }
                        }
                    }
                }
                isYouTube -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        YouTubeIFramePlayer(
                            videoId = state.activeMedia!!.uriOrVideoId,
                            handle = ytHandle,
                            onStateChanged = viewModel::onYouTubeStateChanged,
                            onTimeUpdate = viewModel::onYouTubeProgress,
                            onTitleLoaded = viewModel::onYouTubeTitleLoaded,
                            onError = viewModel::onYouTubeError
                        )
                        state.ytError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioRecordRed
                            )
                        }
                    }
                }
                state.activeMedia?.type == MediaType.LOCAL_VIDEO -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = viewModel.localPlayer.player
                                    useController = false
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        // Playback Transport + Volume + Speed + Loop
        item {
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
                    // Seek Slider
                    Slider(
                        value = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                        onValueChange = { fraction ->
                            val targetMs = (fraction * durationMs).toLong()
                            if (isYouTube) {
                                ytHandle.seekToSeconds(targetMs / 1000.0)
                            } else {
                                viewModel.localPlayer.seekTo(targetMs)
                            }
                        },
                        enabled = durationMs > 0L
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(TimeFormatter.formatMs(positionMs), style = MaterialTheme.typography.labelMedium)
                        Text(TimeFormatter.formatMs(durationMs), style = MaterialTheme.typography.labelMedium)
                    }

                    // Play / Pause & Repeat Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                if (!isYouTube) {
                                    viewModel.localPlayer.setRepeatEnabled(!state.localPlayback.isRepeatEnabled)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Repeat,
                                contentDescription = "Repeat song",
                                tint = if (state.localPlayback.isRepeatEnabled) StudioSecondary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = {
                                if (isYouTube) {
                                    if (isPlaying) ytHandle.pause() else ytHandle.play()
                                } else {
                                    viewModel.localPlayer.togglePlayPause()
                                }
                            },
                            shape = CircleShape,
                            modifier = Modifier.size(56.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play/Pause",
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = String.format(Locale.US, "%.2fx", state.localPlayback.speed),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Music Volume Slider
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.VolumeUp,
                            contentDescription = "Music volume",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Music", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(46.dp))
                        Slider(
                            value = state.localPlayback.volume,
                            onValueChange = { vol ->
                                if (isYouTube) {
                                    ytHandle.setVolume((vol * 100).toInt())
                                }
                                viewModel.localPlayer.setVolume(vol)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Speed Chips
                    if (!isYouTube) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Speed:", style = MaterialTheme.typography.labelMedium)
                            listOf(0.75f, 1.0f, 1.25f).forEach { speed ->
                                FilterChip(
                                    selected = kotlin.math.abs(state.localPlayback.speed - speed) < 0.05f,
                                    onClick = { viewModel.localPlayer.setSpeed(speed) },
                                    label = { Text("${speed}x") }
                                )
                            }
                        }

                        // A-B Loop Controls
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.setLoopPointA(positionMs) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    state.loopSection.startMs?.let { "A: ${TimeFormatter.formatMs(it)}" } ?: "Set A",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            OutlinedButton(
                                onClick = { viewModel.setLoopPointB(positionMs) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    state.loopSection.endMs?.let { "B: ${TimeFormatter.formatMs(it)}" } ?: "Set B",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            FilterChip(
                                selected = state.loopSection.enabled,
                                onClick = viewModel::toggleLoopEnabled,
                                label = { Text("Loop") }
                            )
                            if (state.loopSection.startMs != null || state.loopSection.endMs != null) {
                                TextButton(onClick = viewModel::clearLoop) { Text("Clear") }
                            }
                        }
                    }
                }
            }
        }

        // Vocal Recorder Studio Card
        item {
            val recButtonColor by animateColorAsState(
                targetValue = if (state.recorder.isRecording) StudioRecordRed else MaterialTheme.colorScheme.primary,
                label = "recBtnColor"
            )
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (state.recorder.isRecording) StudioRecordRed.copy(alpha = 0.65f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Vocal Recorder (Phone Mic)", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = TimeFormatter.formatMs(state.recorder.elapsedMs),
                            style = MaterialTheme.typography.titleLarge,
                            color = if (state.recorder.isRecording) StudioRecordRed else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    WaveformVisualizer(
                        amplitudes = state.recorder.waveform,
                        isRecording = state.recorder.isRecording,
                        isFeedbackAlert = state.recorder.feedbackAlert.isFeedbackDetected
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "Input: %.1f dBFS • Gain: %.2fx",
                                state.recorder.feedbackAlert.currentLevelDbFs,
                                state.micSensitivity * state.recorder.feedbackAlert.appliedGainMultiplier
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Out:${if (state.recorder.isMonitorOutputReady) "READY" else "OFF"} • " +
                                "AEC:${if (state.recorder.effectSupport.aecSupported) "ON" else "N/A"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.recorder.isMonitorOutputReady) StudioSecondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Mic Sensitivity Slider
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Mic Gain", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(62.dp))
                        Slider(
                            value = state.micSensitivity,
                            onValueChange = viewModel::setMicSensitivity,
                            valueRange = 0.2f..2.5f,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Record / Stop Button
                    Button(
                        onClick = {
                            if (state.recorder.isRecording) {
                                viewModel.stopAndSaveRecording()
                            } else {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    viewModel.startRecording()
                                } else {
                                    recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = recButtonColor),
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = if (state.recorder.isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (state.recorder.isRecording) "Stop & Save Vocal Take" else "Record Singing",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    // Voice Monitoring (OFF by default! Streams live mic audio via AudioTrack when manually enabled)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.recorder.isMonitoringActive)
                                    "Live Voice Monitoring (ON)"
                                else
                                    "Live Voice Monitoring (OFF by default)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Turn ON to hear your voice live through the speaker/headphones. Auto-mutes on feedback howling.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.settings.voiceMonitoringEnabled,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    val hasPerm = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasPerm) {
                                        viewModel.setVoiceMonitoring(true)
                                    } else {
                                        pendingMonitorPermission = true
                                        recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                } else {
                                    viewModel.setVoiceMonitoring(false)
                                }
                            }
                        )
                    }

                    if (state.settings.voiceMonitoringEnabled) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Monitor Vol", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(74.dp))
                            Slider(
                                value = state.monitorVolume,
                                onValueChange = viewModel::setMonitorVolume,
                                valueRange = 0.0f..1.0f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Synchronized Lyrics Card
        item {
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Lyrics (LRC)", style = MaterialTheme.typography.titleLarge)
                        }
                        OutlinedButton(onClick = { lyricsPickerLauncher.launch(arrayOf("*/*")) }) {
                            Text("Import .LRC")
                        }
                    }

                    if (state.lyrics.isEmpty()) {
                        Text(
                            text = "Import an .lrc file to display synchronized lyrics during practice.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Font Size", style = MaterialTheme.typography.labelMedium)
                            Spacer(modifier = Modifier.width(8.dp))
                            Slider(
                                value = state.settings.lyricsFontSizeSp,
                                onValueChange = viewModel::setLyricsFontSize,
                                valueRange = 14f..32f,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val activeIdx = LrcParser.findActiveIndex(state.lyrics, positionMs)
                        val start = (activeIdx - 2).coerceAtLeast(0)
                        val end = (start + 5).coerceAtMost(state.lyrics.size)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (i in start until end) {
                                val line = state.lyrics[i]
                                val isCurrent = i == activeIdx
                                Text(
                                    text = line.text,
                                    fontSize = if (isCurrent) state.settings.lyricsFontSizeSp.sp else (state.settings.lyricsFontSizeSp - 3f).sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurrent) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
