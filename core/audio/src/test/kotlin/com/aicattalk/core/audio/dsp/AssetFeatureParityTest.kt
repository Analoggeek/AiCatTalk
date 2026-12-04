package com.aicattalk.core.audio.dsp

import com.aicattalk.core.audio.assets.WavLoader
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * Feature-extraction parity against the *real* asset bytes.
 *
 * The expected values below were produced by `tools/calibrate_classifier.py`
 * (the Python reference implementation). If the Kotlin extractor drifts, the
 * heuristic classifier's calibration is silently invalid — this test makes that
 * drift loud.
 */
class AssetFeatureParityTest {

    private val extractor = FeatureExtractorImpl()

    private fun asset(name: String): WavLoader.Decoded {
        // The test runs from the module directory in Gradle's JVM test task.
        val candidates = listOf(
            File("../app/src/main/assets/cat_sounds/$name"),
            File("app/src/main/assets/cat_sounds/$name")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Asset $name not found — run the test from the repository root")
        return WavLoader.decode(file.readBytes())
    }

    @Test
    fun `wav loader decodes the bundled pack`() {
        val decoded = asset("meow_short_1.wav")
        assertThat(decoded.sampleRate).isEqualTo(22_050)
        assertThat(decoded.samples).isNotEmpty()
        val peak = decoded.samples.maxOf { abs(it.toInt()) } / 32767f
        assertThat(peak).isAtLeast(0.8f)   // generated clips are peak-normalised
        assertThat(peak).isAtMost(1.0f)
    }

    @Test
    fun `meow features match the calibration reference`() {
        val decoded = asset("meow_short_1.wav")
        val f = extractor.extract(decoded.samples, decoded.sampleRate)
        val ref = REFERENCE.getValue("meow_short_1.wav")

        assertThat(f.durationMs).isEqualTo(ref.durationMs)
        assertThat(f.fundamentalHz).isWithin(tolerance(ref.pitchHz, 0.08f)).of(ref.pitchHz)
        assertThat(f.zeroCrossingRate).isWithin(0.05f).of(ref.zcr)
        assertThat(f.spectralCentroidHz).isWithin(400f).of(ref.centroidHz)
        assertThat(f.voicedRatio).isWithin(0.35f).of(ref.voicedRatio)
    }

    @Test
    fun `purr is steady with a low centroid`() {
        val decoded = asset("purr_happy_1.wav")
        val f = extractor.extract(decoded.samples, decoded.sampleRate)
        assertThat(f.energyVariation).isLessThan(0.2f)
        assertThat(f.spectralCentroidHz).isLessThan(1200f)
        assertThat(f.voicedRatio).isLessThan(0.3f)   // purr is a rough, not a "voiced" pitch
    }

    @Test
    fun `distress clip is high bright and sustained`() {
        val decoded = asset("distress_1.wav")
        val f = extractor.extract(decoded.samples, decoded.sampleRate)
        assertThat(f.fundamentalHz).isAtLeast(800f)
        assertThat(f.spectralCentroidHz).isAtLeast(1800f)
        assertThat(f.durationMs).isAtLeast(1200)
    }

    private fun tolerance(value: Float, fraction: Float): Float =
        (value * fraction).coerceAtLeast(1f)

    private data class Ref(
        val durationMs: Long,
        val pitchHz: Float,
        val zcr: Float,
        val centroidHz: Float,
        val voicedRatio: Float
    )

    private companion object {
        // Values from tools/calibrate_classifier.py over the same assets.
        val REFERENCE = mapOf(
            "meow_short_1.wav" to Ref(549L, 580f, 0.112f, 1013f, 1.00f),
            "meow_long_1.wav" to Ref(1449L, 538f, 0.102f, 1021f, 1.00f),
            "chirp_1.wav" to Ref(319L, 1225f, 0.093f, 1275f, 0.84f),
            "purr_happy_1.wav" to Ref(3000L, 1378f, 0.133f, 537f, 0.02f),
            "distress_1.wav" to Ref(1699L, 1103f, 0.224f, 2742f, 0.98f)
        )
    }
}
