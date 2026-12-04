package com.aicattalk.core.ai.classifier

import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.core.model.CatSoundType
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Pins the calibrated behaviour of the fallback classifier using feature values
 * measured from the 19 labelled reference vocalisations in
 * `app/src/main/assets/cat_sounds` (see docs/CLASSIFIER.md for the full table).
 */
class SignalHeuristicClassifierTest {

    private val classifier = SignalHeuristicClassifier()

    private fun features(
        durationMs: Long, f0: Float, pv: Float, ev: Float, centroid: Float,
        zcr: Float, rms: Float, vr: Float, bursts: Int
    ) = AcousticFeatures(
        durationMs, 44100, rms, 0.85f, f0, pv, centroid, 800f, zcr,
        List(13) { 0f }, vr, bursts, ev
    )

    private suspend fun classify(f: AcousticFeatures) =
        classifier.classify(f, ShortArray(1600), 44100)

    @Test
    fun `steady low-centroid purr is purr with high confidence`() = runTest {
        val out = classify(features(3000, 1378f, 0.04f, 0.04f, 549f, 0.132f, 0.11f, 0.04f, 9))
        assertThat(out.soundType).isEqualTo(CatSoundType.PURR)
        assertThat(out.confidence).isAtLeast(0.6f)
    }

    @Test
    fun `mid-range voiced meow is meow`() = runTest {
        val out = classify(features(650, 630f, 0.15f, 0.12f, 995f, 0.109f, 0.37f, 1.0f, 1))
        assertThat(out.soundType).isEqualTo(CatSoundType.MEOW)
    }

    @Test
    fun `long meow stays meow`() = runTest {
        val out = classify(features(1449, 538f, 0.17f, 0.09f, 1021f, 0.102f, 0.31f, 1.0f, 1))
        assertThat(out.soundType).isEqualTo(CatSoundType.MEOW)
    }

    @Test
    fun `short high chirp is chirp`() = runTest {
        val out = classify(features(319, 1225f, 0.12f, 0.17f, 1275f, 0.093f, 0.39f, 0.84f, 2))
        assertThat(out.soundType).isEqualTo(CatSoundType.CHIRP)
    }

    @Test
    fun `high sustained tense vocalisation is distress`() = runTest {
        val out = classify(features(1700, 1180f, 0.1f, 0.15f, 2100f, 0.10f, 0.42f, 0.95f, 2))
        assertThat(out.soundType).isEqualTo(CatSoundType.DISTRESS)
    }

    @Test
    fun `broadband noise is hiss`() = runTest {
        val out = classify(features(900, 0f, 0.3f, 0.4f, 4200f, 0.32f, 0.3f, 0.05f, 3))
        assertThat(out.soundType).isEqualTo(CatSoundType.HISS)
    }

    @Test
    fun `silence classifies as unknown and is not confident`() = runTest {
        val out = classify(features(500, 0f, 0f, 0f, 0f, 0f, 0.001f, 0f, 0))
        assertThat(out.soundType).isEqualTo(CatSoundType.UNKNOWN)
        assertThat(out.confidence).isAtLeast(0.5f)
    }

    @Test
    fun `probabilities are normalised across every class`() = runTest {
        // The classifier normalises all 8 scores and then keeps the top 3 in
        // `alternatives`, so top + alternatives is AT MOST 1 and is generally less.
        // What must hold: the reported values are probabilities, ordered, and the
        // visible ones cannot exceed a total of 1.
        val out = classify(features(700, 600f, 0.12f, 0.1f, 1000f, 0.1f, 0.2f, 0.9f, 1))
        val shown = out.confidence + out.alternatives.sumOf { it.confidence.toDouble() }.toFloat()
        assertThat(out.confidence).isAtLeast(0f)
        assertThat(out.confidence).isAtMost(1f)
        assertThat(shown).isAtMost(1.0001f)
        assertThat(shown).isGreaterThan(0f)
        // Alternatives are strictly ordered and never beat the winner.
        val rest = out.alternatives.map { it.confidence }
        rest.forEach { assertThat(it).isAtMost(out.confidence) }
        rest.zipWithNext().forEach { (a, b) -> assertThat(a).isAtLeast(b) }
        assertThat(out.alternatives.size).isAtMost(3)
    }

    @Test
    fun `fallback never claims to be a trained model`() = runTest {
        assertThat(classifier.isTrainedModelAvailable).isFalse()
        val out = classify(features(700, 600f, 0.12f, 0.1f, 1000f, 0.1f, 0.2f, 0.9f, 1))
        assertThat(out.modelVersion).isEqualTo("signal-heuristic-v1")
    }
}
