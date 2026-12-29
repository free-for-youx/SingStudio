package com.singstudio.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.singstudio.app.audio.AudioRoutingManager
import com.singstudio.app.core.util.YouTubeUrlParser
import com.singstudio.app.domain.model.AudioRouteStatus
import com.singstudio.app.domain.model.MediaItem
import com.singstudio.app.domain.model.MediaType
import com.singstudio.app.domain.model.RecordingTake
import com.singstudio.app.domain.repository.MediaRepository
import com.singstudio.app.domain.repository.RecordingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val recentMedia: List<MediaItem> = emptyList(),
    val favoriteCount: Int = 0,
    val totalMediaCount: Int = 0,
    val recentRecordings: List<RecordingTake> = emptyList(),
    val audioRouteStatus: AudioRouteStatus = AudioRouteStatus()
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val mediaRepository: MediaRepository,
    recordingRepository: RecordingRepository,
    audioRoutingManager: AudioRoutingManager
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(
        mediaRepository.observeRecentMedia(6),
        mediaRepository.observeFavorites(),
        mediaRepository.observeAllMedia(),
        recordingRepository.observeAllRecordings(),
        audioRoutingManager.routeStatus
    ) { recent, favorites, allMedia, recordings, routeStatus ->
        HomeUiState(
            recentMedia = recent,
            favoriteCount = favorites.size,
            totalMediaCount = allMedia.size,
            recentRecordings = recordings.take(3),
            audioRouteStatus = routeStatus
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    fun quickAddYouTubeAndPractice(urlOrId: String, onReady: (Long) -> Unit, onError: (String) -> Unit) {
        val videoId = YouTubeUrlParser.extractVideoId(urlOrId)
        if (videoId == null) {
            onError("Enter a valid YouTube URL or 11-character video ID.")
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
            onReady(id)
        }
    }
}
