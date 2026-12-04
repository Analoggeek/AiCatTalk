package com.aicattalk.core.audio.dsp

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class FeatureExtractorTest {

    private val extractor = FeatureExtractorImpl()
    private val sampleRate = 16_000

    private fun tone(freq: Double, seconds: Double, amplitude: Double = 0.6): ShortArray {
        val n = (sampleRate * seconds).toInt()
        return ShortArray(n) { i ->
            (amplitude * 32767 * sin(2 * PI * freq * i / sampleRate)).toInt().toShort()
        }
    }

    private fun silence(seconds: Double) = ShortArray((sampleRate * seconds).toInt())

    @Test
    fun `pitch is detected within 5 percent for feline-range tones`() {
        // cat meow fundamentals live roughly 300-1200 Hz
        for (freq in listOf(300.0, 440.0, 700.0, 900.0, 1100.0)) {
            val features = extractor.extract(tone(freq, 0.4), sampleRate)
            val error = abs(features.fundamentalHz - freq) / freq
            assertThat(error).isLessThan(0.05)
        }
    }

    @Test
    fun `silence produces no pitch and near-zero energy`() {
        val features = extractor.extract(silence(0.5), sampleRate)
        assertThat(features.fundamentalHz).isEqualTo(0f)
        assertThat(features.rmsEnergy).isLessThan(0.01f)
        assertThat(features.burstCount).isEqualTo(0)
    }

    @Test
    fun `empty buffer is handled without crashing`() {
        val features = extractor.extract(ShortArray(0), sampleRate)
        assertThat(features.durationMs).isEqualTo(0)
        assertThat(features.mfcc).hasSize(13)
    }

    @Test
    fun `burst counter finds repeated pulses`() {
        val one = tone(600.0, 0.25)
        val gap = silence(0.12)
        // copyInto needs the destination array, not the repeat index.
        val signal = ShortArray(one.size * 3 + gap.size * 3).also { dest ->
            var pos = 0
            repeat(3) {
                one.copyInto(dest, pos); pos += one.size
                gap.copyInto(dest, pos); pos += gap.size
            }
        }
        val features = extractor.extract(signal, sampleRate)
        assertThat(features.burstCount).isEqualTo(3)
    }

    @Test
    fun `steady tone has low energy variation while pulses do not`() {
        val steady = extractor.extract(tone(250.0, 1.0), sampleRate)
        val pulses = extractor.extract(
            ShortArray(sampleRate) { i ->
                if ((i / 2000) % 2 == 0) tone(250.0, 0.125)[i % 2000] else 0
            },
            sampleRate
        )
        assertThat(steady.energyVariation).isLessThan(pulses.energyVariation)
    }

    @Test
    fun `duration is computed from the buffer size`() {
        val features = extractor.extract(tone(500.0, 1.5), sampleRate)
        assertThat(features.durationMs).isEqualTo(1500)
    }

    @Test
    fun `mfcc has 13 coefficients and a finite c0`() {
        val features = extractor.extract(tone(480.0, 0.5), sampleRate)
        assertThat(features.mfcc).hasSize(13)
        assertThat(features.mfcc.all { it.isFinite() }).isTrue()
    }

    @Test
    fun `spectral centroid rises with pitch`() {
        val low = extractor.extract(tone(300.0, 0.4), sampleRate)
        val high = extractor.extract(tone(1200.0, 0.4), sampleRate)
        assertThat(high.spectralCentroidHz).isGreaterThan(low.spectralCentroidHz)
    }

    @Test
    fun `white noise is unvoiced`() {
        val rnd = java.util.Random(7)
        val noise = ShortArray(sampleRate) { (rnd.nextDouble() * 2 - 1).let { v -> (v * 20000).toInt().toShort() } }
        val features = extractor.extract(noise, sampleRate)
        assertThat(features.voicedRatio).isLessThan(0.5f)
    }
}
