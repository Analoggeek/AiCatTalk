package com.aicattalk.domain.repository

import com.aicattalk.core.model.*
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<UserSettings>
    suspend fun current(): UserSettings
    suspend fun update(transform: (UserSettings) -> UserSettings)
    suspend fun setApiKey(key: String)          // stored in EncryptedSharedPreferences
    suspend fun hasApiKey(): Boolean
    suspend fun apiKey(): String?               // never logged
    suspend fun clearApiKey()
}

/** Raised when a free-tier account tries to exceed its cat-profile allowance. */
class ProfileLimitReached(val limit: Int) : Exception("Free plan allows $limit cat profile(s)")

interface CatProfileRepository {
    fun observeProfiles(): Flow<List<CatProfile>>
    fun observeActiveProfile(): Flow<CatProfile?>
    suspend fun activeProfile(): CatProfile?
    suspend fun getById(id: Long): CatProfile?
    suspend fun upsert(profile: CatProfile): Long
    suspend fun delete(id: Long)
    suspend fun setActive(id: Long)
}

interface ConversationRepository {
    fun observeRecentTurns(limit: Int): Flow<List<ConversationTurn>>
    fun observeSummaries(limit: Int): Flow<List<ConversationSummary>>
    fun observeTurnsForConversation(conversationId: String): Flow<List<ConversationTurn>>
    suspend fun search(filter: HistoryFilter): List<ConversationTurn>
    suspend fun saveTurn(turn: ConversationTurn): Long
    suspend fun toggleFavorite(id: Long, favorite: Boolean)
    suspend fun deleteTurn(id: Long)
    suspend fun deleteConversation(conversationId: String)
    suspend fun clearAll()
    suspend fun countTurns(): Int
    suspend fun lastTurns(limit: Int): List<ConversationTurn>
}

interface SoundLibraryRepository {
    fun allAssets(): List<SoundAsset>
    fun search(query: String, categoryId: String?): List<SoundAsset>
    fun observeFavorites(): Flow<Set<String>>
    suspend fun toggleFavorite(assetId: String)
}

/** Result of a Play Billing purchase lookup/flow. */
data class SubscriptionState(
    val tier: SubscriptionTier = SubscriptionTier.FREE,
    val productId: String? = null,
    val expiryMillis: Long? = null,
    val isVerifiedWithPlay: Boolean = false
)

interface SubscriptionRepository {
    fun observeState(): Flow<SubscriptionState>
    suspend fun currentState(): SubscriptionState
    suspend fun queryProducts(): List<BillingProduct>
    suspend fun purchase(productId: String): SubscriptionOutcome
    suspend fun restorePurchases(): List<SubscriptionState>
    suspend fun acknowledgeIfNeeded()
    suspend fun consumeMonthlyUsage()
}

data class BillingProduct(val productId: String, val title: String, val price: String, val isSubscription: Boolean)

sealed interface SubscriptionOutcome {
    data class Success(val state: SubscriptionState) : SubscriptionOutcome
    data object Cancelled : SubscriptionOutcome
    data class Failed(val message: String) : SubscriptionOutcome
    data object BillingUnavailable : SubscriptionOutcome
}
