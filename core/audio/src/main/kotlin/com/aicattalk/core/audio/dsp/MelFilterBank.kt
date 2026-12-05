package com.aicattalk.core.audio.dsp

import kotlin.math.ln

/**
 * Mel filter bank + DCT-II, the standard MFCC front end used by audio
 * classifiers. Implemented directly so features can be verified in unit tests
 * against known signals (e.g. pure tones landing in expected bins).
 */
class MelFilterBank(
    private val sampleRate: Int,
    private val fftSize: Int,
    private val filterCount: Int = 26,
    private val melLowHz: Float = 60f,
    private val melHighHz: Float = (sampleRate / 2).coerceAtMost(8000).toFloat()
) {
    private val binCount = fftSize / 2 + 1
    val filters: Array<FloatArray> = buildFilters()

    private fun hzToMel(hz: Float) = 2595f * (1f + hz / 700f).let { kotlin.math.log10(it) * 1f }
    private fun melToHz(mel: Float) = 700f * (Math.pow(10.0, (mel / 2595f).toDouble()).toFloat() - 1f)

    private fun buildFilters(): Array<FloatArray> {
        val lowMel = hzToMel(melLowHz)
        val highMel = hzToMel(melHighHz)
        val points = FloatArray(filterCount + 2) { i ->
            melToHz(lowMel + (highMel - lowMel) * i / (filterCount + 1))
        }
        return Array(filterCount) { m ->
            val f = FloatArray(binCount)
            val left = points[m]
            val center = points[m + 1]
            val right = points[m + 2]
            for (k in 0 until binCount) {
                val hz = k.toFloat() * sampleRate / fftSize
                f[k] = when {
                    hz <= left || hz >= right -> 0f
                    hz <= center -> (hz - left) / (center - left).coerceAtLeast(1e-6f)
                    else -> (right - hz) / (right - center).coerceAtLeast(1e-6f)
                }
            }
            f
        }
    }

    /** @return log mel energies, length [filterCount]. */
    fun logEnergies(powerSpectrum: FloatArray): FloatArray {
        val out = FloatArray(filterCount)
        for (m in 0 until filterCount) {
            var sum = 0f
            val f = filters[m]
            val limit = minOf(binCount, powerSpectrum.size)
            for (k in 0 until limit) sum += f[k] * powerSpectrum[k]
            out[m] = ln((sum + 1e-10f).toDouble()).toFloat()
        }
        return out
    }

    /** DCT-II of log energies, returning the first [coefficients] cepstral values. */
    fun mfcc(powerSpectrum: FloatArray, coefficients: Int = 13): FloatArray {
        val logMel = logEnergies(powerSpectrum)
        val out = FloatArray(coefficients)
        for (c in 0 until coefficients) {
            var sum = 0.0
            for (m in 0 until filterCount) {
                sum += logMel[m] * Math.cos(Math.PI * c * (m + 0.5) / filterCount)
            }
            out[c] = (sum / filterCount).toFloat()
        }
        // Cepstral mean is removed later by callers that average frames; c0 is kept
        // because loudness is informative for distress vs. purr separation.
        return out
    }
}
