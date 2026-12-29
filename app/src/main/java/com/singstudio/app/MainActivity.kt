package com.singstudio.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.singstudio.app.audio.AudioRoutingManager
import com.singstudio.app.audio.LocalMediaPlayerController
import com.singstudio.app.audio.VocalRecorderEngine
import com.singstudio.app.core.theme.SingStudioTheme
import com.singstudio.app.domain.model.StudioSettings
import com.singstudio.app.domain.repository.SettingsRepository
import com.singstudio.app.ui.navigation.SingStudioNavHost
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var audioRoutingManager: AudioRoutingManager
    @Inject lateinit var localMediaPlayerController: LocalMediaPlayerController
    @Inject lateinit var vocalRecorderEngine: VocalRecorderEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by settingsRepository.settingsFlow.collectAsStateWithLifecycle(
                initialValue = StudioSettings()
            )
            SingStudioTheme(themeMode = settings.themeMode) {
                SingStudioNavHost()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        audioRoutingManager.startMonitoring()
    }

    override fun onStop() {
        super.onStop()
        audioRoutingManager.stopMonitoring()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            vocalRecorderEngine.release()
            localMediaPlayerController.release()
        }
    }
}
