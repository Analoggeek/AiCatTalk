package com.aicattalk.core.audio.dsp

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class FftTest {

    @Test
    fun `fft of a pure cosine has a single dominant bin`() {
        val n = 1024
        val bin = 40
        val signal = FloatArray(n) { cos(2.0 * PI * bin * it / n).toFloat() }
        val spectrum = Fft.powerSpectrum(signal)
        val peak = spectrum.indices.maxByOrNull { spectrum[it] }
        assertThat(peak).isEqualTo(bin)
        // energy is concentrated: peak bin holds most of the total
        val total = spectrum.sum()
        assertThat(spectrum[bin] / total).isGreaterThan(0.4f)
    }

    @Test
    fun `fft is linear - sum of tones shows two peaks`() {
        val n = 512
        val a = FloatArray(n) { sin(2.0 * PI * 12 * it / n).toFloat() }
        val b = FloatArray(n) { sin(2.0 * PI * 77 * it / n).toFloat() }
        val spectrum = Fft.powerSpectrum(FloatArray(n) { a[it] + b[it] })
        val topTwo = spectrum.indices.sortedByDescending { spectrum[it] }.take(2).toSet()
        assertThat(topTwo).containsExactly(12, 77)
    }

    @Test
    fun `dc signal puts all energy in bin zero`() {
        val spectrum = Fft.powerSpectrum(FloatArray(256) { 1f })
        assertThat(spectrum[0]).isGreaterThan(spectrum.drop(1).sum())
    }

    @Test
    fun `zero signal yields zero spectrum`() {
        val spectrum = Fft.powerSpectrum(FloatArray(128))
        assertThat(spectrum.all { it == 0f }).isTrue()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non power of two size is rejected`() {
        val re = FloatArray(100)
        val im = FloatArray(100)
        Fft.transform(re, im)
    }
}
