#!/usr/bin/env python3
"""
Train the cat-vocalisation CNN and export a TFLite model for CAT TALK AI.

The exported model plugs straight into `TfliteCatSoundClassifier.kt` because the
front end here is an exact port of `Spectrogram.kt`:

    mono 16 kHz -> 25 ms Hann window, 10 ms hop (FFT 512)
    -> 64 mel filter banks, 60-7800 Hz, HTK mel scale
    -> natural log of the mel energy
    -> per-utterance (per-band) mean/variance normalisation over real frames
    -> pad/truncate to 101 frames (padding = 0, the normalised mean)
    -> tensor float32[1, 101, 64, 1]
    -> softmax over 8 classes in CatSoundType order

Any change to Spectrogram.kt must be mirrored here, and vice versa. The Kotlin
unit test `SpectrogramTest` pins the shape/normalisation contract.

Requirements:
    python3 -m pip install numpy tensorflow

Dataset layout (one folder per class, or flat files with a label prefix):

    data/
      meow/*.wav
      purr/*.wav
      hiss/*.wav
      growl/*.wav
      chirp/*.wav
      trill/*.wav
      distress/*.wav
      unknown/*.wav

Usage:
    python3 tools/train_cat_classifier.py --data ./data --epochs 40 \
        --out core/ai/src/main/assets/models/cat_sound_cnn.tflite

The script refuses to export a model that does not beat the majority-class
baseline on a held-out split. Shipping a weak model silently would be worse than
shipping none — the app falls back to the explainable heuristic in that case.
"""
from __future__ import annotations

import argparse
import json
import os
import sys
import wave
from dataclasses import dataclass

# The class order MUST match CatSoundType in core/model/.../Enums.kt.
CLASSES = ["MEOW", "PURR", "HISS", "GROWL", "CHIRP", "TRILL", "DISTRESS", "UNKNOWN"]

SAMPLE_RATE = 16_000
WINDOW_MS = 25
HOP_MS = 10
MEL_BANDS = 64
FRAMES = 101
F_MIN_HZ = 60.0
F_MAX_HZ = 7800.0


# --------------------------------------------------------------------------- #
# Feature front end (port of Spectrogram.kt + MelFilterBank.kt + Windows.kt)
# --------------------------------------------------------------------------- #
def hann(size: int):
    import numpy as np
    n = np.arange(size, dtype=np.float64)
    return (0.5 - 0.5 * np.cos(2.0 * np.pi * n / (size - 1))).astype(np.float32)


def hz_to_mel(hz):
    import numpy as np
    return 2595.0 * np.log10(1.0 + np.asarray(hz, dtype=np.float64) / 700.0)


def mel_to_hz(mel):
    import numpy as np
    return 700.0 * (10.0 ** (np.asarray(mel, dtype=np.float64) / 2595.0) - 1.0)


def mel_filterbank(sample_rate=SAMPLE_RATE, fft_size=512, bands=MEL_BANDS,
                   low_hz=F_MIN_HZ, high_hz=F_MAX_HZ):
    import numpy as np
    low, high = hz_to_mel(low_hz), hz_to_mel(high_hz)
    points = mel_to_hz(np.linspace(low, high, bands + 2))
    bin_count = fft_size // 2 + 1
    freqs = np.arange(bin_count) * sample_rate / fft_size
    bank = np.zeros((bands, bin_count), dtype=np.float32)
    for m in range(bands):
        left, center, right = points[m], points[m + 1], points[m + 2]
        rising = (freqs - left) / max(center - left, 1e-6)
        falling = (right - freqs) / max(right - center, 1e-6)
        bank[m] = np.clip(np.minimum(rising, falling), 0.0, None)
    return bank


def resample_linear(samples, from_rate: int, to_rate: int):
    import numpy as np
    if from_rate == to_rate or samples.size == 0:
        return samples.astype(np.float32)
    ratio = from_rate / to_rate
    out_len = max(int(samples.size / ratio), 1)
    src = np.arange(out_len) * ratio
    i0 = np.clip(src.astype(np.int64), 0, samples.size - 1)
    i1 = np.clip(i0 + 1, 0, samples.size - 1)
    frac = (src - i0).astype(np.float32)
    out = samples[i0] * (1 - frac) + samples[i1] * frac
    return out.astype(np.float32)


