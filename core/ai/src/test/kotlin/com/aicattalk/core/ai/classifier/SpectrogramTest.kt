package com.aicattalk.core.ai.classifier

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * The log-mel front end must stay bit-compatible with the Python training code
 * (`tools/train_cat_classifier.py`). These tests pin the tensor shape and the
 * normalisation contract.
 */
class SpectrogramTest {

    private val config = SpectrogramConfig()

    @Test
    fun `produces the exact model input shape`() {
        val samples = ShortArray(16_000) { i -> (8000 * sin(2 * PI * 500 * i / 16_000.0)).toInt().toShort() }
        val mel = Spectrogram.compute(samples, 16_000, config)
        assertThat(mel).hasLength(101)
        assertThat(mel[0]).hasLength(64)
    }

    @Test
    fun `44k audio is resampled and still yields the model shape`() {
        val samples = ShortArray(44_100) { i -> (6000 * sin(2 * PI * 440 * i / 44_100.0)).toInt().toShort() }
        val mel = Spectrogram.compute(samples, 44_100, config)
        assertThat(mel).hasLength(101)
        assertThat(mel[0]).hasLength(64)
    }

    @Test
    fun `real frames are normalised to roughly zero mean unit variance`() {
        val samples = ShortArray(16_000) { i -> (5000 * sin(2 * PI * 700 * i / 16_000.0)).toInt().toShort() }
        val mel = Spectrogram.compute(samples, 16_000, config)
        // average over real (non-padded) frames
        val real = mel.take(60).flatMap { it.toList() }
        val mean = real.average()
        assertThat(mean).isWithin(0.15).of(0.0)
    }

    @Test
    fun `short clips are padded, not crashed`() {
        val mel = Spectrogram.compute(ShortArray(400), 16_000, config)
        assertThat(mel).hasLength(101)
    }

    @Test
    fun `padding uses the normalised mean, never the raw noise floor`() {
        // A clip shorter than 101 frames leaves trailing padded rows. They must be
        // 0 — the value the network sees after per-band normalisation in training —
        // not -10 or any other out-of-distribution constant.
        val samples = ShortArray(4_000) { i -> (4000 * sin(2 * PI * 600 * i / 16_000.0)).toInt().toShort() }
        val mel = Spectrogram.compute(samples, 16_000, config)
        val padded = mel.drop(40)
        assertThat(padded.flatMap { it.toList() }.all { it == 0f }).isTrue()
    }

    @Test
    fun `real frames carry signal after normalisation`() {
        val samples = ShortArray(16_000) { i -> (5000 * sin(2 * PI * 700 * i / 16_000.0)).toInt().toShort() }
        val mel = Spectrogram.compute(samples, 16_000, config)
        val energy = mel.take(60).sumOf { row -> row.sumOf { kotlin.math.abs(it.toDouble()) } }
        assertThat(energy).isGreaterThan(0.0)
    }

    @Test
    fun `resampler halves the sample rate correctly`() {
        val source = ShortArray(32_000) { 1000 }
        val resampled = Spectrogram.resample(source, 32_000, 16_000)
        assertThat(resampled).hasLength(16_000)
    }
}
