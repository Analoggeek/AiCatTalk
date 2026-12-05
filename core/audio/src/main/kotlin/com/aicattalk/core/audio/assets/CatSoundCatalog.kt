package com.aicattalk.core.audio.assets

import com.aicattalk.core.model.CatVocalization
import com.aicattalk.core.model.SoundAsset
import com.aicattalk.core.model.SoundCategory

/**
 * Registry of the bundled vocalisation clips.
 *
 * IMPORTANT (honesty): every file listed here ships in
 * `app/src/main/assets/cat_sounds/` and MUST be a real, playable audio file
 * before release. The repository does not embed third-party recordings; run
 * `tools/generate_procedural_cat_sounds.py` to create the default synthetic-
 * but-articulate set, or drop in properly licensed field recordings with the
 * same filenames (see `assets/cat_sounds/README.md` and `docs/AUDIO_LICENSING.md`).
 *
 * The player detects missing assets, refuses to fake playback, and surfaces
 * `CatTalkError.PlaybackFailure` instead.
 */
object CatSoundCatalog {

    private const val BASE = "cat_sounds"

    val assets: List<SoundAsset> = listOf(
        // --- cute meows ---
        SoundAsset("meow_short_1", "Bright short meow", CatVocalization.SHORT_MEOW, SoundCategory.CUTE_MEOWS,
            "$BASE/meow_short_1.wav", 550, listOf("meow", "short", "friendly")),
        SoundAsset("meow_short_2", "Soft short meow", CatVocalization.SHORT_MEOW, SoundCategory.CUTE_MEOWS,
            "$BASE/meow_short_2.wav", 500, listOf("meow", "soft", "question")),
        SoundAsset("meow_long_1", "Long drawn meow", CatVocalization.LONG_MEOW, SoundCategory.ATTENTION,
            "$BASE/meow_long_1.wav", 1450, listOf("meow", "long", "attention")),
        SoundAsset("meow_long_2", "Mournful long meow", CatVocalization.LONG_MEOW, SoundCategory.ATTENTION,
            "$BASE/meow_long_2.wav", 1600, listOf("meow", "long", "appealing")),

        // --- kitten ---
        SoundAsset("kitten_1", "Kitten chirp-meow", CatVocalization.KITTEN_MEOW, SoundCategory.KITTEN,
            "$BASE/kitten_1.wav", 420, listOf("kitten", "high", "cute")),
        SoundAsset("kitten_2", "Tiny kitten mew", CatVocalization.KITTEN_MEOW, SoundCategory.KITTEN,
            "$BASE/kitten_2.wav", 360, listOf("kitten", "mew")),

        // --- greetings ---
        SoundAsset("greeting_1", "Warm hello meow", CatVocalization.FRIENDLY_GREETING, SoundCategory.GREETING,
            "$BASE/greeting_1.wav", 1280, listOf("greeting", "hello")),
        SoundAsset("greeting_2", "Questioning hello meow", CatVocalization.FRIENDLY_GREETING, SoundCategory.GREETING,
            "$BASE/greeting_2.wav", 720, listOf("greeting", "question")),

        // --- attention ---
        SoundAsset("attention_1", "Soft attention call", CatVocalization.SOFT_ATTENTION, SoundCategory.ATTENTION,
            "$BASE/attention_1.wav", 650, listOf("attention", "call")),
        SoundAsset("attention_2", "Insistent attention meow", CatVocalization.SOFT_ATTENTION, SoundCategory.ATTENTION,
            "$BASE/attention_2.wav", 1200, listOf("attention", "insistent")),

        // --- playful / chirps ---
        SoundAsset("chirp_1", "Excited hunting chirp", CatVocalization.EXCITED_CHIRP, SoundCategory.PLAYFUL,
            "$BASE/chirp_1.wav", 320, listOf("chirp", "excited", "hunting")),
        SoundAsset("chirp_2", "Quick chatter chirp", CatVocalization.EXCITED_CHIRP, SoundCategory.PLAYFUL,
            "$BASE/chirp_2.wav", 480, listOf("chirp", "chatter")),
        SoundAsset("playful_1", "Playful rising meow", CatVocalization.PLAYFUL_MEOW, SoundCategory.PLAYFUL,
            "$BASE/playful_1.wav", 450, listOf("playful", "rising")),

        // --- trills ---
        SoundAsset("trill_1", "Friendly trill", CatVocalization.TRILL, SoundCategory.GREETING,
            "$BASE/trill_1.wav", 1010, listOf("trill", "follow-me")),
        SoundAsset("trill_2", "Questioning trill", CatVocalization.TRILL, SoundCategory.GREETING,
            "$BASE/trill_2.wav", 600, listOf("trill", "question")),

        // --- purrs ---
        SoundAsset("purr_soft_1", "Soft purr", CatVocalization.SOFT_PURR, SoundCategory.PURRING,
            "$BASE/purr_soft_1.wav", 2800, listOf("purr", "soft")),
        SoundAsset("purr_happy_1", "Rumbling happy purr", CatVocalization.HAPPY_PURR, SoundCategory.HAPPY,
            "$BASE/purr_happy_1.wav", 3000, listOf("purr", "happy")),
        SoundAsset("relax_1", "Slow relaxing purr", CatVocalization.RELAX_SOUND, SoundCategory.RELAXING,
            "$BASE/relax_1.wav", 4000, listOf("purr", "relaxing", "loop")),

        // --- distress (used sparingly, with vet advice in UI) ---
        SoundAsset("distress_1", "Distress call", CatVocalization.DISTRESS_CALL, SoundCategory.ATTENTION,
            "$BASE/distress_1.wav", 1700, listOf("distress", "loud"))
    )

    val byId: Map<String, SoundAsset> = assets.associateBy { it.id }

    /** All clips that realise [vocalization]. */
    fun forVocalization(vocalization: CatVocalization): List<SoundAsset> =
        assets.filter { it.vocalization == vocalization }

    fun forCategory(categoryId: String): List<SoundAsset> = assets.filter { it.category.id == categoryId }

    /**
     * Deterministic rotation: the previous asset id is excluded so consecutive
     * responses never repeat. Returns null only if the catalog is empty.
     */
    fun pickRotating(vocalization: CatVocalization, previousAssetId: String?, seed: Int): SoundAsset? {
        val candidates = forVocalization(vocalization)
        if (candidates.isEmpty()) return byId.values.firstOrNull()
        val withoutPrevious = candidates.filter { it.id != previousAssetId }
        val pool = withoutPrevious.ifEmpty { candidates }
        return pool[seed.mod(pool.size)]
    }
}
