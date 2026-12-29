package com.singstudio.app.domain.model

enum class MediaType {
    LOCAL_AUDIO,
    LOCAL_VIDEO,
    YOUTUBE
}

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

data class MediaItem(
    val id: Long = 0,
    val title: String,
    val artist: String = "",
    val type: MediaType,
    val uriOrVideoId: String,
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0L,
    val isFavorite: Boolean = false,
    val lyricsPath: String? = null,
    val lastPlayedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

data class Playlist(
    val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val items: List<MediaItem> = emptyList()
)

data class RecordingTake(
    val id: Long = 0,
    val mediaId: Long? = null,
    val songTitle: String,
    val takeName: String,
    val filePath: String,
    val durationMs: Long,
    val sampleRate: Int = 44100,
    val channels: Int = 1,
    val format: String = "WAV",
    val fileSizeBytes: Long = 0L,
    val peakDbFs: Float = -60f,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class LyricLine(
    val timestampMs: Long,
    val text: String
)

data class PracticeLoopSection(
    val startMs: Long? = null,
    val endMs: Long? = null,
    val enabled: Boolean = false
)

data class AudioRouteStatus(
    val outputDeviceName: String = "Phone Speaker",
    val isBluetoothOutputConnected: Boolean = false,
    val outputTypeLabel: String = "Built-in Speaker",
    val inputDeviceName: String = "Phone Microphone",
    val isUsingBuiltInMic: Boolean = true,
    val bluetoothLimitationNote: String = ""
)

data class FeedbackAlertState(
    val isFeedbackDetected: Boolean = false,
    val severity: FeedbackSeverity = FeedbackSeverity.NONE,
    val currentLevelDbFs: Float = -60f,
    val appliedGainMultiplier: Float = 1.0f,
    val isAutoMuted: Boolean = false,
    val message: String = ""
)

enum class FeedbackSeverity {
    NONE,
    WARNING,
    CRITICAL
}

data class StudioSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val voiceMonitoringEnabled: Boolean = false, // Strictly OFF by default to prevent feedback
    val aecEnabled: Boolean = true,
    val noiseSuppressionEnabled: Boolean = true,
    val agcEnabled: Boolean = false,
    val defaultMicGain: Float = 1.0f,
    val feedbackProtectionEnabled: Boolean = true,
    val feedbackThresholdDbFs: Float = -6.0f,
    val lyricsFontSizeSp: Float = 20f,
    val youtubeApiKey: String = ""
)
