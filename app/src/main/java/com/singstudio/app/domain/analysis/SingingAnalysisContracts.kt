package com.singstudio.app.domain.analysis

/**
 * Future Module: Singing Analysis Architecture
 *
 * IMPORTANT DESIGN CONSTRAINT:
 * Accurate pitch evaluation requires a known reference melody (MIDI/note sequence or
 * time-aligned F0 contour). Do NOT claim accurate singing evaluation from arbitrary
 * YouTube videos without a reliable reference melody.
 */

data class ReferenceNote(
    val startMs: Long,
    val endMs: Long,
    val midiNote: Int,
    val expectedHz: Float
)

data class ReferenceMelody(
    val id: String,
    val title: String,
    val notes: List<ReferenceNote>,
    val source: String
)

data class PitchDetectionResult(
    val timestampMs: Long,
    val detectedHz: Float?,
    val confidence: Float,
    val nearestMidiNote: Int?,
    val centsOffset: Float?
)

data class SingingPerformanceMetrics(
    val songTitle: String,
    val referenceMelodyId: String,
    val noteAccuracyPercent: Float,
    val pitchStabilityPercent: Float,
    val rhythmTimingPercent: Float,
    val overallScore: Float,
    val recordedAt: Long = System.currentTimeMillis()
)

interface PitchDetector {
    val isAvailable: Boolean
    fun analyzeFrame(pcmSamples: ShortArray, sampleRate: Int, timestampMs: Long): PitchDetectionResult
    fun reset()
}

interface NoteAccuracyEvaluator {
    fun evaluate(
        detectedPitchContour: List<PitchDetectionResult>,
        referenceMelody: ReferenceMelody
    ): SingingPerformanceMetrics
}

/**
 * Safe default implementation until a YIN/pYIN/CREPE pitch detection backend is plugged in.
 */
class NoOpPitchDetector : PitchDetector {
    override val isAvailable: Boolean = false

    override fun analyzeFrame(
        pcmSamples: ShortArray,
        sampleRate: Int,
        timestampMs: Long
    ): PitchDetectionResult = PitchDetectionResult(
        timestampMs = timestampMs,
        detectedHz = null,
        confidence = 0f,
        nearestMidiNote = null,
        centsOffset = null
    )

    override fun reset() = Unit
}
