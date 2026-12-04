package com.aicattalk.core.audio.dsp

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** Cheap, allocation-free DSP helpers used by recording and analysis. */
object AudioFilters {

    /**
     * One-pole DC blocker at ~40 Hz. Removes the DC offset that many phone
     * microphones introduce, which would otherwise inflate RMS and ZCR.
     */
    fun removeDcOffset(samples: ShortArray): ShortArray {
        val out = ShortArray(samples.size)
        var prevIn = 0f
        var prevOut = 0f
        val r = 0.995f
        for (i in samples.indices) {
            val x = samples[i].toFloat()
            val y = x - prevIn + r * prevOut
            prevIn = x
            prevOut = y
            out[i] = y.coerceIn(-32768f, 32767f).toInt().toShort()
        }
        return out
    }

    /**
     * Smooth noise gate. Frames quieter than [floorDb] are attenuated by
     * [attenuationDb] instead of being zeroed, so purrs (low but real) survive.
     */
    fun noiseGate(samples: ShortArray, sampleRate: Int, floorDb: Float = -52f, attenuationDb: Float = 12f): ShortArray {
        val frame = (sampleRate * 0.02f).toInt().coerceAtLeast(64)
        val out = samples.copyOf()
        val scale = Math.pow(10.0, -attenuationDb / 20.0).toFloat()
        var i = 0
        while (i < out.size) {
            val end = minOf(i + frame, out.size)
            var sum = 0.0
            for (k in i until end) sum += out[k].toDouble() * out[k]
            val rms = sqrt(sum / (end - i)).toFloat()
            val db = 20f * kotlin.math.log10((rms / 32768f).coerceAtLeast(1e-7f))
            if (db < floorDb) {
                for (k in i until end) out[k] = (out[k] * scale).toInt().toShort()
            }
            i = end
        }
        return out
    }

    /** Peak-normalises to [targetPeak] (0..1 of full scale). No-op on silence. */
    fun normalizePeak(samples: ShortArray, targetPeak: Float = 0.85f): ShortArray {
        var peak = 0
        for (s in samples) { val a = abs(s.toInt()); if (a > peak) peak = a }
        if (peak < 64) return samples
        val gain = (targetPeak * 32767f) / peak
        if (gain in 0.95f..1.05f) return samples
        return ShortArray(samples.size) { (samples[it] * gain).coerceIn(-32768f, 32767f).toInt().toShort() }
    }

    /** RMS in dBFS for a buffer. */
    fun rmsDb(samples: ShortArray): Float {
        if (samples.isEmpty()) return -96f
        var sum = 0.0
        for (s in samples) sum += s.toDouble() * s
        val rms = sqrt(sum / samples.size).toFloat()
        return 20f * kotlin.math.log10((rms / 32768f).coerceAtLeast(1e-7f))
    }

    /**
     * Trailing-silence trimmer: returns the sub-range that contains signal,
     * padded by [paddingMs]. Used to cut dead air before classification.
     */
    fun trimSilence(samples: ShortArray, sampleRate: Int, thresholdDb: Float = -42f, paddingMs: Int = 120): ShortArray {
        if (samples.isEmpty()) return samples
        val win = (sampleRate * 0.02f).toInt().coerceAtLeast(64)
        var first = -1
        var last = -1
        var i = 0
        while (i < samples.size) {
            val end = minOf(i + win, samples.size)
            val db = rmsDb(samples.copyOfRange(i, end))
            if (db > thresholdDb) { if (first < 0) first = i; last = end }
            i = end
        }
        if (first < 0) return samples
        val pad = sampleRate * paddingMs / 1000
        return samples.copyOfRange((first - pad).coerceAtLeast(0), (last + pad).coerceAtMost(samples.size))
    }

    /** Boosts [sampleRate] float sample by a dB amount, with soft clipping. */
    fun applyGain(samples: ShortArray, gainDb: Float): ShortArray {
        if (gainDb == 0f) return samples
        val g = Math.pow(10.0, gainDb / 20.0)
        return ShortArray(samples.size) {
            val v = samples[it] * g
            // tanh-style soft clip keeps transients smooth (no harsh distortion)
            if (v > 32767.0 || v < -32768.0) (32767.0 * kotlin.math.tanh(v / 32767.0)).toInt().toShort()
            else v.toInt().toShort()
        }
    }

    /** Simple exponential moving average on a decibel value, for smooth meters. */
    fun smoothDb(previous: Float, current: Float, alpha: Float = 0.35f): Float =
        previous + alpha * (current - previous)

    /** Generates a fade in/out envelope to avoid clicks on trimmed clips. */
    fun fadeEdges(samples: ShortArray, sampleRate: Int, fadeMs: Int = 8): ShortArray {
        val n = (sampleRate * fadeMs / 1000).coerceAtMost(samples.size / 2)
        if (n <= 0) return samples
        val out = samples.copyOf()
        for (i in 0 until n) {
            val env = exp(-5.0 * (1.0 - i.toDouble() / n)).toFloat().coerceIn(0f, 1f)
            out[i] = (out[i] * env).toInt().toShort()
            out[out.size - 1 - i] = (out[out.size - 1 - i] * env).toInt().toShort()
        }
        return out
    }
}
