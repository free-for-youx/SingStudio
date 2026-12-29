package com.singstudio.app.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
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
import kotlin.math.abs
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
    val elapsedMs: Long = 0L,
    val currentAmplitude: Float = 0f,
    val waveform: List<Float> = List(48) { 0.06f },
    val feedbackAlert: FeedbackAlertState = FeedbackAlertState(),
    val effectSupport: AudioEffectSupport = AudioEffectSupport(),
    val errorMessage: String? = null
)

/**
 * Independent vocal recording engine using Android AudioRecord.
 * - Captures from the phone's built-in mic (never routes mic back to Bluetooth speaker).
 * - Attaches hardware AEC, NS, and AGC when supported and enabled.
 * - Integrates [FeedbackProtectionEngine] to attenuate gain or soft-mute during howling.
 * - Voice Monitoring is intentionally OFF by default and never auto-routed to Bluetooth.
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
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null
    private var wavWriter: WavFileWriter? = null

    private var currentOutputFile: File? = null
    private var startTimeMs: Long = 0L
    private var maxDbFs: Float = -60f

    @Volatile
    private var userMicGain: Float = 1.0f

    @Volatile
    private var feedbackProtectionEnabled: Boolean = true

    @Volatile
    private var feedbackThresholdDbFs: Float = -6.0f

    fun updateLiveControls(
        micGain: Float,
        feedbackEnabled: Boolean,
        feedbackThresholdDbFs: Float
    ) {
        this.userMicGain = micGain.coerceIn(0.2f, 3.0f)
        this.feedbackProtectionEnabled = feedbackEnabled
        this.feedbackThresholdDbFs = feedbackThresholdDbFs.coerceIn(-24f, -1f)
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

        return runCatching {
            val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
            require(minBufferSize > 0) { "Device does not support 44.1 kHz mono PCM recording." }
            val bufferSize = (minBufferSize * 2).coerceAtLeast(4096)

            // VOICE_COMMUNICATION enables OS/hardware echo cancellation path on most devices
            // when AEC is requested; fallback to MIC if needed.
            val audioSource = if (aecEnabled && AcousticEchoCanceler.isAvailable()) {
                MediaRecorder.AudioSource.VOICE_COMMUNICATION
            } else {
                MediaRecorder.AudioSource.MIC
            }

            val recorder = AudioRecord(
                audioSource,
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

            val recordingsDir = File(context.filesDir, "recordings").apply { mkdirs() }
            val safeName = songTitle.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32).ifBlank { "take" }
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outputFile = File(recordingsDir, "SingStudio_${safeName}_$timestamp.wav")

            wavWriter = WavFileWriter(outputFile, sampleRate = sampleRate, channels = 1)
            audioRecord = recorder
            currentOutputFile = outputFile
            startTimeMs = System.currentTimeMillis()
            maxDbFs = -60f
            feedbackEngine.reset()

            recorder.startRecording()

            val initialBars = MutableList(48) { 0.06f }
            _state.value = RecorderUiState(
                isRecording = true,
                elapsedMs = 0L,
                waveform = initialBars.toList(),
                effectSupport = AudioEffectSupport()
            )

            recordJob = scope.launch {
                val readBuffer = ShortArray(bufferSize / 2)
                val processedBuffer = ShortArray(readBuffer.size)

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

                        wavWriter?.writePcm16(processedBuffer, readCount)

                        val rmsNorm = (sqrt(sumSquares / readCount.toDouble()) / 12000.0)
                            .toFloat()
                            .coerceIn(0.03f, 1.0f)
                        val elapsed = System.currentTimeMillis() - startTimeMs

                        initialBars.removeAt(0)
                        initialBars.add(rmsNorm)

                        _state.value = _state.value.copy(
                            elapsedMs = elapsed,
                            currentAmplitude = rmsNorm,
                            waveform = initialBars.toList(),
                            feedbackAlert = alert,
                            errorMessage = null
                        )
                    } else if (readCount < 0) {
                        _state.value = _state.value.copy(
                            errorMessage = "AudioRecord read error ($readCount)."
                        )
                        break
                    }
                }
            }

            outputFile
        }
    }

    suspend fun stopRecording(): CompletedRecording? {
        if (!_state.value.isRecording && audioRecord == null) return null

        val durationMs = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        recordJob?.cancel()
        recordJob?.join()
        recordJob = null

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
        runCatching { audioRecord?.stop() }
        releaseAudioEffects()
        runCatching { audioRecord?.release() }
        runCatching { wavWriter?.close() }
        audioRecord = null
        wavWriter = null
    }
}