def log_mel(samples, source_rate: int):
    """Returns float32[FRAMES, MEL_BANDS], matching Spectrogram.compute()."""
    import numpy as np

    audio = resample_linear(samples, source_rate, SAMPLE_RATE) / 32768.0
    frame_len = int(SAMPLE_RATE * WINDOW_MS / 1000)      # 400
    fft_size = 512
    hop = int(SAMPLE_RATE * HOP_MS / 1000)               # 160
    window = hann(frame_len)
    bank = mel_filterbank(fft_size=fft_size)

    # Padding rows sit at 0 = the post-normalisation mean (see Spectrogram.kt).
    out = np.zeros((FRAMES, MEL_BANDS), dtype=np.float32)
    produced = 0
    offset = 0
    while produced < FRAMES and offset + frame_len <= audio.size:
        frame = np.zeros(fft_size, dtype=np.float32)
        frame[:frame_len] = audio[offset:offset + frame_len] * window
        power = np.abs(np.fft.rfft(frame).astype(np.complex64)) ** 2
        out[produced] = np.log((bank @ power[: bank.shape[1]]) + 1e-10)
        produced += 1
        offset += hop

    if produced == 0:
        return out
    real = out[:produced]
    mean = real.mean(axis=0)
    std = np.sqrt(real.var(axis=0) + 1e-6)
    out[:produced] = np.clip((real - mean) / std, -5.0, 5.0)
    return out


# --------------------------------------------------------------------------- #
# Data loading
# --------------------------------------------------------------------------- #
def read_wav(path: str):
    import numpy as np
    with wave.open(path, "rb") as w:
        if w.getsampwidth() != 2:
            raise ValueError(f"{path}: only 16-bit PCM WAV is supported")
        channels = w.getnchannels()
        rate = w.getframerate()
        raw = np.frombuffer(w.readframes(w.getnframes()), dtype="<i2").astype(np.float32)
    if channels > 1:
        raw = raw.reshape(-1, channels).mean(axis=1)
    return raw, rate


def label_for(path: str):
    name = os.path.splitext(os.path.basename(path))[0].upper()
    for cls in CLASSES:
        if name == cls or name.startswith(cls + "_") or name.startswith(cls + "-"):
            return cls
    parent = os.path.basename(os.path.dirname(path)).upper()
    return parent if parent in CLASSES else None


def collect(root: str):
    rows = []
    skipped = []
    for dirpath, _, files in os.walk(root):
        for name in sorted(files):
            if not name.lower().endswith(".wav"):
                continue
            path = os.path.join(dirpath, name)
            label = label_for(path)
            if label is None:
                skipped.append(path)
                continue
            rows.append((path, label))
    return rows, skipped


# --------------------------------------------------------------------------- #
# Training
# --------------------------------------------------------------------------- #
def build_model():
    from tensorflow import keras
    from tensorflow.keras import layers

    inputs = keras.Input(shape=(FRAMES, MEL_BANDS, 1), name="log_mel")
    x = layers.Conv2D(16, 3, padding="same", activation="relu")(inputs)
    x = layers.BatchNormalization()(x)
    x = layers.MaxPooling2D(2)(x)
    x = layers.Conv2D(32, 3, padding="same", activation="relu")(x)
    x = layers.BatchNormalization()(x)
    x = layers.MaxPooling2D(2)(x)
    x = layers.Conv2D(64, 3, padding="same", activation="relu")(x)
    x = layers.GlobalAveragePooling2D()(x)
    x = layers.Dropout(0.3)(x)
    x = layers.Dense(64, activation="relu")(x)
    outputs = layers.Dense(len(CLASSES), activation="softmax", name="class_probs")(x)
    model = keras.Model(inputs, outputs, name="cat_sound_cnn")
    model.compile(optimizer="adam", loss="sparse_categorical_crossentropy", metrics=["accuracy"])
    return model


