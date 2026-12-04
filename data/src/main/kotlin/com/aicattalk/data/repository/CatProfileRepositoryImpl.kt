package com.aicattalk.data.repository

import com.aicattalk.core.database.CatProfileDao
import com.aicattalk.core.model.CatProfile
import com.aicattalk.domain.repository.ProfileLimitReached
import com.aicattalk.core.model.FreeTierLimits
import com.aicattalk.core.model.SubscriptionTier
import com.aicattalk.domain.repository.CatProfileRepository
import com.aicattalk.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CatProfileRepositoryImpl @Inject constructor(
    private val dao: CatProfileDao,
    private val settingsRepository: SettingsRepository
) : CatProfileRepository {

    /** Thrown when the free profile limit is hit; UI maps this to the paywall. */
    override fun observeProfiles(): Flow<List<CatProfile>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeActiveProfile(): Flow<CatProfile?> =
        dao.observeActive().map { it?.toDomain() }

    override suspend fun activeProfile(): CatProfile? {
        dao.getActive()?.let { return it.toDomain() }
        // First run: nothing active yet, so promote the oldest profile.
        return dao.getAllOnce().firstOrNull()?.also { dao.setActive(it.id) }?.toDomain()
    }

    override suspend fun getById(id: Long): CatProfile? = dao.getById(id)?.toDomain()

    override suspend fun upsert(profile: CatProfile): Long {
        val existing = dao.count()
        val tier = settingsRepository.current().subscriptionTier
        val limit = if (tier == SubscriptionTier.PREMIUM) Int.MAX_VALUE else FreeTierLimits.MAX_CAT_PROFILES
        if (profile.id == 0L && existing >= limit) throw ProfileLimitReached(limit)

        return if (profile.id == 0L) {
            val id = dao.insert(profile.toEntity())
            if (existing == 0) dao.setActive(id)
            id
        } else {
            dao.update(profile.toEntity())
            profile.id
        }
    }

    override suspend fun delete(id: Long) {
        val wasActive = dao.getById(id)?.isActive == true
        dao.delete(id)
        if (wasActive) {
            val remaining = dao.getAllOnce()
            remaining.firstOrNull()?.let { dao.setActive(it.id) }
        }
    }

    override suspend fun setActive(id: Long) = dao.setActive(id)
}
