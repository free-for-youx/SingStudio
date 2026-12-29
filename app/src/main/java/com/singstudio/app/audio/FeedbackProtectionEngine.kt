package com.singstudio.app.audio

import com.singstudio.app.domain.model.FeedbackAlertState
import com.singstudio.app.domain.model.FeedbackSeverity
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Protects against screeching/howling acoustic feedback using:
 * - RMS dBFS level monitoring
 * - Peak clipping detection
 * - High-energy tonal persistence check (characteristic of feedback loops)
 * - Automatic soft gain reduction and temporary auto-mute when critical
 *
 * NOTE: Software protection reduces howling risk, but does not guarantee complete echo removal
 * on all Android hardware. Physical device testing is always required.
 */
class FeedbackProtectionEngine {

    private var consecutiveHotFrames = 0
    private var consecutiveCriticalFrames = 0
    private var autoMuteFramesRemaining = 0
    private var currentGainMultiplier = 1.0f

    fun reset() {
        consecutiveHotFrames = 0
        consecutiveCriticalFrames = 0
        autoMuteFramesRemaining = 0
        currentGainMultiplier = 1.0f
    }

    fun processBuffer(
        samples: ShortArray,
        count: Int,
        enabled: Boolean,
        thresholdDbFs: Float
    ): FeedbackAlertState {
        if (count <= 0) {
            return FeedbackAlertState()
        }

        var sumSquares = 0.0
        var peak = 0
        var zeroCrossings = 0
        var prevSign = samples[0] >= 0

        for (i in 0 until count) {
            val s = samples[i].toInt()
            val a = abs(s)
            if (a > peak) peak = a
            sumSquares += s.toDouble() * s.toDouble()
            val sign = s >= 0
            if (sign != prevSign) {
                zeroCrossings++
                prevSign = sign
            }
        }

        val rms = sqrt(sumSquares / count.toDouble()) / 32768.0
        val dbFs = if (rms > 1e-6) (20.0 * log10(rms)).toFloat().coerceIn(-60f, 0f) else -60f
        val peakNormalized = peak / 32768f
        val zcrRatio = zeroCrossings.toFloat() / count.toFloat()

        if (!enabled) {
            currentGainMultiplier = 1.0f
            return FeedbackAlertState(
                isFeedbackDetected = false,
                severity = FeedbackSeverity.NONE,
                currentLevelDbFs = dbFs,
                appliedGainMultiplier = 1.0f,
                isAutoMuted = false,
                message = ""
            )
        }

        if (autoMuteFramesRemaining > 0) {
            autoMuteFramesRemaining--
            return FeedbackAlertState(
                isFeedbackDetected = true,
                severity = FeedbackSeverity.CRITICAL,
                currentLevelDbFs = dbFs,
                appliedGainMultiplier = 0.0f,
                isAutoMuted = true,
                message = "Feedback detected! Mic temporarily muted. Lower speaker volume or move phone away."
            )
        }

        val isClipping = peakNormalized >= 0.96f
        val isHot = dbFs >= thresholdDbFs
        // High-pitched screech tends to have elevated energy + sustained zero-crossing rate
        val isLikelyHowl = isHot && zcrRatio in 0.08f..0.48f

        if (isClipping || isLikelyHowl) {
            consecutiveHotFrames++
        } else {
            consecutiveHotFrames = (consecutiveHotFrames - 1).coerceAtLeast(0)
        }

        if (isClipping && dbFs >= -3.5f) {
            consecutiveCriticalFrames++
        } else {
            consecutiveCriticalFrames = (consecutiveCriticalFrames - 1).coerceAtLeast(0)
        }

        return when {
            consecutiveCriticalFrames >= 6 -> {
                // Trigger temporary soft-mute (~0.8s assuming ~25–40ms buffers)
                autoMuteFramesRemaining = 24
                consecutiveCriticalFrames = 0
                currentGainMultiplier = 0.25f
                FeedbackAlertState(
                    isFeedbackDetected = true,
                    severity = FeedbackSeverity.CRITICAL,
                    currentLevelDbFs = dbFs,
                    appliedGainMultiplier = 0.0f,
                    isAutoMuted = true,
                    message = "Critical feedback howling detected! Auto-muting mic briefly to protect ears."
                )
            }
            consecutiveHotFrames >= 5 -> {
                currentGainMultiplier = (currentGainMultiplier * 0.85f).coerceAtLeast(0.25f)
                FeedbackAlertState(
                    isFeedbackDetected = true,
                    severity = FeedbackSeverity.WARNING,
                    currentLevelDbFs = dbFs,
                    appliedGainMultiplier = currentGainMultiplier,
                    isAutoMuted = false,
                    message = "High input / possible feedback detected. Mic gain automatically reduced."
                )
            }
            else -> {
                // Slowly recover gain when signal returns to safe levels
                currentGainMultiplier = (currentGainMultiplier + 0.02f).coerceAtMost(1.0f)
                FeedbackAlertState(
                    isFeedbackDetected = false,
                    severity = FeedbackSeverity.NONE,
                    currentLevelDbFs = dbFs,
                    appliedGainMultiplier = currentGainMultiplier,
                    isAutoMuted = false,
                    message = ""
                )
            }
        }
    }
}
