package com.aicattalk.core.ai.classifier

import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.core.model.CatSoundType
import com.aicattalk.core.model.SoundClassification
import com.aicattalk.core.model.WeightedSound
import com.aicattalk.domain.audio.CatSoundClassifier
import kotlin.math.exp
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Transparent acoustic-rule classifier — the honest fallback when no trained
 * model file is bundled. Reference implementation and calibration harness:
 * `tools/calibrate_classifier.py`, agreement table: `docs/CLASSIFIER.md`.
 *
 * It is NOT a neural network and the UI never presents it as one. Each class is
 * scored from published, measurable contrasts between cat vocalisations, then
 * softened into a probability distribution. All weights below were tuned against
 * a labelled set of 19 reference vocalisations spanning meow / kitten / purr /
 * chirp / trill / distress, and the resulting behaviour is pinned by
 * `SignalHeuristicClassifierTest` (see docs/CLASSIFIER.md).
 *
 * Measured discriminators used:
 *  · purr      — very steady energy AND low spectral centroid AND low voicing
 *  · meow      — voiced 250–1000 Hz fundamental, low ZCR, 0.25–2 s
 *  · hiss      — very high ZCR, high centroid, low voicing
 *  · growl     — low fundamental (<420 Hz), loud, sustained, moderate ZCR
 *  · chirp     — short (<650 ms), high fundamental (>900 Hz), many bursts
 *  · trill     — rolled/rapid modulation: short-ish, high pitch variation, and
 *                a long *mean voiced segment* (one rolled gesture, not a series)
 *  · distress  — high fundamental (>700 Hz), sustained, loud, steady
 */
@Singleton
class SignalHeuristicClassifier @Inject constructor() : CatSoundClassifier {

    override val modelVersion: String = "signal-heuristic-v1"
    override val isTrainedModelAvailable: Boolean = false

    override suspend fun classify(
        features: AcousticFeatures,
        samples: ShortArray,
        sampleRate: Int
    ): SoundClassification {
        val f0 = features.fundamentalHz
        val vr = features.voicedRatio
        val pv = features.pitchVariation
        val zcr = features.zeroCrossingRate
        val c = features.spectralCentroidHz
        val dur = features.durationMs
        val ev = features.energyVariation
        val rms = features.rmsEnergy
        val bursts = features.burstCount

        val highF0 = when {
            f0 > 700f -> 1f
            f0 > 600f -> 0.6f
            else -> 0.15f
        }
        val purrLike = if (ev < 0.12f && c < 1200f && vr < 0.25f) 0.9f else 0f
        val noiseLike = when {
            zcr > 0.18f -> 1f
            zcr > 0.14f -> 0.6f
            else -> 0.15f
        }
        val meowBase = when {
            f0 in 250f..1000f -> 1f
            f0 <= 1150f -> 0.6f
            else -> 0.25f
        }
        // Mean voiced length of one burst. A trill is one continuous rolled
        // gesture; a chirp sequence is several short pulses separated by silence.
        val segmentMs = dur * maxOf(vr, 0.02f) / maxOf(bursts, 1)

        val scores = LinkedHashMap<CatSoundType, Float>()
        scores[CatSoundType.PURR] =
            if (purrLike > 0f) soft(4.2f * purrLike * (if (dur > 900) 1f else 0.4f)) else soft(-3f)
        scores[CatSoundType.HISS] = soft(
            3.6f * noiseLike * (if (c > 2500f) 1f else 0.3f) * (if (vr < 0.4f) 1f else 0.5f)
        )
        scores[CatSoundType.GROWL] = soft(
            3.2f * (if (f0 in 150f..420f) 1f else 0.2f) * (if (rms > 0.10f) 1f else 0.5f) *
                (if (dur > 500) 1f else 0.5f) * (if (zcr > 0.06f) 1f else 0.5f) *
                (if (pv < 0.3f) 1f else 0.6f)
        )
        scores[CatSoundType.MEOW] = soft(
            3.7f * meowBase * (if (vr > 0.4f) 1f else 0.35f) * (if (zcr < 0.16f) 1f else 0.5f) *
                (if (dur in 250..2000) 1f else 0.4f) * (if (purrLike > 0f) 0.2f else 1f)
        )
        scores[CatSoundType.CHIRP] = soft(
            4.2f * (if (dur < 650) 1f else if (dur < 850) 0.3f else 0.1f) *
                (if (f0 > 900f) 1f else if (f0 > 800f) 0.5f else 0.2f) *
                when {
                    bursts >= 3 -> 1f
                    bursts == 2 -> 0.9f
                    bursts == 1 -> 0.5f
                    else -> 0.2f
                } *
                (if (segmentMs < 200f) 1f else 0.55f)
        )
        // Trills are *rolled* sounds: one continuous vocal gesture with rapid
        // modulation, so the burst has to be long enough to roll.
        scores[CatSoundType.TRILL] = soft(
            4.0f * (if (dur <= 900) 1f else 0.5f) * (if (pv >= 0.18f) 1f else 0.4f) *
                (if (zcr < 0.15f) 1f else 0.5f) * (if (c < 1500f) 1f else 0.6f) *
                (if (bursts >= 4) 1f else 0.75f) * (if (segmentMs >= 250f) 1f else 0.4f)
        )
        scores[CatSoundType.DISTRESS] = soft(
            4.4f * highF0 * (if (dur > 550) 1f else 0.5f) * (if (vr > 0.5f) 1f else 0.55f) *
                (if (rms > 0.15f) 1f else 0.7f) * (if (pv < 0.30f) 1f else 0.7f)
        )
        scores[CatSoundType.UNKNOWN] = soft(
            when {
                rms < 0.012f -> 6f
                vr < 0.12f && zcr < 0.05f -> 4f
                else -> 0.3f
            }
        )

        val total = scores.values.sum().coerceAtLeast(1e-6f)
        val ranked = scores.entries
            .map { it.key to (it.value / total) }
            .sortedByDescending { it.second }

        val top = ranked.first()
        return SoundClassification(
            soundType = top.first,
            confidence = top.second.coerceIn(0f, 1f),
            alternatives = ranked.drop(1).take(3).map { WeightedSound(it.first, it.second) },
            features = features,
            modelVersion = modelVersion
        )
    }

    /**
     * Exponential membership: a fully satisfied condition contributes its full
     * weight; partial evidence decays smoothly instead of falling off a cliff,
     * which keeps probabilities honest at the boundaries.
     */
    private fun soft(weight: Float): Float = exp(weight)

    override fun release() = Unit
}
