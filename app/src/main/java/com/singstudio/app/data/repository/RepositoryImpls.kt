package com.singstudio.app.data.repository

import com.singstudio.app.data.local.db.MediaDao
import com.singstudio.app.data.local.db.MediaItemEntity
import com.singstudio.app.data.local.db.PlaylistDao
import com.singstudio.app.data.local.db.PlaylistEntity
import com.singstudio.app.data.local.db.PlaylistMediaCrossRef
import com.singstudio.app.data.local.db.RecordingDao
import com.singstudio.app.data.local.db.RecordingEntity
import com.singstudio.app.data.local.preferences.StudioPreferencesDataStore
import com.singstudio.app.domain.model.MediaItem
import com.singstudio.app.domain.model.MediaType
import com.singstudio.app.domain.model.Playlist
import com.singstudio.app.domain.model.RecordingTake
import com.singstudio.app.domain.model.StudioSettings
import com.singstudio.app.domain.model.ThemeMode
import com.singstudio.app.domain.repository.MediaRepository
import com.singstudio.app.domain.repository.RecordingRepository
import com.singstudio.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private fun MediaItemEntity.toDomain(): MediaItem = MediaItem(
    id = id,
    title = title,
    artist = artist,
    type = runCatching { MediaType.valueOf(type) }.getOrDefault(MediaType.LOCAL_AUDIO),
    uriOrVideoId = uriOrVideoId,
    thumbnailUrl = thumbnailUrl,
    durationMs = durationMs,
    isFavorite = isFavorite,
    lyricsPath = lyricsPath,
    lastPlayedAt = lastPlayedAt,
    createdAt = createdAt
)

private fun MediaItem.toEntity(): MediaItemEntity = MediaItemEntity(
    id = id,
    title = title,
    artist = artist,
    type = type.name,
    uriOrVideoId = uriOrVideoId,
    thumbnailUrl = thumbnailUrl,
    durationMs = durationMs,
    isFavorite = isFavorite,
    lyricsPath = lyricsPath,
    lastPlayedAt = lastPlayedAt,
    createdAt = createdAt
)

private fun RecordingEntity.toDomain(): RecordingTake = RecordingTake(
    id = id,
    mediaId = mediaId,
    songTitle = songTitle,
    takeName = takeName,
    filePath = filePath,
    durationMs = durationMs,
    sampleRate = sampleRate,
    channels = channels,
    format = format,
    fileSizeBytes = fileSizeBytes,
    peakDbFs = peakDbFs,
    notes = notes,
    createdAt = createdAt
)

private fun RecordingTake.toEntity(): RecordingEntity = RecordingEntity(
    id = id,
    mediaId = mediaId,
    songTitle = songTitle,
    takeName = takeName,
    filePath = filePath,
    durationMs = durationMs,
    sampleRate = sampleRate,
    channels = channels,
    format = format,
    fileSizeBytes = fileSizeBytes,
    peakDbFs = peakDbFs,
    notes = notes,
    createdAt = createdAt
)

@Singleton
class MediaRepositoryImpl @Inject constructor(
    private val mediaDao: MediaDao,
    private val playlistDao: PlaylistDao
) : MediaRepository {

    override fun observeAllMedia(): Flow<List<MediaItem>> =
        mediaDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeFavorites(): Flow<List<MediaItem>> =
        mediaDao.observeFavorites().map { list -> list.map { it.toDomain() } }

    override fun observeRecentMedia(limit: Int): Flow<List<MediaItem>> =
        mediaDao.observeRecent(limit).map { list -> list.map { it.toDomain() } }

    override fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylistsWithMedia().map { rows ->
            rows.map { row ->
                Playlist(
                    id = row.playlist.id,
                    name = row.playlist.name,
                    createdAt = row.playlist.createdAt,
                    items = row.items.map { it.toDomain() }
                )
            }
        }

    override suspend fun getMediaById(id: Long): MediaItem? =
        mediaDao.getById(id)?.toDomain()

    override suspend fun upsertMedia(item: MediaItem): Long =
        mediaDao.upsert(item.toEntity())

    override suspend fun deleteMedia(item: MediaItem) =
        mediaDao.delete(item.toEntity())

    override suspend fun toggleFavorite(id: Long, isFavorite: Boolean) =
        mediaDao.updateFavorite(id, isFavorite)

    override suspend fun markRecentlyPlayed(id: Long) =
        mediaDao.updateLastPlayed(id, System.currentTimeMillis())

    override suspend fun updateLyricsPath(id: Long, lyricsPath: String?) =
        mediaDao.updateLyricsPath(id, lyricsPath)

    override suspend fun createPlaylist(name: String): Long =
        playlistDao.insertPlaylist(PlaylistEntity(name = name.trim()))

    override suspend fun deletePlaylist(playlistId: Long) =
        playlistDao.deletePlaylist(playlistId)

    override suspend fun addMediaToPlaylist(playlistId: Long, mediaId: Long) =
        playlistDao.addMediaToPlaylist(PlaylistMediaCrossRef(playlistId, mediaId))

    override suspend fun removeMediaFromPlaylist(playlistId: Long, mediaId: Long) =
        playlistDao.removeMediaFromPlaylist(playlistId, mediaId)
}

@Singleton
class RecordingRepositoryImpl @Inject constructor(
    private val recordingDao: RecordingDao
) : RecordingRepository {

    override fun observeAllRecordings(): Flow<List<RecordingTake>> =
        recordingDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeRecordingsForMedia(mediaId: Long): Flow<List<RecordingTake>> =
        recordingDao.observeForMedia(mediaId).map { list -> list.map { it.toDomain() } }

    override suspend fun insertRecording(take: RecordingTake): Long =
        recordingDao.insert(take.toEntity())

    override suspend fun renameRecording(id: Long, newName: String) =
        recordingDao.rename(id, newName.trim())

    override suspend fun deleteRecording(take: RecordingTake) {
        recordingDao.delete(take.toEntity())
        runCatching {
            val file = File(take.filePath)
            if (file.exists()) file.delete()
        }
    }
}

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val prefs: StudioPreferencesDataStore
) : SettingsRepository {
    override val settingsFlow: Flow<StudioSettings> = prefs.settingsFlow
    override suspend fun updateThemeMode(mode: ThemeMode) = prefs.updateThemeMode(mode)
    override suspend fun updateVoiceMonitoring(enabled: Boolean) = prefs.updateVoiceMonitoring(enabled)
    override suspend fun updateAecEnabled(enabled: Boolean) = prefs.updateAecEnabled(enabled)
    override suspend fun updateNoiseSuppressionEnabled(enabled: Boolean) = prefs.updateNoiseSuppressionEnabled(enabled)
    override suspend fun updateAgcEnabled(enabled: Boolean) = prefs.updateAgcEnabled(enabled)
    override suspend fun updateDefaultMicGain(gain: Float) = prefs.updateDefaultMicGain(gain)
    override suspend fun updateFeedbackProtectionEnabled(enabled: Boolean) = prefs.updateFeedbackProtectionEnabled(enabled)
    override suspend fun updateFeedbackThresholdDbFs(thresholdDbFs: Float) = prefs.updateFeedbackThresholdDbFs(thresholdDbFs)
    override suspend fun updateLyricsFontSizeSp(sizeSp: Float) = prefs.updateLyricsFontSizeSp(sizeSp)
    override suspend fun updateYoutubeApiKey(apiKey: String) = prefs.updateYoutubeApiKey(apiKey)
}
