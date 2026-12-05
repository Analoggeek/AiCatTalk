package com.aicattalk.data.repository

import com.aicattalk.core.audio.assets.CatSoundCatalog
import com.aicattalk.core.database.FavoriteSoundDao
import com.aicattalk.core.database.FavoriteSoundEntity
import com.aicattalk.core.model.SoundAsset
import com.aicattalk.domain.repository.SoundLibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SoundLibraryRepositoryImpl @Inject constructor(
    private val favoriteDao: FavoriteSoundDao
) : SoundLibraryRepository {

    override fun allAssets(): List<SoundAsset> = CatSoundCatalog.assets

    override fun search(query: String, categoryId: String?): List<SoundAsset> {
        val q = query.trim().lowercase()
        return CatSoundCatalog.assets.filter { asset ->
            (categoryId == null || asset.category.id == categoryId) &&
                (q.isEmpty() ||
                    asset.displayName.lowercase().contains(q) ||
                    asset.vocalization.displayName.lowercase().contains(q) ||
                    asset.tags.any { it.contains(q) })
        }
    }

    override fun observeFavorites(): Flow<Set<String>> =
        favoriteDao.observeAll().map { it.toSet() }

    override suspend fun toggleFavorite(assetId: String) {
        val current = favoriteDao.all().toSet()
        if (assetId in current) favoriteDao.remove(assetId)
        else favoriteDao.add(FavoriteSoundEntity(assetId, System.currentTimeMillis()))
    }
}
