package com.singstudio.app.domain.repository

import com.singstudio.app.domain.model.MediaItem
import com.singstudio.app.domain.model.Playlist
import com.singstudio.app.domain.model.RecordingTake
import com.singstudio.app.domain.model.StudioSettings
import com.singstudio.app.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow

interface MediaRepository {
    fun observeAllMedia(): Flow<List<MediaItem>>
    fun observeFavorites(): Flow<List<MediaItem>>
    fun observeRecentMedia(limit: Int = 10): Flow<List<MediaItem>>
    fun observePlaylists(): Flow<List<Playlist>>
    suspend fun getMediaById(id: Long): MediaItem?
    suspend fun upsertMedia(item: MediaItem): Long
    suspend fun deleteMedia(item: MediaItem)
    suspend fun toggleFavorite(id: Long, isFavorite: Boolean)
    suspend fun markRecentlyPlayed(id: Long)
    suspend fun updateLyricsPath(id: Long, lyricsPath: String?)
    suspend fun createPlaylist(name: String): Long
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun addMediaToPlaylist(playlistId: Long, mediaId: Long)
    suspend fun removeMediaFromPlaylist(playlistId: Long, mediaId: Long)
}

interface RecordingRepository {
    fun observeAllRecordings(): Flow<List<RecordingTake>>
    fun observeRecordingsForMedia(mediaId: Long): Flow<List<RecordingTake>>
    suspend fun insertRecording(take: RecordingTake): Long
    suspend fun renameRecording(id: Long, newName: String)
    suspend fun deleteRecording(take: RecordingTake)
}

interface SettingsRepository {
    val settingsFlow: Flow<StudioSettings>
    suspend fun updateThemeMode(mode: ThemeMode)
    suspend fun updateVoiceMonitoring(enabled: Boolean)
    suspend fun updateAecEnabled(enabled: Boolean)
    suspend fun updateNoiseSuppressionEnabled(enabled: Boolean)
    suspend fun updateAgcEnabled(enabled: Boolean)
    suspend fun updateDefaultMicGain(gain: Float)
    suspend fun updateFeedbackProtectionEnabled(enabled: Boolean)
    suspend fun updateFeedbackThresholdDbFs(thresholdDbFs: Float)
    suspend fun updateLyricsFontSizeSp(sizeSp: Float)
    suspend fun updateYoutubeApiKey(apiKey: String)
}
