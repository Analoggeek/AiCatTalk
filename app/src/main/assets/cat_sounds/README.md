# Cat sound assets

These 19 WAV files are the default vocalisation set. They were **synthesised by
`tools/generate_procedural_cat_sounds.py`** — they are *cat-like* approximations
built from formant-shaped harmonic stacks, purr modulation and shaped noise, not
field recordings of real cats. The app labels them as curated vocalisations and
never claims they are a literal cat language.

## Replacing with real recordings

You may replace any file with a properly licensed real cat recording, keeping
the **same filename** (44.1 kHz or 22.05 kHz mono WAV works best; the player
also accepts MP3/AAC if you rename the catalog entry's extension).

| File | Intended acoustic character |
|---|---|
| `meow_short_1.wav`, `meow_short_2.wav` | bright, short single meow |
| `meow_long_1.wav`, `meow_long_2.wav` | drawn-out, attention-seeking meow |
| `kitten_1.wav`, `kitten_2.wav` | high-pitched kitten mew |
| `greeting_1.wav`, `greeting_2.wav` | friendly hello meow (greeting_1 ends with purr) |
| `attention_1.wav`, `attention_2.wav` | contact call, second one repeats twice |
| `chirp_1.wav`, `chirp_2.wav` | excited hunting chatter (chirp_2 is sparse multi-burst) |
| `playful_1.wav` | rising playful meow |
| `trill_1.wav`, `trill_2.wav` | rolled "brrr" trill |
| `purr_soft_1.wav`, `purr_happy_1.wav`, `relax_1.wav` | purr loops, 3–4 s, low centroid |
| `distress_1.wav` | high, tense, sustained call (used with vet advice in UI) |

## Rules

1. **Never** ship a recording you do not have rights to. `docs/AUDIO_LICENSING.md`
   lists acceptable sources (CC0, CC-BY with attribution, purchased packs).
2. If you change a filename, update `CatSoundCatalog.kt` (single source of truth).
3. Keep clips roughly the documented duration — `CatSoundCatalog` stores expected
   durations that the UI uses for layout hints.
4. Re-run `python3 tools/static_check.py` and the audio unit tests after changes.

## Regenerating the synthetic set

```bash
python3 tools/generate_procedural_cat_sounds.py
```

Deterministic (fixed RNG seed), peak-normalised to −1.3 dBFS, no clipping.
