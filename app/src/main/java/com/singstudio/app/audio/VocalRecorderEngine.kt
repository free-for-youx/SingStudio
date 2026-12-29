package com.singstudio.app.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import com.singstudio.app.domain.model.FeedbackAlertState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

data class AudioEffectSupport(
    val aecSupported: Boolean = AcousticEchoCanceler.isAvailable(),
    val nsSupported: Boolean = NoiseSuppressor.isAvailable(),
    val agcSupported: Boolean = AutomaticGainControl.isAvailable()
)

data class CompletedRecording(
    val file: File,
    val durationMs: Long,
    val sampleRate: Int,
    val fileSizeBytes: Long,
    val peakDbFs: Float
)

data class RecorderUiState(
    val isRecording: Boolean = false,
    val isMonitoringActive: Boolean = false,
    val isMonitorOutputReady: Boolean = false,
    val elapsedMs: Long = 0L,
    val currentAmplitude: Float = 0f,
    val waveform: List<Float> = List(48) { 0.06f },
    val feedbackAlert: FeedbackAlertState = FeedbackAlertState(),
    val effectSupport: AudioEffectSupport = AudioEffectSupport(),
    val errorMessage: String? = null
)

/**
 * Independent vocal recording engine using Android AudioRecord.
 * - Captures from the phone's built-in mic (never auto-routes mic back to Bluetooth speaker).
 * - Uses [MediaRecorder.AudioSource.MIC] so Android OEMs do not suppress singing with VoIP gating.
 * - Attaches hardware AEC, NS, and AGC when supported and enabled.
 * - Integrates [FeedbackProtectionEngine] to attenuate gain or soft-mute during howling.
 * - Live Voice Monitoring via [AudioTrack] is strictly OFF by default, and only activates
 *   when explicitly enabled by the user (and auto-mutes immediately during feedback alerts).
 */
