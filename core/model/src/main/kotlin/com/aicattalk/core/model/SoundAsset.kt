package com.aicattalk.core.model

/**
 * A playable vocalisation with playback metadata.
 *
 * Assets are looked up by [assetPath] inside the APK (`assets/cat_sounds/...`)
 * or resolved by the asset manager. Pitch variation is bounded so playback
 * always remains natural — the engine refuses extreme shifts.
 */
data class SoundAsset(
    val id: String,
    val displayName: String,
    val vocalization: CatVocalization,
    val category: SoundCategory,
    val assetPath: String,
    val durationMs: Int,
    val tags: List<String> = emptyList(),
    val license: String = "Original / synthesized",
    val credit: String = "Cat Talk AI sound engine"
)

data class SoundCategory(
    val id: String,
    val title: String,
    val subtitle: String
) {
    companion object {
        val CUTE_MEOWS = SoundCategory("cute_meows", "Cute meows", "Soft, friendly meows")
        val KITTEN = SoundCategory("kitten", "Kitten sounds", "Higher, smaller vocalisations")
        val HAPPY = SoundCategory("happy", "Happy cat sounds", "Bright, content vocalisations")
        val PURRING = SoundCategory("purring", "Purring", "Calm, steady purrs")
        val PLAYFUL = SoundCategory("playful", "Playful sounds", "Chirps and trills")
        val ATTENTION = SoundCategory("attention", "Attention sounds", "Seeking-contact calls")
        val GREETING = SoundCategory("greetings", "Greeting sounds", "Hello-type meows")
        val RELAXING = SoundCategory("relaxing", "Relaxing sounds", "Slow, soothing loops")

        val all = listOf(CUTE_MEOWS, KITTEN, HAPPY, PURRING, PLAYFUL, ATTENTION, GREETING, RELAXING)
        fun byId(id: String): SoundCategory = all.firstOrNull { it.id == id } ?: CUTE_MEOWS
    }
}
