package com.aicattalk.core.model

import kotlinx.serialization.Serializable

/**
 * Acoustic fingerprints extracted from a cat recording by [com.aicattalk.core.audio].
 * All values are computed from real audio frames; nothing here is simulated.
 */
@Serializable
data class AcousticFeatures(
    val durationMs: Long,
    val sampleRate: Int,
    /** Root-mean-square energy, normalised 0..1 against full scale. */
    val rmsEnergy: Float,
    /** Peak amplitude 0..1. */
    val peakAmplitude: Float,
    /** Estimated fundamental frequency in Hz (autocorrelation), 0 if unvoiced. */
    val fundamentalHz: Float,
    /** Relative pitch movement (std-dev / mean of per-frame pitch), 0..1. */
    val pitchVariation: Float,
    /** Spectral centroid in Hz — "brightness" of the sound. */
    val spectralCentroidHz: Float,
    /** Spread of energy around the centroid, Hz. */
    val spectralBandwidthHz: Float,
    /** Fraction of frames crossing zero (noisiness). 0..1. */
    val zeroCrossingRate: Float,
    /** Mel-frequency cepstral coefficients averaged across voiced frames. */
    val mfcc: List<Float>,
    /** Fraction of analysed frames whose energy exceeded the voice-activity threshold. */
    val voicedRatio: Float,
    /** Estimated number of discrete vocal bursts (repetition pattern). */
    val burstCount: Int,
    /** Variance of short-term energy, useful to separate purr (steady) from meow (modulated). */
    val energyVariation: Float
) {
    /** Compact human-readable summary used in explanations. */
    fun summarize(): String = buildString {
        append("duration=${durationMs}ms, rms=%.2f, pitch=%.0fHz, centroid=%.0fHz, bursts=%d"
            .format(java.util.Locale.US, rmsEnergy, fundamentalHz, spectralCentroidHz, burstCount))
    }
}