@dataclass
class Split:
    x_train: "object"
    y_train: "object"
    x_val: "object"
    y_val: "object"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--data", required=True, help="folder with labelled WAV clips")
    parser.add_argument("--epochs", type=int, default=40)
    parser.add_argument("--batch-size", type=int, default=32)
    parser.add_argument("--val-split", type=float, default=0.2)
    parser.add_argument("--out", default="core/ai/src/main/assets/models/cat_sound_cnn.tflite")
    parser.add_argument("--report", default="tools/training_report.json")
    args = parser.parse_args()

    try:
        import numpy as np
    except ImportError:
        print("ERROR: numpy is required (python3 -m pip install numpy)", file=sys.stderr)
        return 2
    try:
        import tensorflow as tf  # noqa: F401
    except ImportError:
        print("ERROR: tensorflow is required (python3 -m pip install tensorflow)", file=sys.stderr)
        return 2

    rows, skipped = collect(args.data)
    if skipped:
        print(f"note: skipped {len(skipped)} file(s) with no recognisable label")
    if len(rows) < 16:
        print(f"ERROR: only {len(rows)} labelled clip(s) found under {args.data}", file=sys.stderr)
        return 2

    import numpy as np
    from collections import Counter

    counts = Counter(label for _, label in rows)
    print("class distribution:")
    for cls in CLASSES:
        print(f"  {cls:9s} {counts.get(cls, 0):5d}")
    missing = [c for c in CLASSES if counts.get(c, 0) == 0]
    if missing:
        print(f"ERROR: no training examples for {missing}; the model needs all 8 classes",
              file=sys.stderr)
        return 2

    features, labels = [], []
    for path, label in rows:
        samples, rate = read_wav(path)
        features.append(log_mel(samples, rate)[..., np.newaxis])
        labels.append(CLASSES.index(label))
    x = np.stack(features).astype(np.float32)
    y = np.array(labels, dtype=np.int64)

    order = np.random.default_rng(1234).permutation(len(x))
    split_at = max(1, int(len(x) * (1 - args.val_split)))
    train_idx, val_idx = order[:split_at], order[split_at:]
    if len(val_idx) == 0:
        print("ERROR: validation split is empty; provide more clips", file=sys.stderr)
        return 2

    model = build_model()
    model.summary()
    history = model.fit(
        x[train_idx], y[train_idx],
        validation_data=(x[val_idx], y[val_idx]),
        epochs=args.epochs, batch_size=args.batch_size, verbose=2,
        callbacks=[tf.keras.callbacks.EarlyStopping(patience=6, restore_best_weights=True)],
    )

    # ---- honest evaluation ------------------------------------------------ #
    majority = Counter(y[train_idx]).most_common(1)[0][1] / len(train_idx)
    probs = model.predict(x[val_idx], verbose=0)
    preds = probs.argmax(axis=1)
    accuracy = float((preds == y[val_idx]).mean())

    confusion = np.zeros((len(CLASSES), len(CLASSES)), dtype=int)
    for truth, pred in zip(y[val_idx], preds):
        confusion[truth, pred] += 1
    per_class = {}
    for i, cls in enumerate(CLASSES):
        tp = confusion[i, i]
        support = confusion[i].sum()
        precision = tp / max(confusion[:, i].sum(), 1)
        recall = tp / max(support, 1)
        per_class[cls] = {"precision": round(float(precision), 3),
                          "recall": round(float(recall), 3),
                          "support": int(support)}

    print(f"\nvalidation accuracy: {accuracy:.3f}  (majority-class baseline {majority:.3f})")
    print("per-class:", json.dumps(per_class, indent=2))
    print("confusion matrix (rows = truth, cols = prediction, order = CLASSES):")
    print(confusion)

    report = {
        "classes": CLASSES,
        "accuracy": accuracy,
        "majority_baseline": majority,
        "per_class": per_class,
        "confusion": confusion.tolist(),
        "epochs_ran": len(history.history.get("loss", [])),
        "clips": len(rows),
        "input_shape": [1, FRAMES, MEL_BANDS, 1],
    }
    os.makedirs(os.path.dirname(args.report) or ".", exist_ok=True)
    with open(args.report, "w", encoding="utf-8") as fh:
        json.dump(report, fh, indent=2)

    if accuracy <= majority:
        print("\nREFUSING TO EXPORT: the model does not beat the majority-class baseline.\n"
              "A model like this would make the app worse than the explainable heuristic.",
              file=sys.stderr)
        return 1

    # ---- export ----------------------------------------------------------- #
    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    tflite = converter.convert()
    os.makedirs(os.path.dirname(args.out) or ".", exist_ok=True)
    with open(args.out, "wb") as fh:
        fh.write(tflite)

    # Verify the exported artefact before telling anyone it works.
    interpreter = tf.lite.Interpreter(model_content=tflite)
    interpreter.allocate_tensors()
    inp = interpreter.get_input_details()[0]
    outp = interpreter.get_output_details()[0]
    assert tuple(inp["shape"]) == (1, FRAMES, MEL_BANDS, 1), inp["shape"]
    assert outp["shape"][-1] == len(CLASSES), outp["shape"]
    interpreter.set_tensor(inp["index"], x[val_idx][:1])
    interpreter.invoke()
    smoke = interpreter.get_tensor(outp["index"])[0]
    assert abs(float(smoke.sum()) - 1.0) < 1e-3, smoke

    print(f"\nexported {args.out} ({len(tflite)/1024:.0f} KiB)")
    print("input ", inp["shape"], inp["dtype"])
    print("output", outp["shape"], outp["dtype"])
    print("Now add the file under core/ai/src/main/assets/models/ and re-run the unit tests.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
