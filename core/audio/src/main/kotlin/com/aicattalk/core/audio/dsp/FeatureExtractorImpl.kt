package com.aicattalk.core.audio.dsp

import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.domain.audio.FeatureExtractor
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Extracts the acoustic feature vector used by both the trained classifier
 * (mel spectrogram path) and the explainable rule engine.
 *
 * All measurements come from the actual PCM buffer. Frame size is 32 ms with
 * 50 % overlap — long enough to resolve a 300 Hz cat fundamental, short enough
 * to track the fast pitch sweeps typical of meows and trills.
 */
class FeatureExtractorImpl(
    private val frameMs: Int,
    private val hopRatio: Float,
    private val mfccCount: Int
) : FeatureExtractor {

    /**
     * Dagger entry point. The tunables above must NOT have default values in the
     * injected constructor: a default argument is not a binding, so Dagger reports
     * "cannot be provided without an @Inject constructor". They are supplied here.
     */
    @Inject constructor() : this(frameMs = 32, hopRatio = 0.5f, mfccCount = 13)

    override fun extract(samples: ShortArray, sampleRate: Int): AcousticFeatures {
        val total = samples.size
        if (total == 0) {
            return AcousticFeatures(0, sampleRate, 0f, 0f, 0f, 0f, 0f, 0f, 0f, List(mfccCount) { 0f }, 0f, 0, 0f)
        }

        val floats = FloatArray(total) { samples[it] / 32768f }
        var peak = 0f
        var sumSq = 0.0
        for (v in floats) {
            if (abs(v) > peak) peak = abs(v)
            sumSq += v * v
        }
        val rms = sqrt(sumSq / total).toFloat()

        var fftSize = 1
        val frameLen = (sampleRate * frameMs / 1000).coerceAtLeast(128)
        while (fftSize < frameLen) fftSize = fftSize shl 1
        val hop = (frameLen * hopRatio).toInt().coerceAtLeast(1)
        val window = Windows.hann(frameLen)
        val mel = MelFilterBank(sampleRate, fftSize)

        // --- frame-wise analysis ---
        val frameEnergies = ArrayList<Float>(64)
        val framePitch = ArrayList<Float>(64)
        val frameCentroid = ArrayList<Float>(64)
        val frameZcr = ArrayList<Float>(64)
        val mfccAccum = DoubleArray(mfccCount)
        var mfccFrames = 0
        var centroidAccum = 0.0
        var bandwidthAccum = 0.0
        var zeroCrossAccum = 0.0

        val frame = FloatArray(fftSize)
        var voicedFrames = 0
        var frames = 0

        var start = 0
        while (start + frameLen <= total) {
            frames++
            for (i in 0 until frameLen) frame[i] = floats[start + i] * window[i]
            for (i in frameLen until fftSize) frame[i] = 0f

            // energy
            var e = 0.0
            for (i in 0 until frameLen) e += (floats[start + i]).toDouble() * floats[start + i]
            val frameRms = sqrt(e / frameLen).toFloat()
            frameEnergies.add(frameRms)

            // zero-crossing rate
            var zc = 0
            for (i in 1 until frameLen) {
                if ((floats[start + i - 1] >= 0 && floats[start + i] < 0) ||
                    (floats[start + i - 1] < 0 && floats[start + i] >= 0)
                ) zc++
            }
            val zcr = zc.toFloat() / frameLen
            zeroCrossAccum += zcr

            val spectrum = Fft.powerSpectrum(frame)
            // centroid + bandwidth
            var num = 0.0
            var den = 0.0
            for (k in spectrum.indices) {
                val hz = k.toFloat() * sampleRate / fftSize
                num += hz * spectrum[k]
                den += spectrum[k]
            }
            val centroid = if (den > 1e-9) (num / den).toFloat() else 0f
            var spread = 0.0
            if (den > 1e-9) {
                for (k in spectrum.indices) {
                    val hz = k.toFloat() * sampleRate / fftSize
                    val d = hz - centroid
                    spread += d * d * spectrum[k]
                }
                spread /= den
            }
            centroidAccum += centroid
            bandwidthAccum += sqrt(spread)

            // pitch via autocorrelation on the raw (un-windowed) frame
            val pitch = estimatePitch(floats, start, frameLen, sampleRate)
            framePitch.add(pitch)
            frameCentroid.add(centroid)
            frameZcr.add(zcr)

            if (frameRms > ENERGY_GATE && pitch > 0f) {
                voicedFrames++
                val coeffs = mel.mfcc(spectrum, mfccCount)
                for (c in 0 until mfccCount) mfccAccum[c] += coeffs[c].toDouble()
                mfccFrames++
            }
            start += hop
        }

        if (frames == 0) { // buffer shorter than one frame: still useful
            frames = 1
            frameEnergies.add(rms)
        }

        val voicedPitches = framePitch.filter { it > 0f }
        val fundamental = if (voicedPitches.isEmpty()) 0f else median(voicedPitches)
        val pitchVariation = if (voicedPitches.size < 2) 0f else {
            val mean = voicedPitches.average().toFloat()
            val variance = voicedPitches.sumOf { ((it - mean) * (it - mean)).toDouble() } / voicedPitches.size
            (sqrt(variance) / mean.coerceAtLeast(1f)).toFloat().coerceIn(0f, 1f)
        }

        val meanEnergy = frameEnergies.average().toFloat()
        val energyVar = if (frameEnergies.size < 2) 0f else {
            frameEnergies.sumOf { ((it - meanEnergy) * (it - meanEnergy)).toDouble() } / frameEnergies.size
        }.toFloat().coerceIn(0f, 1f)

        return AcousticFeatures(
            durationMs = total.toLong() * 1000L / sampleRate,
            sampleRate = sampleRate,
            rmsEnergy = rms.coerceIn(0f, 1f),
            peakAmplitude = peak.coerceIn(0f, 1f),
            fundamentalHz = fundamental,
            pitchVariation = pitchVariation,
            spectralCentroidHz = (centroidAccum / frames).toFloat(),
            spectralBandwidthHz = (bandwidthAccum / frames).toFloat(),
            zeroCrossingRate = (zeroCrossAccum / frames).toFloat().coerceIn(0f, 1f),
            mfcc = if (mfccFrames > 0) List(mfccCount) { (mfccAccum[it] / mfccFrames).toFloat() } else List(mfccCount) { 0f },
            voicedRatio = (voicedFrames.toFloat() / frames).coerceIn(0f, 1f),
            burstCount = countBursts(frameEnergies),
            energyVariation = energyVar
        )
    }

    /**
     * Normalised-autocorrelation pitch detector tuned for the feline range.
     *
     * Octave errors are the classic failure mode of naive autocorrelation — a
     * 440 Hz tone gets reported as 220 Hz because the 2× lag correlates just as
     * strongly. We therefore find the global maximum, then take the **first**
     * local peak that reaches 90 % of it: the shortest lag that still explains
     * the waveform, which is the true fundamental.
     *
     * Returns 0 for unvoiced (noise-like) or out-of-range signals, so purrs and
     * hisses do not receive an invented pitch.
     */
    fun estimatePitch(signal: FloatArray, offset: Int, length: Int, sampleRate: Int): Float {
        val minLag = (sampleRate / MAX_F0).toInt().coerceAtLeast(2)
        val maxLag = (sampleRate / MIN_F0).toInt().coerceAtMost(length / 2)
        if (maxLag <= minLag) return 0f

        var energy = 0.0
        for (i in 0 until length) energy += signal[offset + i].toDouble() * signal[offset + i]
        if (energy / length < 1e-5) return 0f

        val scores = FloatArray(maxLag - minLag + 1)
        var maxScore = 0f
        for (lag in minLag..maxLag) {
            var sum = 0.0
            var normA = 0.0
            var normB = 0.0
            val n = length - lag
            for (i in 0 until n) {
                val a = signal[offset + i]
                val b = signal[offset + i + lag]
                sum += a.toDouble() * b
                normA += a.toDouble() * a
                normB += b.toDouble() * b
            }
            val score = if (normA <= 1e-9 || normB <= 1e-9) 0f
            else (sum / sqrt(normA * normB)).toFloat()
            scores[lag - minLag] = score
            if (score > maxScore) maxScore = score
        }

        if (maxScore < VOICING_THRESHOLD) return 0f

        val threshold = maxScore * PEAK_FRACTION
        for (idx in scores.indices) {
            if (scores[idx] < threshold) continue
            val prev = if (idx > 0) scores[idx - 1] else 0f
            val next = if (idx + 1 < scores.size) scores[idx + 1] else 0f
            if (scores[idx] >= prev && scores[idx] >= next) {
                val lag = minLag + idx
                val f0 = sampleRate.toFloat() / lag
                return if (f0 in MIN_F0..MAX_F0) f0 else 0f
            }
        }
        return 0f
    }

    /** Counts distinct energy bursts — captures the "meow-meow-meow" repetition pattern. */
    private fun countBursts(energies: List<Float>): Int {
        if (energies.isEmpty()) return 0
        val max = energies.max()
        if (max <= ENERGY_GATE) return 0
        val threshold = max * 0.42f
        var count = 0
        var inBurst = false
        var belowRun = 0
        for (e in energies) {
            if (e >= threshold) {
                if (!inBurst) { count++; inBurst = true }
                belowRun = 0
            } else {
                belowRun++
                // require 2 consecutive quiet frames (~32 ms) so a dip inside a meow doesn't count
                if (inBurst && belowRun >= 2) inBurst = false
            }
        }
        return count
    }

    private fun median(values: List<Float>): Float {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2f else sorted[mid]
    }

    companion object {
        const val MIN_F0 = 180f   // Hz — below this is usually rumble/growl harmonics
        const val MAX_F0 = 1400f  // Hz — above this is mostly kitten harmonics
        const val VOICING_THRESHOLD = 0.32f
        /** A lag peak must reach this fraction of the global maximum to count. */
        const val PEAK_FRACTION = 0.90f
        const val ENERGY_GATE = 0.012f
    }
}
