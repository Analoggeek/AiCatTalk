package com.aicattalk.core.audio.assets

import com.aicattalk.core.model.CatVocalization
import com.aicattalk.core.model.SoundCategory
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The catalogue is what the planner and the sound library both read, so its
 * invariants are pinned here. Asset existence/duration is additionally verified
 * by `tools/static_check.py` against the real WAV files.
 */
class CatSoundCatalogTest {

    @Test
    fun `ids are unique and paths are under cat_sounds`() {
        val ids = CatSoundCatalog.assets.map { it.id }
        assertThat(ids).containsNoDuplicates()
        CatSoundCatalog.assets.forEach { asset ->
            assertThat(asset.assetPath).startsWith("cat_sounds/")
            assertThat(asset.assetPath).endsWith(".wav")
            assertThat(asset.assetPath).isEqualTo("cat_sounds/${asset.id}.wav")
        }
    }

    @Test
    fun `planner vocalizations all have at least one playable clip`() {
        // These are the vocalizations the response planner can request.
        val required = listOf(
            CatVocalization.SHORT_MEOW, CatVocalization.LONG_MEOW, CatVocalization.KITTEN_MEOW,
            CatVocalization.FRIENDLY_GREETING, CatVocalization.SOFT_ATTENTION,
            CatVocalization.EXCITED_CHIRP, CatVocalization.PLAYFUL_MEOW, CatVocalization.TRILL,
            CatVocalization.SOFT_PURR, CatVocalization.HAPPY_PURR, CatVocalization.RELAX_SOUND,
            CatVocalization.DISTRESS_CALL
        )
        required.forEach { vocalization ->
            assertThat(CatSoundCatalog.forVocalization(vocalization)).isNotEmpty()
        }
    }

    @Test
    fun `every category is populated`() {
        SoundCategory.all.forEach { category ->
            assertThat(CatSoundCatalog.forCategory(category.id)).isNotEmpty()
        }
    }

    @Test
    fun `rotation never repeats the previous clip`() {
        val previous = CatSoundCatalog.forVocalization(CatVocalization.SHORT_MEOW).first().id
        repeat(10) { seed ->
            val picked = CatSoundCatalog.pickRotating(CatVocalization.SHORT_MEOW, previous, seed)
            assertThat(picked?.id).isNotEqualTo(previous)
        }
    }

    @Test
    fun `rotation is deterministic for a given seed`() {
        val a = CatSoundCatalog.pickRotating(CatVocalization.TRILL, null, 7)
        val b = CatSoundCatalog.pickRotating(CatVocalization.TRILL, null, 7)
        assertThat(a?.id).isEqualTo(b?.id)
    }

    @Test
    fun `rotation falls back to the whole pool when only one clip exists`() {
        val only = CatSoundCatalog.forVocalization(CatVocalization.PLAYFUL_MEOW).single()
        val picked = CatSoundCatalog.pickRotating(CatVocalization.PLAYFUL_MEOW, only.id, 3)
        assertThat(picked?.id).isEqualTo(only.id)
    }

    @Test
    fun `durations are plausible for a single vocalisation`() {
        CatSoundCatalog.assets.forEach { asset ->
            assertThat(asset.durationMs).isIn(200..8000)
        }
    }
}
