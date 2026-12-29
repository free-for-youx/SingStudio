package com.singstudio.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.singstudio.app.domain.model.AudioRouteStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages Android audio routing and audio focus for the core SingStudio workflow:
 * 1. Music plays through a connected Bluetooth speaker (A2DP / LE Audio).
 * 2. Phone's built-in microphone independently captures singing voice.
 * 3. NEVER automatically routes microphone input back to the Bluetooth speaker.
 */
@Singleton
class AudioRoutingManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _routeStatus = MutableStateFlow(AudioRouteStatus())
    val routeStatus: StateFlow<AudioRouteStatus> = _routeStatus.asStateFlow()

    private var focusRequest: AudioFocusRequest? = null
    private var isMonitoringDevices = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshAudioRoute()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshAudioRoute()
        }
    }

    fun startMonitoring() {
        if (isMonitoringDevices) return
        audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        isMonitoringDevices = true
        refreshAudioRoute()
    }

    fun stopMonitoring() {
        if (!isMonitoringDevices) return
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        isMonitoringDevices = false
    }

    /**
     * Explicitly returns the phone's built-in microphone if present so we avoid
     * switching Bluetooth into low-quality bidirectional HFP/SCO call mode.
     */
    fun findPreferredBuiltInMic(): AudioDeviceInfo? {
        val inputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        return inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
    }

    fun refreshAudioRoute() {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val btA2dp = outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        val btBle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
        } else {
            null
        }
        val btSco = outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
        val wiredHeadset = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }

        val builtInMic = findPreferredBuiltInMic()

        val activeBt = btA2dp ?: btBle ?: btSco
        val status = when {
            activeBt != null -> {
                val productName = activeBt.productName?.toString()?.takeIf { it.isNotBlank() }
                    ?: "Bluetooth Speaker"
                val typeLabel = when (activeBt.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO (Call Profile)"
                    else -> "Bluetooth LE Audio"
                }
                val note = "Bluetooth audio adds latency (~80–250 ms) depending on the speaker and phone. " +
                    "SingStudio keeps recording on the phone's built-in mic and keeps Voice Monitoring OFF " +
                    "to prevent howling feedback."
                AudioRouteStatus(
                    outputDeviceName = productName,
                    isBluetoothOutputConnected = true,
                    outputTypeLabel = typeLabel,
                    inputDeviceName = builtInMic?.productName?.toString()?.takeIf { it.isNotBlank() }
                        ?: "Phone Microphone",
                    isUsingBuiltInMic = builtInMic != null,
                    bluetoothLimitationNote = note
                )
            }
            wiredHeadset != null -> {
                AudioRouteStatus(
                    outputDeviceName = wiredHeadset.productName?.toString()?.takeIf { it.isNotBlank() }
                        ?: "Wired Headphones",
                    isBluetoothOutputConnected = false,
                    outputTypeLabel = "Wired / USB Audio",
                    inputDeviceName = "Phone Microphone",
                    isUsingBuiltInMic = true,
                    bluetoothLimitationNote = "Wired headphones provide the lowest latency and best isolation from mic bleed."
                )
            }
            else -> {
                AudioRouteStatus(
                    outputDeviceName = "Phone Speaker",
                    isBluetoothOutputConnected = false,
                    outputTypeLabel = "Built-in Speaker",
                    inputDeviceName = "Phone Microphone",
                    isUsingBuiltInMic = true,
                    bluetoothLimitationNote = "No Bluetooth speaker connected. Lower speaker volume or connect a Bluetooth speaker/headphones to reduce bleed."
                )
            }
        }
        _routeStatus.value = status
    }

    /**
     * Request transient-exclusive or standard playback audio focus while keeping mode NORMAL
     * (never MODE_IN_COMMUNICATION when we want high-quality A2DP music output).
     */
    fun requestPlaybackAudioFocus(onFocusLost: () -> Unit = {}): Boolean {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                ) {
                    onFocusLost()
                }
            }
            .build()

        focusRequest = request
        val result = audioManager.requestAudioFocus(request)
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    fun abandonPlaybackAudioFocus() {
        focusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        focusRequest = null
    }
}
