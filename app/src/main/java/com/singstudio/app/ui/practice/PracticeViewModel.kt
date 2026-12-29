package com.singstudio.app.ui.practice

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.singstudio.app.audio.AudioRoutingManager
import com.singstudio.app.audio.LocalMediaPlayerController
import com.singstudio.app.audio.LocalPlaybackState
import com.singstudio.app.audio.RecorderUiState
import com.singstudio.app.audio.VocalRecorderEngine
import com.singstudio.app.core.util.LrcParser
import com.singstudio.app.core.util.YouTubeUrlParser
import com.singstudio.app.domain.model.AudioRouteStatus
import com.singstudio.app.domain.model.LyricLine
import com.singstudio.app.domain.model.MediaItem
import com.singstudio.app.domain.model.MediaType
import com.singstudio.app.domain.model.PracticeLoopSection
import com.singstudio.app.domain.model.RecordingTake
import com.singstudio.app.domain.model.StudioSettings
import com.singstudio.app.domain.repository.MediaRepository
import com.singstudio.app.domain.repository.RecordingRepository
import com.singstudio.app.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PracticeUiState(
    val activeMedia: MediaItem? = null,
    val localPlayback: LocalPlaybackState = LocalPlaybackState(),
    val ytIsPlaying: Boolean = false,
    val ytPositionMs: Long = 0L,
    val ytDurationMs: Long = 0L,
    val ytError: String? = null,
    val recorder: RecorderUiState = RecorderUiState(),
    val audioRoute: AudioRouteStatus = AudioRouteStatus(),
    val settings: StudioSettings = StudioSettings(),
    val micSensitivity: Float = 1.2f,
    val monitorVolume: Float = 0.65f,
    val loopSection: PracticeLoopSection = PracticeLoopSection(),
    val lyrics: List<LyricLine> = emptyList(),
    val infoMessage: String? = null
)

