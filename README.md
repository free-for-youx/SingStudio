# SingStudio — Smart Singing Practice Android App

Modern Android singing practice application built with **Kotlin**, **Jetpack Compose (Material 3)**, **MVVM + Clean Architecture**, **Hilt**, **Room**, **DataStore**, **Media3 ExoPlayer**, **Android AudioRecord**, and the **official YouTube IFrame Player API**.

## Key Features Implemented

- **5-Tab Studio Navigation:** Home, Library, Practice, Recordings, Settings
- **Local Music & Video Library:** Import MP3, WAV, MP4 (and other SAF-supported media), search, favorite, organize into playlists, and remember recently played tracks
- **Permitted YouTube Playback:** Embeds videos exclusively via the official YouTube IFrame Player API (`https://www.youtube.com/iframe_api`) with optional YouTube Data API v3 search using a user-supplied key in Settings. **Zero unauthorized downloading or audio extraction.**
- **Bluetooth Speaker + Independent Phone Mic Recording:**
  - Plays music through a connected Bluetooth speaker (A2DP / LE Audio).
  - Explicitly prefers the phone's built-in microphone (`AudioDeviceInfo.TYPE_BUILTIN_MIC`) so recording stays independent and Bluetooth does not degrade to HFP/SCO call quality.
  - **Voice Monitoring is OFF by default** and never automatically routed back to the Bluetooth speaker.
- **Audio Feedback Protection:**
  - Attaches hardware `AcousticEchoCanceler` (AEC), `NoiseSuppressor` (NS), and optional `AutomaticGainControl` (AGC) when supported.
  - Real-time RMS dBFS & zero-crossing howling detector automatically reduces gain or temporarily soft-mutes the mic and alerts the user.
  - Note: AEC reduces echo but does not guarantee 100% echo removal across all Android hardware. Test on physical devices.
- **Vocal Recording Studio:** Saves 44.1 kHz 16-bit mono PCM **WAV** files, live waveform visualizer, timer, multiple takes per song, rename, delete, playback via Media3, and WAV export via SAF.
- **Synchronized Lyrics (.LRC):** Import `.lrc` files with real-time line highlighting and adjustable font size.
- **Future Singing Analysis Architecture:** Clean contracts in `domain/analysis/SingingAnalysisContracts.kt` (`PitchDetector`, `NoteAccuracyEvaluator`, `ReferenceMelody`, `SingingPerformanceMetrics`) designed to evaluate only against known reference melodies.

## Project Structure

```
SingStudio/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle/libs.versions.toml
└── app/src/main/
    ├── AndroidManifest.xml
    └── java/com/singstudio/app/
        ├── SingStudioApp.kt
        ├── MainActivity.kt
        ├── core/
        │   ├── theme/ (Color.kt, Theme.kt)
        │   └── util/ (StudioUtils.kt)
        ├── di/ (AppModules.kt)
        ├── domain/
        │   ├── model/ (Models.kt)
        │   ├── repository/ (Repositories.kt)
        │   └── analysis/ (SingingAnalysisContracts.kt)
        ├── data/
        │   ├── local/db/ (Entities.kt, Daos.kt, SingStudioDatabase.kt)
        │   ├── local/preferences/ (StudioPreferencesDataStore.kt)
        │   ├── remote/ (YouTubeSearchService.kt)
        │   └── repository/ (RepositoryImpls.kt)
        ├── audio/
        │   ├── WavFileWriter.kt
        │   ├── AudioRoutingManager.kt
        │   ├── FeedbackProtectionEngine.kt
        │   ├── VocalRecorderEngine.kt
        │   └── LocalMediaPlayerController.kt
        └── ui/
            ├── navigation/ (SingStudioNavGraph.kt)
            ├── components/ (StudioComponents.kt, YouTubeIFramePlayer.kt, MediaCards.kt)
            ├── home/ (HomeScreen.kt, HomeViewModel.kt)
            ├── library/ (LibraryScreen.kt, LibraryViewModel.kt)
            ├── practice/ (PracticeScreen.kt, PracticeViewModel.kt)
            ├── recordings/ (RecordingsScreen.kt, RecordingsViewModel.kt)
            └── settings/ (SettingsScreen.kt, SettingsViewModel.kt)
```

## Opening & Running in Android Studio

1. Open `/home/antigravity/SingStudio` (or copy the folder to your workstation) in **Android Studio** (Ladybug or newer recommended).
2. Let Android Studio sync Gradle using the included `gradle/libs.versions.toml` catalog.
3. Run on a **physical Android device (API 26+)** to test real Bluetooth speaker output, built-in microphone capture, hardware AEC/NS availability, and feedback protection behavior.
4. *(Optional)* In **Settings → YouTube Integration**, add your own YouTube Data API v3 key to enable keyword search inside the Library's YouTube tab.
