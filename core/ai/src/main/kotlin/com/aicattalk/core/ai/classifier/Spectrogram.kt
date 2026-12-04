package com.aicattalk.core.ai.classifier

import com.aicattalk.core.audio.dsp.Fft
import com.aicattalk.core.audio.dsp.MelFilterBank
import com.aicattalk.core.audio.dsp.Windows
import kotlin.math.ln

/**
 * Log-mel spectrogram front end matching the training notebook
 * (`tools/train_cat_classifier.py`):
 *
 *   mono @ 16 kHz → 25 ms Hann window, 10 ms hop → 64 mel banks (60–7800 Hz)
 *   → log → per-utterance mean/variance normalisation → 1×64×101×1 tensor.
 *
 * Keeping the Kotlin and Python implementations bit-aligned (same FFT size,
 * same mel scale, same normalisation) is why the bundled model can run
 * on-device. The unit test `SpectrogramTest` fixes the contract.
 */
class SpectrogramConfig(
    val sampleRate: Int = 16_000,
    val windowMs: Int = 25,
    val hopMs: Int = 10,
    val melBands: Int = 64,
    val frames: Int = 101,
    val fMinHz: Float = 60f,
    val fMaxHz: Float = 7800f
)

object Spectrogram {

    fun compute(samples: ShortArray, sourceRate: Int, config: SpectrogramConfig = SpectrogramConfig()): Array<FloatArray> {
        val resampled = if (sourceRate != config.sampleRate) resample(samples, sourceRate, config.sampleRate) else samples
        val floats = FloatArray(resampled.size) { resampled[it] / 32768f }

        var frameLen = (config.sampleRate * config.windowMs / 1000)
        require(frameLen > 0)
        var fftSize = 1
        while (fftSize < frameLen) fftSize = fftSize shl 1
        val hop = (config.sampleRate * config.hopMs / 1000).coerceAtLeast(1)
        val window = Windows.hann(frameLen)
        val mel = MelFilterBank(config.sampleRate, fftSize, config.melBands, config.fMinHz, config.fMaxHz)

        val out = Array(config.frames) { FloatArray(config.melBands) }
        val frame = FloatArray(fftSize)
        var produced = 0
        var offset = 0
        while (produced < config.frames) {
            if (offset + frameLen > floats.size) break
            java.util.Arrays.fill(frame, 0f)
            for (i in 0 until frameLen) frame[i] = floats[offset + i] * window[i]
            val power = Fft.powerSpectrum(frame)
            val logMel = mel.logEnergies(power)
            for (b in 0 until config.melBands) out[produced][b] = logMel[b]
            produced++
            offset += hop
        }
        // Normalise real frames, then pad the remainder with the post-normalisation
        // mean (0). Padding with the raw noise floor would give the network a
        // distribution it never sees in training.
        normaliseInPlace(out, produced)
        return out
    }

    /** Mean/variance normalisation over real frames only (never over padding). */
    private fun normaliseInPlace(spectrogram: Array<FloatArray>, realFrames: Int) {
        if (realFrames == 0) return
        // Padding rows already sit at 0, which is the post-normalisation mean.
        val bands = spectrogram[0].size
        val mean = DoubleArray(bands)
        for (f in 0 until realFrames) for (b in 0 until bands) mean[b] += spectrogram[f][b]
        for (b in 0 until bands) mean[b] /= realFrames
        val variance = DoubleArray(bands)
        for (f in 0 until realFrames) for (b in 0 until bands) {
            val d = spectrogram[f][b] - mean[b]
            variance[b] += d * d
        }
        for (b in 0 until bands) variance[b] = kotlin.math.sqrt(variance[b] / realFrames + 1e-6)
        for (f in 0 until realFrames) for (b in 0 until bands) {
            spectrogram[f][b] = ((spectrogram[f][b] - mean[b]) / variance[b]).toFloat().coerceIn(-5f, 5f)
        }
    }

    /** Linear-interpolation resampler (adequate for the 44.1k→16k mel path). */
    fun resample(samples: ShortArray, from: Int, to: Int): ShortArray {
        if (from == to || samples.isEmpty()) return samples
        val ratio = from.toDouble() / to
        val outLen = (samples.size / ratio).toInt().coerceAtLeast(1)
        val out = ShortArray(outLen)
        for (i in 0 until outLen) {
            val src = i * ratio
            val i0 = src.toInt().coerceIn(0, samples.size - 1)
            val i1 = (i0 + 1).coerceAtMost(samples.size - 1)
            val frac = (src - i0).toFloat()
            val v = samples[i0] * (1 - frac) + samples[i1] * frac
            out[i] = v.coerceIn(-32768f, 32767f).toInt().toShort()
        }
        return out
    }

    /** Utility for manual inspection of one frame (used by tests and debugging). */
    fun logMelFrame(samples: FloatArray, sampleRate: Int, bands: Int = 40): FloatArray {
        var fftSize = 1
        while (fftSize < samples.size) fftSize = fftSize shl 1
        val padded = FloatArray(fftSize)
        samples.copyInto(padded)
        val mel = MelFilterBank(sampleRate, fftSize, bands)
        return FloatArray(bands) { ln(mel.logEnergies(Fft.powerSpectrum(padded))[it].toDouble().toFloat() + 1f) }
    }
}
