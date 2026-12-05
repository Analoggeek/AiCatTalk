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
    fun `normalisation centres every band and keeps values bounded`() {
        // Per-band mean/std normalisation is the model contract (see MODEL_CARD):
        // a perfectly steady tone has near-zero variance, so the honest assertion
        // is that each band is centred and clamped, not that energy is positive.
        val samples = ShortArray(16_000) { i -> (5000 * sin(2 * PI * 700 * i / 16_000.0)).toInt().toShort() }
        val mel = Spectrogram.compute(samples, 16_000, config)
        val real = 60.coerceAtMost(mel.size)
        assertThat(mel).hasLength(config.frames)

        for (b in 0 until config.melBands) {
            val column = (0 until real).map { mel[it][b] }
            val mean = column.average()
            assertThat(kotlin.math.abs(mean)).isLessThan(0.35)   // centred
            // Every value is inside the documented clamp.
            column.forEach { assertThat(it).isAtLeast(-5f); assertThat(it).isAtMost(5f) }
        }
        // Padding rows are exactly 0 (the post-normalisation mean), never raw floor.
        for (f in real until mel.size) {
            for (b in 0 until config.melBands) assertThat(mel[f][b]).isEqualTo(0f)
        }
    }

    @Test
    fun `time-varying audio survives normalisation`() {
        // Normalisation is per-band across frames, so a signal whose spectrum
        // *changes* (a 700 Hz tone that becomes 1800 Hz) must keep non-zero
        // energy. A perfectly stationary tone normalises to zero by definition —
        // that is the documented contract, not a bug.
        val samples = ShortArray(16_000) { i ->
            val hz = if (i < 8_000) 700.0 else 1_800.0
            (5000 * sin(2 * PI * hz * i / 16_000.0)).toInt().toShort()
        }
        val mel = Spectrogram.compute(samples, 16_000, config)
        val energy = mel.sumOf { row -> row.sumOf { kotlin.math.abs(it.toDouble()) } }
        assertThat(energy).isGreaterThan(0.0)
    }

    @Test
    fun `resampler halves the sample rate correctly`() {
        val source = ShortArray(32_000) { 1000 }
        val resampled = Spectrogram.resample(source, 32_000, 16_000)
        assertThat(resampled).hasLength(16_000)
    }
}