@Singleton
class VocalRecorderEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioRoutingManager: AudioRoutingManager
) {
    private val sampleRate = 44100
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val feedbackEngine = FeedbackProtectionEngine()

    private val _state = MutableStateFlow(RecorderUiState())
    val state: StateFlow<RecorderUiState> = _state.asStateFlow()

    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var monitorTrack: AudioTrack? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null
    private var wavWriter: WavFileWriter? = null

    private var currentOutputFile: File? = null
    private var startTimeMs: Long = 0L
    private var maxDbFs: Float = -60f

    @Volatile
    private var userMicGain: Float = 1.2f

    @Volatile
    private var feedbackProtectionEnabled: Boolean = true

    @Volatile
    private var feedbackThresholdDbFs: Float = -6.0f

    @Volatile
    private var voiceMonitoringEnabled: Boolean = false

    @Volatile
    private var monitorVolume: Float = 0.65f

    fun updateLiveControls(
        micGain: Float,
        feedbackEnabled: Boolean,
        feedbackThresholdDbFs: Float
    ) {
        this.userMicGain = micGain.coerceIn(0.2f, 3.0f)
        this.feedbackProtectionEnabled = feedbackEnabled
        this.feedbackThresholdDbFs = feedbackThresholdDbFs.coerceIn(-24f, -1f)
    }

    @Volatile
    private var lastMonitorError: String? = null

    fun setVoiceMonitoring(enabled: Boolean, volume: Float = monitorVolume) {
        this.voiceMonitoringEnabled = enabled
        this.monitorVolume = volume.coerceIn(0.0f, 1.0f)
        if (!enabled) {
            releaseMonitorTrack()
            lastMonitorError = null
        } else if (audioRecord != null && monitorTrack == null) {
            monitorTrack = createAndStartMonitorTrack()
        }
        _state.value = _state.value.copy(
            isMonitoringActive = enabled && audioRecord != null,
            isMonitorOutputReady = monitorTrack != null && monitorTrack?.state == AudioTrack.STATE_INITIALIZED,
            errorMessage = if (enabled) lastMonitorError else null
        )
    }

    fun setMonitorVolume(volume: Float) {
        this.monitorVolume = volume.coerceIn(0.0f, 1.0f)
    }

    private fun createAndStartMonitorTrack(minRequiredBytes: Int = 8192): AudioTrack? {
        return try {
            val minOutBuffer = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                audioFormat
            )
            if (minOutBuffer <= 0) {
                lastMonitorError = "AudioTrack not supported at 44.1 kHz (code $minOutBuffer)."
                return null
            }
            val safeBufferSize = maxOf(minOutBuffer * 2, minRequiredBytes * 2, 16384)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(audioFormat)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(safeBufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_NONE)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                lastMonitorError = "Speaker output AudioTrack failed to initialize."
                return null
            }

            track.setVolume(AudioTrack.getMaxVolume())
            track.play()
            lastMonitorError = null
            track
        } catch (t: Throwable) {
            lastMonitorError = "Speaker output error: ${t.localizedMessage ?: t.javaClass.simpleName}"
            null
        }
    }

    private fun releaseMonitorTrack() {
        val track = monitorTrack
        monitorTrack = null
        runCatching {
            track?.pause()
            track?.flush()
            track?.stop()
            track?.release()
        }
    }

    /**
     * Starts live microphone monitoring without writing a WAV file.
     * Useful when the user turns on "Live Voice Monitoring" to hear their voice immediately.
     */
    @SuppressLint("MissingPermission")
    fun startMonitoringOnly(
        aecEnabled: Boolean,
        nsEnabled: Boolean,
        agcEnabled: Boolean
    ): Result<Unit> {
        if (_state.value.isRecording || audioRecord != null) {
            setVoiceMonitoring(true, monitorVolume)
            return Result.success(Unit)
        }
        return runCatching {
            startCaptureLoop(
                outputFile = null,
                aecEnabled = aecEnabled,
                nsEnabled = nsEnabled,
                agcEnabled = agcEnabled,
                isRecordingFile = false
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        songTitle: String,
        aecEnabled: Boolean,
        nsEnabled: Boolean,
        agcEnabled: Boolean
    ): Result<File> {
        if (_state.value.isRecording) {
            return Result.failure(IllegalStateException("Recording is already active."))
        }

        // If monitoring-only capture is running, stop it cleanly before starting file recording.
        if (audioRecord != null) {
            stopCaptureImmediate()
        }

        return runCatching {
            val recordingsDir = File(context.filesDir, "recordings").apply { mkdirs() }
            val safeName = songTitle.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32).ifBlank { "take" }
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outputFile = File(recordingsDir, "SingStudio_${safeName}_$timestamp.wav")

            startCaptureLoop(
                outputFile = outputFile,
                aecEnabled = aecEnabled,
                nsEnabled = nsEnabled,
                agcEnabled = agcEnabled,
                isRecordingFile = true
            )
            outputFile
        }
    }

    @SuppressLint("MissingPermission")
    private fun startCaptureLoop(
        outputFile: File?,
        aecEnabled: Boolean,
        nsEnabled: Boolean,
        agcEnabled: Boolean,
        isRecordingFile: Boolean
    ) {
        val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        require(minBufferSize > 0) { "Device does not support 44.1 kHz mono PCM recording." }
        val bufferSize = (minBufferSize * 2).coerceAtLeast(4096)

        // Use MIC source by default so singing vocals are not aggressively gated/suppressed
        // by Android VoIP/telephony processing on devices playing Bluetooth A2DP media.
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            channelConfig,
            audioFormat,
            bufferSize
        )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            throw IllegalStateException("Failed to initialize AudioRecord. Check microphone permission.")
        }

        // Explicitly prefer the phone's built-in microphone so Bluetooth stays in A2DP output mode.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            audioRoutingManager.findPreferredBuiltInMic()?.let { builtInMic ->
                recorder.setPreferredDevice(builtInMic)
            }
        }

        attachAudioEffects(recorder.audioSessionId, aecEnabled, nsEnabled, agcEnabled)

        if (outputFile != null) {
            wavWriter = WavFileWriter(outputFile, sampleRate = sampleRate, channels = 1)
        }
        audioRecord = recorder
        currentOutputFile = outputFile
        startTimeMs = System.currentTimeMillis()
        maxDbFs = -60f
        feedbackEngine.reset()

        var nextMonitorRetryMs = 0L

        if (voiceMonitoringEnabled) {
            monitorTrack = createAndStartMonitorTrack(bufferSize)
            if (monitorTrack == null) {
                nextMonitorRetryMs = System.currentTimeMillis() + 2000L
            }
        }

        recorder.startRecording()

        val initialBars = MutableList(48) { 0.06f }
        _state.value = RecorderUiState(
            isRecording = isRecordingFile,
            isMonitoringActive = voiceMonitoringEnabled,
            isMonitorOutputReady = monitorTrack != null,
            elapsedMs = 0L,
            waveform = initialBars.toList(),
            effectSupport = AudioEffectSupport(),
            errorMessage = lastMonitorError
        )

        recordJob = scope.launch {
            val readBuffer = ShortArray(bufferSize / 2)
            val processedBuffer = ShortArray(readBuffer.size)
            val monitorBuffer = ShortArray(readBuffer.size)

            while (isActive) {
                val readCount = recorder.read(readBuffer, 0, readBuffer.size)
                if (readCount > 0) {
                    val alert = feedbackEngine.processBuffer(
                        samples = readBuffer,
                        count = readCount,
                        enabled = feedbackProtectionEnabled,
                        thresholdDbFs = feedbackThresholdDbFs
                    )

                    if (alert.currentLevelDbFs > maxDbFs) {
                        maxDbFs = alert.currentLevelDbFs
                    }

                    val effectiveGain = if (alert.isAutoMuted) {
                        0.0f
                    } else {
                        (userMicGain * alert.appliedGainMultiplier).coerceIn(0f, 3.0f)
                    }

                    var sumSquares = 0.0
                    for (i in 0 until readCount) {
                        val scaled = (readBuffer[i] * effectiveGain).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        processedBuffer[i] = scaled.toShort()
                        sumSquares += scaled.toDouble() * scaled.toDouble()
                    }

                    if (isRecordingFile) {
                        wavWriter?.writePcm16(processedBuffer, readCount)
                    }

                    // Live Voice Monitoring output (strictly OFF by default; auto-muted on feedback)
                    var writeError: String? = lastMonitorError
                    if (voiceMonitoringEnabled) {
                        val now = System.currentTimeMillis()
                        var track = monitorTrack
                        if (track == null && now >= nextMonitorRetryMs) {
                            track = createAndStartMonitorTrack(bufferSize)
                            monitorTrack = track
                            if (track == null) {
                                nextMonitorRetryMs = now + 2000L
                            }
                            writeError = lastMonitorError
                        }
                        if (track != null && !alert.isAutoMuted) {
                            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                                runCatching { track.play() }
                            }
                            val monVol = monitorVolume
                            for (i in 0 until readCount) {
                                monitorBuffer[i] = (processedBuffer[i] * monVol).toInt()
                                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                    .toShort()
                            }
                            val written = track.write(
                                monitorBuffer,
                                0,
                                readCount,
                                AudioTrack.WRITE_BLOCKING
                            )
                            if (written < 0) {
                                writeError = "Speaker output write error ($written)."
                                lastMonitorError = writeError
                                if (written == AudioTrack.ERROR_DEAD_OBJECT) {
                                    releaseMonitorTrack()
                                    nextMonitorRetryMs = now + 1000L
                                }
                            }
                        }
                    } else {
                        writeError = null
                    }

                    val rmsNorm = (sqrt(sumSquares / readCount.toDouble()) / 10000.0)
                        .toFloat()
                        .coerceIn(0.03f, 1.0f)
                    val elapsed = if (isRecordingFile) System.currentTimeMillis() - startTimeMs else 0L

                    initialBars.removeAt(0)
                    initialBars.add(rmsNorm)

                    _state.value = _state.value.copy(
                        elapsedMs = elapsed,
                        currentAmplitude = rmsNorm,
                        waveform = initialBars.toList(),
                        feedbackAlert = alert,
                        isMonitoringActive = voiceMonitoringEnabled,
                        isMonitorOutputReady = monitorTrack != null,
                        errorMessage = writeError
                    )
                } else if (readCount < 0) {
                    _state.value = _state.value.copy(
                        errorMessage = "AudioRecord read error ($readCount)."
                    )
                    break
                }
            }
        }
    }

    private fun stopCaptureImmediate() {
        recordJob?.cancel()
        recordJob = null
        releaseMonitorTrack()
        runCatching { audioRecord?.stop() }
        releaseAudioEffects()
        runCatching { audioRecord?.release() }
        audioRecord = null
        runCatching { wavWriter?.close() }
        wavWriter = null
        currentOutputFile = null
    }

    fun stopMonitoringOnly() {
        voiceMonitoringEnabled = false
        if (!_state.value.isRecording) {
            stopCaptureImmediate()
            _state.value = RecorderUiState(effectSupport = AudioEffectSupport())
        } else {
            releaseMonitorTrack()
            _state.value = _state.value.copy(isMonitoringActive = false)
        }
    }

    suspend fun stopRecording(): CompletedRecording? {
        if (!_state.value.isRecording && audioRecord == null) return null

        val durationMs = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        recordJob?.cancel()
        recordJob?.join()
        recordJob = null

        releaseMonitorTrack()
        runCatching { audioRecord?.stop() }
        releaseAudioEffects()
        runCatching { audioRecord?.release() }
        audioRecord = null

        val fileSize = runCatching { wavWriter?.close() ?: 0L }.getOrDefault(0L)
        wavWriter = null

        val outFile = currentOutputFile
        currentOutputFile = null

        _state.value = RecorderUiState(
            isRecording = false,
            isMonitoringActive = false,
            elapsedMs = 0L,
            currentAmplitude = 0f,
            waveform = List(48) { 0.06f },
            feedbackAlert = FeedbackAlertState(),
            effectSupport = AudioEffectSupport()
        )

        return outFile?.let {
            CompletedRecording(
                file = it,
                durationMs = durationMs,
                sampleRate = sampleRate,
                fileSizeBytes = fileSize,
                peakDbFs = maxDbFs
            )
        }
    }

    private fun attachAudioEffects(
        sessionId: Int,
        aecEnabled: Boolean,
        nsEnabled: Boolean,
        agcEnabled: Boolean
    ) {
        if (aecEnabled && AcousticEchoCanceler.isAvailable()) {
            aec = runCatching {
                AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        if (nsEnabled && NoiseSuppressor.isAvailable()) {
            ns = runCatching {
                NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        if (agcEnabled && AutomaticGainControl.isAvailable()) {
            agc = runCatching {
                AutomaticGainControl.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }
    }

    private fun releaseAudioEffects() {
        runCatching { aec?.release() }
        runCatching { ns?.release() }
        runCatching { agc?.release() }
        aec = null
        ns = null
        agc = null
    }

    fun release() {
        recordJob?.cancel()
        releaseMonitorTrack()
        runCatching { audioRecord?.stop() }
        releaseAudioEffects()
        runCatching { audioRecord?.release() }
        runCatching { wavWriter?.close() }
        audioRecord = null
        wavWriter = null
    }
}
