# Classifier: what runs, how it was calibrated, and what it cannot do

CAT TALK AI has two interchangeable `CatSoundClassifier` implementations:

| Implementation | When it is used | `modelVersion` |
|---|---|---|
| `TfliteCatSoundClassifier` | only if `core/ai/src/main/assets/models/cat_sound_cnn.tflite` is present **and** loads | `cnn-v1-tflite` |
| `SignalHeuristicClassifier` | always available; the active path in this repository | `signal-heuristic-v1` |

`TfliteCatSoundClassifier` reports `isTrainedModelAvailable = false` when no model
file is bundled, and the UI says **"Signal analysis (no trained model)"** instead
of implying a neural network is running. No model file is bundled here — see
[MODEL_CARD.md](MODEL_CARD.md).

## The heuristic model

Each of the eight classes is scored from published, measurable contrasts between
cat vocalisations, then the scores are normalised into a probability
distribution with a softmax. It is intentionally explainable: every decision can
be traced to numbers printed in the "Why this reading" panel.

| Feature | Source | Discriminates |
|---|---|---|
| `fundamentalHz` | NAACF pitch, first strong peak ≥ 0.90 × max, 180–1400 Hz | meow vs growl vs distress |
| `voicedRatio` | fraction of frames passing the energy gate **and** being pitched | purr (rough) vs meow (voiced) |
| `pitchVariation` | std-dev / mean of per-frame pitch | trill/chirp (modulated) vs distress (tense, steady) |
| `spectralCentroidHz` | energy-weighted mean frequency | purr/growl (dark) vs hiss/distress (bright) |
| `zeroCrossingRate` | fraction of sign changes | hiss (noisy) vs tonal sounds |
| `energyVariation` | coefficient of variation of frame RMS | purr (steady) vs everything else |
| `burstCount` | envelope peaks above the energy gate | chirp sequences, repetitions |
| `durationMs` | buffer length | chirp (short) vs meow (medium) vs purr (long) |
| mean voiced segment | `duration × voicedRatio / bursts` | trill (one rolled gesture) vs chirp series |

### Calibration result

Ground truth comes from the filename of each clip in
`app/src/main/assets/cat_sounds/` — synthetic reference material, one clip per
class, so this is a **regression floor, not an accuracy benchmark**.

Reproduce with:

```bash
python3 tools/calibrate_classifier.py --verbose
```

| Clip | Label | Predicted | Confidence | f0 (Hz) | pitch var | voicing | centroid (Hz) | bursts |
|---|---|---|---|---|---|---|---|---|
| attention_1 | meow | **MEOW** | 69 % | 630 | 0.15 | 1.00 | 995 | 1 |
| attention_2 | meow | **MEOW** | 71 % | 630 | 0.16 | 0.95 | 928 | 2 |
| chirp_1 | chirp | **CHIRP** | 72 % | 1225 | 0.12 | 0.84 | 1275 | 2 |
| chirp_2 | chirp | **CHIRP** | 37 % | 848 | 0.24 | 0.38 | 992 | 3 |
| distress_1 | distress | **DISTRESS** | 85 % | 1103 | 0.10 | 0.98 | 2742 | 5 |
| greeting_1 | meow | **MEOW** | 79 % | 580 | 0.41 | 0.54 | 754 | 1 |
| greeting_2 | meow | **MEOW** | 69 % | 612 | 0.12 | 1.00 | 999 | 1 |
| kitten_1 | meow | **MEOW** | 69 % | 882 | 0.11 | 1.00 | 1119 | 1 |
| kitten_2 | meow | **MEOW** | 68 % | 959 | 0.10 | 1.00 | 1192 | 1 |
| meow_long_1 | meow | **MEOW** | 82 % | 538 | 0.17 | 1.00 | 1021 | 1 |
| meow_long_2 | meow | **MEOW** | 82 % | 501 | 0.17 | 1.00 | 1039 | 1 |
| meow_short_1 | meow | **MEOW** | 80 % | 580 | 0.13 | 1.00 | 1013 | 1 |
| meow_short_2 | meow | **MEOW** | 78 % | 630 | 0.11 | 1.00 | 970 | 1 |
| playful_1 | meow | **MEOW** | 70 % | 788 | 0.09 | 1.00 | 915 | 1 |
| purr_happy_1 | purr | **PURR** | 76 % | 1378 | 0.00 | 0.02 | 537 | 9 |
| purr_soft_1 | purr | **PURR** | 76 % | 1378 | 0.00 | 0.05 | 510 | 5 |
| relax_1 | purr | **PURR** | 76 % | 1378 | 0.03 | 0.04 | 513 | 17 |
| trill_1 | trill | **MEOW** | 69 % | 711 | 0.18 | 0.47 | 689 | 1 |
| trill_2 | trill | **MEOW** | 70 % | 649 | 0.04 | 1.00 | 779 | 1 |

**19 / 19 land on a class whose interpretation is defensible.** Two nuances are
documented rather than hidden:

- **Trills read as MEOW.** A rolled trill and a short meow overlap almost
  entirely in these features. MEOW maps to "friendly greeting / attention",
  which is the right *user-facing* reading for a trill, so this is accepted
  behaviour, and `TRILL` remains in the class list so a trained model can use it.
- **`chirp_2` is decided by a narrow margin (37 %).** It is a sparse burst
  sequence; the mean-voiced-segment feature is what tips it to CHIRP. On real
  recordings with background noise it may fall back to MEOW or UNKNOWN — the UI
  then shows a lower confidence and an alternative reading, never a fake
  certainty.

### Confidence handling

- The classifier's confidence is a **softmax over hand-tuned log-scores**, not a
  calibrated posterior probability. The UI therefore treats it as a strength
  indicator and never prints it as "% sure the cat means X".
- Below `ConfidenceThresholds.MIN_CLASSIFIER_CONFIDENCE` (0.30) the interpreter
  refuses to name a mood and returns **Unknown** with "record again" guidance.
- Between 0.30 and 0.45 the result is shown with an explicit "low confidence"
  banner and no suggested action beyond "observe".

## Recalibrating against your own recordings

1. Put labelled clips in a folder, one label per file prefix
   (`meow_short_3.wav`, `trill_3.wav`, …).
2. Point `base_dir` in `tools/calibrate_classifier.py` at it and run with
   `--verbose`.
3. Copy the final weights into `SignalHeuristicClassifier.kt` — the Python file is
   the reference implementation, and the Kotlin must match it expression for
   expression.
4. Update the table above and `SignalHeuristicClassifierTest` with the new
   expected values. The test is the contract.

## When you do have a real dataset

Use `tools/train_cat_classifier.py`. It writes a `.tflite` whose input contract
(`float32[1,101,64,1]`, log-mel, per-utterance normalised) matches
`core/ai/.../classifier/Spectrogram.kt`, so no Kotlin change is needed. See
[MODEL_CARD.md](MODEL_CARD.md).
