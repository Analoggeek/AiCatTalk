package com.aicattalk.core.audio.dsp

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class AudioFiltersTest {

    @Test
    fun `dc offset is removed`() {
        val dc = ShortArray(4000) { 8000 }
        val cleaned = AudioFilters.removeDcOffset(dc)
        // steady state should be far closer to zero than the 8000 offset
        val tail = cleaned.copyOfRange(2000, cleaned.size)
        val avg = tail.sumOf { abs(it.toInt()) } / tail.size.toDouble()
        assertThat(avg).isLessThan(500.0)
    }

    @Test
    fun `rms in decibels is sane for full scale and silence`() {
        val full = ShortArray(1000) { if (it % 2 == 0) 32767 else -32768 }
        assertThat(AudioFilters.rmsDb(full)).isGreaterThan(-3f)
        assertThat(AudioFilters.rmsDb(ShortArray(1000))).isLessThan(-90f)
    }

    @Test
    fun `peak normalisation hits the requested target`() {
        val quiet = ShortArray(1000) { (3000 * kotlin.math.sin(it / 10.0)).toInt().toShort() }
        val normalised = AudioFilters.normalizePeak(quiet, 0.85f)
        val peak = normalised.maxOf { abs(it.toInt()) } / 32767f
        assertThat(peak).isGreaterThan(0.8f)
        assertThat(peak).isAtMost(0.86f)
    }

    @Test
    fun `normalisation leaves silence untouched`() {
        val silence = ShortArray(100)
        assertThat(AudioFilters.normalizePeak(silence)).isEqualTo(silence)
    }

    @Test
    fun `silence trimming removes dead air but keeps the signal`() {
        val signal = ShortArray(16000 * 2)
        for (i in 8000 until 16000) signal[i] = (10000 * kotlin.math.sin(i / 8.0)).toInt().toShort()
        val trimmed = AudioFilters.trimSilence(signal, 16000)
        assertThat(trimmed.size).isLessThan(signal.size)
        assertThat(trimmed.size).isGreaterThan(9000)
        assertThat(AudioFilters.rmsDb(trimmed)).isGreaterThan(-30f)
    }

    @Test
    fun `gain amplifies without hard clipping`() {
        val signal = ShortArray(1000) { 20000 }
        val boosted = AudioFilters.applyGain(signal, 6f)
        assertThat(boosted.all { it > 20000 }).isTrue()
        // soft clip keeps everything strictly inside the PCM range
        assertThat(boosted.none { it == Short.MAX_VALUE || it == Short.MIN_VALUE }).isTrue()
    }

    @Test
    fun `noise gate attenuates only quiet frames`() {
        val buffer = ShortArray(8820) { i -> if (i < 4410) 0 else 20000 }
        val gated = AudioFilters.noiseGate(buffer, 44100)
        assertThat(gated[0]).isEqualTo(0)
        assertThat(gated.last()).isGreaterThan(15000)
    }

    @Test
    fun `fade prevents clicks at the clip edges`() {
        val signal = ShortArray(1000) { 12000 }
        val faded = AudioFilters.fadeEdges(signal, 44100, 8)
        assertThat(abs(faded[0].toInt())).isLessThan(abs(faded[500].toInt()))
        assertThat(abs(faded.last().toInt())).isLessThan(abs(faded[500].toInt()))
    }
}
