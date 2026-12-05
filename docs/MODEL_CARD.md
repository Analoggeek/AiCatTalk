# Model card — cat vocalisation classifier

## Status in this repository

**No trained model is bundled.** `core/ai/src/main/assets/models/` is empty by
design. When it is empty:

- `TfliteCatSoundClassifier` reports `isTrainedModelAvailable = false`;
- `SignalHeuristicClassifier` handles classification;
- the Cat → Human screen shows **"Signal analysis (no trained model)"**;
- every result is labelled with `modelVersion = signal-heuristic-v1`.

This is deliberate: shipping a random-init or toy network would be a fake AI
feature, which this project explicitly refuses to do.

## Intended use

Classify a 0.2–4 s cat vocalisation into one of eight classes and feed a
*probabilistic* interpretation layer:

`MEOW`, `PURR`, `HISS`, `GROWL`, `CHIRP`, `TRILL`, `DISTRESS`, `UNKNOWN`

Downstream, a mood is suggested (`RELAXED`, `HUNGRY`, `ATTENTION_SEEKING`,
`PLAYFUL`, `GREETING`, `DEFENSIVE`, `FEARFUL`, `POSSIBLE_DISCOMFORT`, `SLEEPY`,
`CURIOUS`, `UNKNOWN`) together with an alternative, an explanation built from
measured acoustics, and a suggested action.

### Out of scope

- Medical diagnosis or pain scoring from audio. The app never claims a health
  state; distress-like sounds surface "observe your cat / consult a vet".
- Identifying which individual cat is vocalising.
- Any claim of a one-to-one "cat language" translation.

## Input contract

| Property | Value |
|---|---|
| Input tensor | `float32[1, 101, 64, 1]` |
| Representation | log-mel spectrogram |
| Front end | mono 16 kHz, 25 ms Hann window, 10 ms hop, 64 mel banks (60–7800 Hz) |
| Normalisation | per-utterance mean/variance, padded/truncated to 101 frames |
| Output | `float32[1, 8]` softmax over the class order above |
| Reference implementation | `core/ai/.../classifier/Spectrogram.kt` and `tools/train_cat_classifier.py` |

The Kotlin front end and the Python training script must stay aligned; the unit
test `SpectrogramTest` fixes the shape and normalisation contract.

## Training path (when data exists)

```bash
python3 tools/train_cat_classifier.py \
    --data /path/to/labelled_clips \
    --epochs 40 --out core/ai/src/main/assets/models/cat_sound_cnn.tflite
```

The script expects one label per file prefix and the same eight class names. It
prints per-class precision/recall and a confusion matrix, and refuses to export a
model that does not beat the majority-class baseline on held-out data. The
exported `.tflite` must be verified on-device (the app falls back automatically
if the interpreter rejects it).

## Data requirements

A credible model needs **thousands** of labelled clips across breeds, ages,
recordings conditions and languages' worth of households. Public starting points
worth investigating: ESC-50 (has a "cat" class, too coarse), FSD50K (audio
event labels), and academic cat-vocalisation corpora released for research — each
with its own licence. Nothing here is downloaded automatically; supply your own
dataset and record its provenance.

Documented, well-known limits of cat-vocalisation research apply: context,
individual identity and body language dominate meaning, and the same acoustic
pattern can be produced in opposite emotional states. That is exactly why the app
outputs alternatives and confidence instead of assertions.

## Metrics to report

Per-class precision/recall/F1, macro-F1, top-2 accuracy, and **calibration**
(ECE or reliability diagram). A classifier that is accurate but over-confident is
worse for this product than a humble one, because the UI turns confidence into
user-facing claims.

## Ethical and safety considerations

- Never infer pain or illness from a sound. Distress class → observational advice
  plus "consult a veterinarian if it persists".
- No continuous background listening. Capture is explicitly triggered by the
  user and shows a visible recording indicator.
- On-device inference by default. Cloud AI is opt-in, disclosed, and revocable.

## Versioning

`modelVersion` accompanies every stored analysis and is shown in the
interpretation details, so a result can always be traced back to the exact model
or heuristic that produced it.
