package com.singstudio.app.ui.recordings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.singstudio.app.audio.LocalMediaPlayerController
import com.singstudio.app.domain.model.RecordingTake
import com.singstudio.app.domain.repository.RecordingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class RecordingsUiState(
    val recordings: List<RecordingTake> = emptyList(),
    val playingFilePath: String? = null,
    val isPlaying: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class RecordingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val recordingRepository: RecordingRepository,
    private val playerController: LocalMediaPlayerController
) : ViewModel() {

    private val statusFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<RecordingsUiState> = combine(
        recordingRepository.observeAllRecordings(),
        playerController.state,
        statusFlow
    ) { list, playback, status ->
        RecordingsUiState(
            recordings = list,
            playingFilePath = playback.loadedUri?.removePrefix("file://"),
            isPlaying = playback.isPlaying,
            statusMessage = status ?: playback.errorMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RecordingsUiState()
    )

    fun togglePlayRecording(take: RecordingTake) {
        val file = File(take.filePath)
        if (!file.exists() || file.length() <= 44L) {
            statusFlow.value = "Recording file is missing or empty."
            return
        }
        val fileUri = Uri.fromFile(file).toString()
        val current = playerController.state.value
        if (current.loadedUri == fileUri && current.isPlaying) {
            playerController.pause()
        } else {
            if (current.volume < 0.2f) {
                playerController.setVolume(1.0f)
            }
            playerController.loadUri(fileUri, autoPlay = true)
        }
    }

    fun renameRecording(take: RecordingTake, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            recordingRepository.renameRecording(take.id, newName)
            statusFlow.value = "Renamed to \"$newName\"."
        }
    }

    fun deleteRecording(take: RecordingTake) {
        viewModelScope.launch {
            recordingRepository.deleteRecording(take)
            statusFlow.value = "Deleted \"${take.takeName}\"."
        }
    }

    fun exportRecordingToUri(take: RecordingTake, destinationUri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val src = File(take.filePath)
                    require(src.exists()) { "Recording file no longer exists." }
                    context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                        src.inputStream().use { input -> input.copyTo(out) }
                    } ?: error("Could not open export destination.")
                }
            }
            result.onSuccess {
                statusFlow.value = "Exported \"${take.takeName}.wav\" successfully."
            }.onFailure { err ->
                statusFlow.value = err.message ?: "Export failed."
            }
        }
    }

    fun clearStatus() {
        statusFlow.value = null
    }
}
