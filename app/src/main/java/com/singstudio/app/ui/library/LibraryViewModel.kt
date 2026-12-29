package com.singstudio.app.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.singstudio.app.core.util.YouTubeUrlParser
import com.singstudio.app.data.remote.YouTubeSearchResult
import com.singstudio.app.data.remote.YouTubeSearchService
import com.singstudio.app.domain.model.MediaItem
import com.singstudio.app.domain.model.MediaType
import com.singstudio.app.domain.model.Playlist
import com.singstudio.app.domain.repository.MediaRepository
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

enum class LibraryFilter(val label: String) {
    ALL("All"),
    AUDIO("Audio"),
    VIDEO("Video"),
    YOUTUBE("YouTube"),
    FAVORITES("Favorites"),
    PLAYLISTS("Playlists")
}

data class LibraryUiState(
    val filter: LibraryFilter = LibraryFilter.ALL,
    val searchQuery: String = "",
    val mediaItems: List<MediaItem> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val youtubeResults: List<YouTubeSearchResult> = emptyList(),
    val isSearchingYouTube: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaRepository: MediaRepository,
    private val settingsRepository: SettingsRepository,
    private val youtubeSearchService: YouTubeSearchService
) : ViewModel() {

    private val filterFlow = MutableStateFlow(LibraryFilter.ALL)
    private val queryFlow = MutableStateFlow("")
    private val ytResultsFlow = MutableStateFlow<List<YouTubeSearchResult>>(emptyList())
    private val isSearchingYtFlow = MutableStateFlow(false)
    private val statusMsgFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<LibraryUiState> = combine(
        filterFlow,
        queryFlow,
        mediaRepository.observeAllMedia(),
        mediaRepository.observePlaylists(),
        ytResultsFlow,
        isSearchingYtFlow,
        statusMsgFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val filter = values[0] as LibraryFilter
        val query = values[1] as String
        @Suppress("UNCHECKED_CAST")
        val allMedia = values[2] as List<MediaItem>
        @Suppress("UNCHECKED_CAST")
        val playlists = values[3] as List<Playlist>
        @Suppress("UNCHECKED_CAST")
        val ytResults = values[4] as List<YouTubeSearchResult>
        val isSearching = values[5] as Boolean
        val statusMsg = values[6] as String?

        val filtered = allMedia.filter { item ->
            val matchesFilter = when (filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.AUDIO -> item.type == MediaType.LOCAL_AUDIO
                LibraryFilter.VIDEO -> item.type == MediaType.LOCAL_VIDEO
                LibraryFilter.YOUTUBE -> item.type == MediaType.YOUTUBE
                LibraryFilter.FAVORITES -> item.isFavorite
                LibraryFilter.PLAYLISTS -> true
            }
            val matchesQuery = query.isBlank() ||
                item.title.contains(query, ignoreCase = true) ||
                item.artist.contains(query, ignoreCase = true)
            matchesFilter && matchesQuery
        }

        LibraryUiState(
            filter = filter,
            searchQuery = query,
            mediaItems = filtered,
            playlists = playlists,
            youtubeResults = ytResults,
            isSearchingYouTube = isSearching,
            statusMessage = statusMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState()
    )

    fun setFilter(filter: LibraryFilter) {
        filterFlow.value = filter
    }

    fun setSearchQuery(query: String) {
        queryFlow.value = query
    }

    fun clearStatusMessage() {
        statusMsgFlow.value = null
    }

    fun importLocalMedia(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val mime = context.contentResolver.getType(uri).orEmpty()
        val displayName = resolveDisplayName(uri)
        val isVideo = mime.startsWith("video/") ||
            displayName.endsWith(".mp4", ignoreCase = true) ||
            displayName.endsWith(".mkv", ignoreCase = true) ||
            displayName.endsWith(".webm", ignoreCase = true)

        viewModelScope.launch {
            mediaRepository.upsertMedia(
                MediaItem(
                    title = displayName.substringBeforeLast(".").ifBlank { "Imported Media" },
                    artist = if (isVideo) "Local Video" else "Local Audio",
                    type = if (isVideo) MediaType.LOCAL_VIDEO else MediaType.LOCAL_AUDIO,
                    uriOrVideoId = uri.toString()
                )
            )
            statusMsgFlow.value = "Imported \"$displayName\" into library."
        }
    }

    fun addYouTubeUrl(urlOrId: String, title: String) {
        val videoId = YouTubeUrlParser.extractVideoId(urlOrId)
        if (videoId == null) {
            statusMsgFlow.value = "Invalid YouTube URL or video ID."
            return
        }
        viewModelScope.launch {
            mediaRepository.upsertMedia(
                MediaItem(
                    title = title.trim().ifBlank { "YouTube Video ($videoId)" },
                    artist = "YouTube Embed",
                    type = MediaType.YOUTUBE,
                    uriOrVideoId = videoId,
                    thumbnailUrl = YouTubeUrlParser.thumbnailUrl(videoId)
                )
            )
            statusMsgFlow.value = "Added YouTube video to library."
        }
    }

    fun searchYouTube(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            isSearchingYtFlow.value = true
            val apiKey = settingsRepository.settingsFlow.first().youtubeApiKey
            val result = youtubeSearchService.searchVideos(query, apiKey)
            result.onSuccess { list ->
                ytResultsFlow.value = list
                if (list.isEmpty()) {
                    statusMsgFlow.value = "No embeddable YouTube videos found for \"$query\"."
                }
            }.onFailure { err ->
                statusMsgFlow.value = err.message ?: "YouTube search failed."
            }
            isSearchingYtFlow.value = false
        }
    }

    fun addYouTubeSearchResult(result: YouTubeSearchResult, onPractice: ((Long) -> Unit)? = null) {
        viewModelScope.launch {
            val id = mediaRepository.upsertMedia(
                MediaItem(
                    title = result.title,
                    artist = result.channelTitle,
                    type = MediaType.YOUTUBE,
                    uriOrVideoId = result.videoId,
                    thumbnailUrl = result.thumbnailUrl
                )
            )
            statusMsgFlow.value = "Saved \"${result.title}\" to library."
            onPractice?.invoke(id)
        }
    }

    fun toggleFavorite(item: MediaItem) {
        viewModelScope.launch {
            mediaRepository.toggleFavorite(item.id, !item.isFavorite)
        }
    }

    fun deleteMedia(item: MediaItem) {
        viewModelScope.launch {
            mediaRepository.deleteMedia(item)
        }
    }

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            mediaRepository.createPlaylist(name)
            statusMsgFlow.value = "Created playlist \"$name\"."
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            mediaRepository.deletePlaylist(playlistId)
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        val cursor = context.contentResolver.query(uri, null, null, null, null) ?: return "Track"
        cursor.use {
            val nameIdx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (it.moveToFirst() && nameIdx >= 0) {
                return it.getString(nameIdx) ?: "Track"
            }
        }
        return uri.lastPathSegment ?: "Track"
    }
}
