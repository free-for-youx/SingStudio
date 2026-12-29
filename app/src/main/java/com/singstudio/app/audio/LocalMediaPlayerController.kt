package com.singstudio.app.audio

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class LocalPlaybackState(
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 0.85f,
    val speed: Float = 1.0f,
    val isRepeatEnabled: Boolean = false,
    val loadedUri: String? = null,
    val errorMessage: String? = null
)

/**
 * Wrapper around Android Media3 ExoPlayer for local MP3, WAV, MP4, and saved vocal playback.
 * Supports volume, speed adjustment, repeat mode, and A-B section looping.
 */
@Singleton
class LocalMediaPlayerController @Inject constructor(
    @ApplicationContext context: Context,
    private val audioRoutingManager: AudioRoutingManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus = */ true
        )
        .build()

    private val _state = MutableStateFlow(LocalPlaybackState())
    val state: StateFlow<LocalPlaybackState> = _state.asStateFlow()

    private var tickerJob: Job? = null
    private var loopStartMs: Long? = null
    private var loopEndMs: Long? = null
    private var loopEnabled: Boolean = false

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.value = _state.value.copy(
                    isPlaying = isPlaying,
                    durationMs = player.duration.coerceAtLeast(0L)
                )
                if (isPlaying) startTicker() else stopTicker()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    _state.value = _state.value.copy(
                        durationMs = player.duration.coerceAtLeast(0L),
                        errorMessage = null
                    )
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                _state.value = _state.value.copy(
                    isPlaying = false,
                    errorMessage = error.localizedMessage ?: "Unable to play local media."
                )
            }
        })
    }

    fun loadUri(uriString: String, autoPlay: Boolean = false) {
        if (_state.value.loadedUri == uriString && player.playbackState != Player.STATE_IDLE) {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            if (autoPlay) play()
            return
        }
        val mediaItem = MediaItem.fromUri(Uri.parse(uriString))
        player.setMediaItem(mediaItem)
        player.prepare()
        player.volume = _state.value.volume
        player.playbackParameters = PlaybackParameters(_state.value.speed)
        _state.value = _state.value.copy(
            loadedUri = uriString,
            currentPositionMs = 0L,
            durationMs = 0L,
            errorMessage = null
        )
        if (autoPlay) play()
    }

    fun play() {
        // ExoPlayer already handles audio focus natively (handleAudioFocus = true).
        // Calling a second AudioFocusRequest here would immediately trigger AUDIOFOCUS_LOSS
        // and pause ExoPlayer right after play() starts.
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0L)
        }
        player.play()
    }

    fun pause() {
        player.pause()
    }

    fun togglePlayPause() {
        if (player.isPlaying) pause() else play()
    }

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs.coerceAtLeast(0L))
        _state.value = _state.value.copy(currentPositionMs = positionMs.coerceAtLeast(0L))
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        player.volume = clamped
        _state.value = _state.value.copy(volume = clamped)
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        player.playbackParameters = PlaybackParameters(clamped)
        _state.value = _state.value.copy(speed = clamped)
    }

    fun setRepeatEnabled(enabled: Boolean) {
        player.repeatMode = if (enabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        _state.value = _state.value.copy(isRepeatEnabled = enabled)
    }

    fun setLoopSection(startMs: Long?, endMs: Long?, enabled: Boolean) {
        loopStartMs = startMs
        loopEndMs = endMs
        loopEnabled = enabled && startMs != null && endMs != null && endMs > startMs
    }

    fun stopAndClear() {
        stopTicker()
        player.stop()
        player.clearMediaItems()
        _state.value = _state.value.copy(
            isPlaying = false,
            currentPositionMs = 0L,
            durationMs = 0L,
            loadedUri = null
        )
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val pos = player.currentPosition.coerceAtLeast(0L)
                val dur = player.duration.coerceAtLeast(0L)
                _state.value = _state.value.copy(
                    currentPositionMs = pos,
                    durationMs = dur
                )
                if (loopEnabled) {
                    val start = loopStartMs
                    val end = loopEndMs
                    if (start != null && end != null && pos >= end) {
                        player.seekTo(start)
                    }
                }
                delay(120L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun release() {
        stopTicker()
        audioRoutingManager.abandonPlaybackAudioFocus()
        player.release()
    }
}