@HiltViewModel
class PracticeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaRepository: MediaRepository,
    private val recordingRepository: RecordingRepository,
    private val settingsRepository: SettingsRepository,
    val localPlayer: LocalMediaPlayerController,
    private val vocalRecorder: VocalRecorderEngine,
    audioRoutingManager: AudioRoutingManager
) : ViewModel() {

    private val activeMediaFlow = MutableStateFlow<MediaItem?>(null)
    private val ytStateFlow = MutableStateFlow(Triple(false, 0L, 0L))
    private val ytErrorFlow = MutableStateFlow<String?>(null)
    private val micSensitivityFlow = MutableStateFlow(1.2f)
    private val monitorVolumeFlow = MutableStateFlow(0.65f)
    private val loopSectionFlow = MutableStateFlow(PracticeLoopSection())
    private val lyricsFlow = MutableStateFlow<List<LyricLine>>(emptyList())
    private val infoMsgFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<PracticeUiState> = combine(
        activeMediaFlow,
        localPlayer.state,
        ytStateFlow,
        ytErrorFlow,
        vocalRecorder.state,
        audioRoutingManager.routeStatus,
        settingsRepository.settingsFlow,
        micSensitivityFlow,
        monitorVolumeFlow,
        loopSectionFlow,
        lyricsFlow,
        infoMsgFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val media = values[0] as MediaItem?
        val localState = values[1] as LocalPlaybackState
        @Suppress("UNCHECKED_CAST")
        val yt = values[2] as Triple<Boolean, Long, Long>
        val ytErr = values[3] as String?
        val recState = values[4] as RecorderUiState
        val route = values[5] as AudioRouteStatus
        val settings = values[6] as StudioSettings
        val micGain = values[7] as Float
        val monVol = values[8] as Float
        val loop = values[9] as PracticeLoopSection
        @Suppress("UNCHECKED_CAST")
        val lyrics = values[10] as List<LyricLine>
        val msg = values[11] as String?

        PracticeUiState(
            activeMedia = media,
            localPlayback = localState,
            ytIsPlaying = yt.first,
            ytPositionMs = yt.second,
            ytDurationMs = yt.third,
            ytError = ytErr,
            recorder = recState,
            audioRoute = route,
            settings = settings,
            micSensitivity = micGain,
            monitorVolume = monVol,
            loopSection = loop,
            lyrics = lyrics,
            infoMessage = msg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PracticeUiState()
    )

    init {
        viewModelScope.launch {
            val s = settingsRepository.settingsFlow.first()
            micSensitivityFlow.value = s.defaultMicGain
            vocalRecorder.updateLiveControls(
                micGain = s.defaultMicGain,
                feedbackEnabled = s.feedbackProtectionEnabled,
                feedbackThresholdDbFs = s.feedbackThresholdDbFs
            )
            vocalRecorder.setVoiceMonitoring(s.voiceMonitoringEnabled, monitorVolumeFlow.value)
        }
    }

    fun loadMediaById(mediaId: Long?) {
        if (mediaId == null || mediaId <= 0L) return
        viewModelScope.launch {
            val item = mediaRepository.getMediaById(mediaId) ?: return@launch
            activeMediaFlow.value = item
            ytErrorFlow.value = null
            mediaRepository.markRecentlyPlayed(item.id)
            if (item.type != MediaType.YOUTUBE) {
                localPlayer.loadUri(item.uriOrVideoId, autoPlay = false)
            } else {
                localPlayer.stopAndClear()
            }
            if (!item.lyricsPath.isNullOrBlank()) {
                loadLyricsFromUri(Uri.parse(item.lyricsPath))
            }
        }
    }

    fun loadYouTubeDirectly(urlOrId: String) {
        val videoId = YouTubeUrlParser.extractVideoId(urlOrId)
        if (videoId == null) {
            infoMsgFlow.value = "Invalid YouTube URL or video ID."
            return
        }
        viewModelScope.launch {
            val id = mediaRepository.upsertMedia(
                MediaItem(
                    title = "YouTube Track ($videoId)",
                    artist = "YouTube Embed",
                    type = MediaType.YOUTUBE,
                    uriOrVideoId = videoId,
                    thumbnailUrl = YouTubeUrlParser.thumbnailUrl(videoId),
                    lastPlayedAt = System.currentTimeMillis()
                )
            )
            loadMediaById(id)
        }
    }

    fun onYouTubeStateChanged(isPlaying: Boolean) {
        ytStateFlow.value = ytStateFlow.value.copy(first = isPlaying)
    }

    fun onYouTubeProgress(positionMs: Long, durationMs: Long) {
        ytStateFlow.value = ytStateFlow.value.copy(second = positionMs, third = durationMs)
    }

    fun onYouTubeTitleLoaded(title: String) {
        val current = activeMediaFlow.value ?: return
        if (current.type == MediaType.YOUTUBE && current.title.startsWith("YouTube Track (")) {
            val updated = current.copy(title = title)
            activeMediaFlow.value = updated
            viewModelScope.launch {
                mediaRepository.upsertMedia(updated)
            }
        }
    }

    fun onYouTubeError(message: String) {
        ytErrorFlow.value = message
    }

    fun setMicSensitivity(gain: Float) {
        val clamped = gain.coerceIn(0.2f, 3.0f)
        micSensitivityFlow.value = clamped
        val settings = uiState.value.settings
        vocalRecorder.updateLiveControls(
            micGain = clamped,
            feedbackEnabled = settings.feedbackProtectionEnabled,
            feedbackThresholdDbFs = settings.feedbackThresholdDbFs
        )
    }

    fun setLyricsFontSize(sizeSp: Float) {
        viewModelScope.launch {
            settingsRepository.updateLyricsFontSizeSp(sizeSp)
        }
    }

    fun setVoiceMonitoring(enabled: Boolean) {
        viewModelScope.launch {
            val s = uiState.value.settings
            if (enabled) {
                if (uiState.value.audioRoute.isBluetoothOutputConnected) {
                    infoMsgFlow.value = "Live Voice Monitoring ON. Lower speaker volume if you hear echo or howling."
                }
                vocalRecorder.setVoiceMonitoring(true, monitorVolumeFlow.value)
                if (!uiState.value.recorder.isRecording) {
                    vocalRecorder.startMonitoringOnly(
                        aecEnabled = s.aecEnabled,
                        nsEnabled = s.noiseSuppressionEnabled,
                        agcEnabled = s.agcEnabled
                    ).onFailure { err ->
                        infoMsgFlow.value = err.message ?: "Unable to start live voice monitoring."
                    }
                }
            } else {
                vocalRecorder.stopMonitoringOnly()
            }
            settingsRepository.updateVoiceMonitoring(enabled)
        }
    }

    fun setMonitorVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        monitorVolumeFlow.value = clamped
        vocalRecorder.setMonitorVolume(clamped)
    }

    fun setLoopPointA(positionMs: Long) {
        val updated = loopSectionFlow.value.copy(startMs = positionMs)
        loopSectionFlow.value = updated
        localPlayer.setLoopSection(updated.startMs, updated.endMs, updated.enabled)
    }

    fun setLoopPointB(positionMs: Long) {
        val start = loopSectionFlow.value.startMs ?: 0L
        if (positionMs <= start) {
            infoMsgFlow.value = "Loop point B must be after point A."
            return
        }
        val updated = loopSectionFlow.value.copy(endMs = positionMs, enabled = true)
        loopSectionFlow.value = updated
        localPlayer.setLoopSection(updated.startMs, updated.endMs, true)
    }

    fun toggleLoopEnabled() {
        val current = loopSectionFlow.value
        val next = current.copy(enabled = !current.enabled)
        loopSectionFlow.value = next
        localPlayer.setLoopSection(next.startMs, next.endMs, next.enabled)
    }

    fun clearLoop() {
        loopSectionFlow.value = PracticeLoopSection()
        localPlayer.setLoopSection(null, null, false)
    }

    fun loadLyricsFromUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Could not open lyrics file.")
            }.onSuccess { text ->
                val parsed = LrcParser.parse(text)
                lyricsFlow.value = parsed
                activeMediaFlow.value?.let { media ->
                    mediaRepository.updateLyricsPath(media.id, uri.toString())
                }
                infoMsgFlow.value = if (parsed.isNotEmpty()) {
                    "Loaded ${parsed.size} synchronized lyric lines."
                } else {
                    "No [mm:ss] timestamps found in LRC file."
                }
            }.onFailure { err ->
                infoMsgFlow.value = err.message ?: "Failed to read LRC file."
            }
        }
    }

    fun startRecording() {
        val settings = uiState.value.settings
        val songTitle = activeMediaFlow.value?.title ?: "Vocal Session"
        vocalRecorder.updateLiveControls(
            micGain = micSensitivityFlow.value,
            feedbackEnabled = settings.feedbackProtectionEnabled,
            feedbackThresholdDbFs = settings.feedbackThresholdDbFs
        )
        val result = vocalRecorder.startRecording(
            songTitle = songTitle,
            aecEnabled = settings.aecEnabled,
            nsEnabled = settings.noiseSuppressionEnabled,
            agcEnabled = settings.agcEnabled
        )
        result.onFailure { err ->
            infoMsgFlow.value = err.message ?: "Unable to start vocal recording."
        }
    }

    fun stopAndSaveRecording() {
        viewModelScope.launch {
            val completed = vocalRecorder.stopRecording() ?: return@launch
            val media = activeMediaFlow.value
            val takeNumber = (System.currentTimeMillis() % 1000).toInt()
            recordingRepository.insertRecording(
                RecordingTake(
                    mediaId = media?.id,
                    songTitle = media?.title ?: "Vocal Session",
                    takeName = "Take #$takeNumber",
                    filePath = completed.file.absolutePath,
                    durationMs = completed.durationMs,
                    sampleRate = completed.sampleRate,
                    channels = 1,
                    format = "WAV",
                    fileSizeBytes = completed.fileSizeBytes,
                    peakDbFs = completed.peakDbFs
                )
            )
            infoMsgFlow.value = "Saved vocal take (${completed.file.name})."
        }
    }

    fun clearInfoMessage() {
        infoMsgFlow.value = null
    }
}
