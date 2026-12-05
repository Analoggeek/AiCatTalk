package com.aicattalk.domain.audio

import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.core.model.SoundClassification

/** Consumer of live microphone frames, used for waveform + VAD display. */
fun interface AudioFrameListener {
    fun onFrame(frame: ShortArray, rmsDb: Float, isSpeech: Boolean)
}

/** State emitted by a recorder while running. */
sealed interface RecordingEvent {
    data class Started(val sampleRate: Int) : RecordingEvent
    data class Progress(val elapsedMs: Long, val rmsDb: Float, val speechDetected: Boolean) : RecordingEvent
    data class Finished(val result: RecordingResult) : RecordingEvent
    data class Failed(val reason: RecordingFailure) : RecordingEvent
    data object AutoStoppedBySilence : RecordingEvent
}

enum class RecordingFailure { PERMISSION_DENIED, NO_MICROPHONE, INITIALIZATION_FAILED, INTERRUPTED, EMPTY_AUDIO, TOO_NOISY }

/** A finished capture: raw PCM16 mono at [sampleRate]. */
data class RecordingResult(
    val samples: ShortArray,
    val sampleRate: Int,
    val durationMs: Long
) {
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}

/** Thrown by recorder implementations after they have emitted [RecordingEvent.Failed]. */
class RecordingAbortedException(val failure: RecordingFailure) : RuntimeException(failure.name)

interface AudioRecorder {
    fun isRecording(): Boolean
    /**
     * Starts capture. Suspends until recording completes (manual stop, max
     * duration, or silence detection). Never records without the caller having
     * obtained RECORD_AUDIO permission and having shown a clear indicator.
     */
    suspend fun record(
        maxDurationMs: Long,
        silenceDetection: Boolean,
        silenceThresholdDb: Float,
        silenceTailMs: Int,
        onEvent: (RecordingEvent) -> Unit = {}
    ): RecordingResult

    fun stop()
    fun release()
}

interface AudioPlayer {
    /** Plays an asset; suspends until playback completes. Returns false on failure. */
    suspend fun playAsset(assetPath: String, volume: Float, speed: Float, pitchFactor: Float = 1f): Boolean
    suspend fun playFile(path: String, volume: Float, speed: Float = 1f): Boolean
    suspend fun playSequence(requests: List<PlaybackRequest>, volume: Float, speed: Float)
    fun stop()
    fun release()
}

data class PlaybackRequest(
    val assetPath: String,
    /** Silence after the clip, in ms — makes multi-part responses feel natural. */
    val trailingGapMs: Long = 180L,
    val pitchFactor: Float = 1f,
    val gainDb: Float = 0f
)

interface FeatureExtractor {
    fun extract(samples: ShortArray, sampleRate: Int): AcousticFeatures
}

interface CatSoundClassifier {
    val modelVersion: String
    /** True when a real trained model file is bundled and loaded. */
    val isTrainedModelAvailable: Boolean
    suspend fun classify(features: AcousticFeatures, samples: ShortArray, sampleRate: Int): SoundClassification
    fun release()
}
