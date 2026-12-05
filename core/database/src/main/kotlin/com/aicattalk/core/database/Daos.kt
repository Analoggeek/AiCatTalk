package com.aicattalk.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CatProfileDao {
    @Query("SELECT * FROM cat_profiles ORDER BY is_active DESC, created_at ASC")
    fun observeAll(): Flow<List<CatProfileEntity>>

    @Query("SELECT * FROM cat_profiles ORDER BY is_active DESC, created_at ASC")
    suspend fun getAllOnce(): List<CatProfileEntity>

    @Query("SELECT * FROM cat_profiles WHERE is_active = 1 LIMIT 1")
    fun observeActive(): Flow<CatProfileEntity?>

    @Query("SELECT * FROM cat_profiles WHERE is_active = 1 LIMIT 1")
    suspend fun getActive(): CatProfileEntity?

    @Query("SELECT * FROM cat_profiles WHERE id = :id")
    suspend fun getById(id: Long): CatProfileEntity?

    @Query("SELECT COUNT(*) FROM cat_profiles")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: CatProfileEntity): Long

    @Update
    suspend fun update(profile: CatProfileEntity)

    @Query("DELETE FROM cat_profiles WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE cat_profiles SET is_active = 0")
    suspend fun clearActive()

    @Query("UPDATE cat_profiles SET is_active = 1 WHERE id = :id")
    suspend fun markActive(id: Long)

    @Transaction
    suspend fun setActive(id: Long) {
        clearActive()
        markActive(id)
    }
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversation_turns ORDER BY created_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ConversationTurnEntity>>

    @Query("SELECT * FROM conversation_turns WHERE conversation_id = :conversationId ORDER BY created_at ASC")
    fun observeForConversation(conversationId: String): Flow<List<ConversationTurnEntity>>

    @Query(
        """
        SELECT conversation_id AS conversationId,
               (SELECT COALESCE(NULLIF(user_text, ''), NULLIF(interpretation, ''), '…')
                  FROM conversation_turns t2
                 WHERE t2.conversation_id = t.conversation_id
                 ORDER BY created_at DESC LIMIT 1) AS lastMessage,
               MAX(created_at) AS lastTimestamp,
               COUNT(*) AS turnCount,
               (SELECT name FROM cat_profiles p WHERE p.id = t.cat_profile_id LIMIT 1) AS catName
          FROM conversation_turns t
         GROUP BY conversation_id
         ORDER BY lastTimestamp DESC
         LIMIT :limit
        """
    )
    fun observeSummaries(limit: Int): Flow<List<ConversationSummaryRow>>

    @Query(
        """
        SELECT * FROM conversation_turns
         WHERE (:query = '' OR search_text LIKE '%' || :query || '%')
           AND (:direction IS NULL OR direction = :direction)
           AND (:fromMillis IS NULL OR created_at >= :fromMillis)
           AND (:toMillis IS NULL OR created_at <= :toMillis)
           AND (:favoritesOnly = 0 OR is_favorite = 1)
         ORDER BY created_at DESC
         LIMIT 500
        """
    )
    suspend fun search(
        query: String,
        direction: String?,
        fromMillis: Long?,
        toMillis: Long?,
        favoritesOnly: Int
    ): List<ConversationTurnEntity>

    @Query("SELECT * FROM conversation_turns ORDER BY created_at DESC LIMIT :limit")
    suspend fun lastTurns(limit: Int): List<ConversationTurnEntity>

    @Query("SELECT * FROM conversation_turns WHERE id = :id")
    suspend fun getById(id: Long): ConversationTurnEntity?

    @Query("SELECT * FROM conversation_turns WHERE conversation_id = :conversationId ORDER BY created_at ASC")
    suspend fun getTurnsForConversationOnce(conversationId: String): List<ConversationTurnEntity>

    @Query("SELECT COUNT(*) FROM conversation_turns")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM conversation_turns WHERE conversation_id = :conversationId")
    suspend fun countInConversation(conversationId: String): Int

    @Insert
    suspend fun insert(turn: ConversationTurnEntity): Long

    @Query("UPDATE conversation_turns SET is_favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("DELETE FROM conversation_turns WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM conversation_turns WHERE conversation_id = :conversationId")
    suspend fun deleteConversation(conversationId: String)

    @Query("DELETE FROM conversation_turns")
    suspend fun clearAll()

    @Query("SELECT * FROM conversation_turns WHERE audio_path IS NOT NULL")
    suspend fun turnsWithAudio(): List<ConversationTurnEntity>

    @Query("SELECT DISTINCT conversation_id FROM conversation_turns")
    suspend fun conversationIds(): List<String>
}

data class ConversationSummaryRow(
    val conversationId: String,
    val lastMessage: String?,
    val lastTimestamp: Long,
    val turnCount: Int,
    val catName: String?
)

@Dao
interface FavoriteSoundDao {
    @Query("SELECT asset_id FROM favorite_sounds ORDER BY added_at DESC")
    fun observeAll(): Flow<List<String>>

    @Query("SELECT asset_id FROM favorite_sounds")
    suspend fun all(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(entity: FavoriteSoundEntity)

    @Query("DELETE FROM favorite_sounds WHERE asset_id = :assetId")
    suspend fun remove(assetId: String)

    @Query("DELETE FROM favorite_sounds")
    suspend fun clear()
}
