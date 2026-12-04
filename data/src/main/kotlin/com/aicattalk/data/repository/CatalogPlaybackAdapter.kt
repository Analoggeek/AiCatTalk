package com.aicattalk.data.repository

import com.aicattalk.core.audio.assets.CatSoundCatalog
import com.aicattalk.core.model.CatVocalization
import com.aicattalk.domain.usecase.PlaybackCatalog
import com.aicattalk.domain.usecase.PlayedAsset
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CatalogPlaybackAdapter @Inject constructor() : PlaybackCatalog {
    override fun pickRotating(vocalization: CatVocalization, previousAssetId: String?, seed: Int): PlayedAsset? =
        CatSoundCatalog.pickRotating(vocalization, previousAssetId, seed)?.let {
            PlayedAsset(it.id, it.assetPath)
        }
}
