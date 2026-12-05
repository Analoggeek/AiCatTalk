package com.aicattalk.data.repository

import android.content.Context
import com.aicattalk.core.database.ConversationDao
import com.aicattalk.core.model.ConversationSummary
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.HistoryFilter
import com.aicattalk.domain.repository.ConversationRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConversationRepositoryImpl @Inject constructor(
    private val dao: ConversationDao,
    @ApplicationContext private val context: Context
) : ConversationRepository {

    override fun observeRecentTurns(limit: Int): Flow<List<ConversationTurn>> =
        dao.observeRecent(limit).map { rows -> rows.map { it.toDomain() } }

    override fun observeSummaries(limit: Int): Flow<List<ConversationSummary>> =
        dao.observeSummaries(limit).map { rows -> rows.map { it.toDomain() } }

    override fun observeTurnsForConversation(conversationId: String): Flow<List<ConversationTurn>> =
        dao.observeForConversation(conversationId).map { rows -> rows.map { it.toDomain() } }

    override suspend fun search(filter: HistoryFilter): List<ConversationTurn> =
        dao.search(
            query = filter.query.trim(),
            direction = filter.direction?.name,
            fromMillis = filter.fromMillis,
            toMillis = filter.toMillis,
            favoritesOnly = if (filter.favoritesOnly) 1 else 0
        ).map { it.toDomain() }

    override suspend fun saveTurn(turn: ConversationTurn): Long =
        dao.insert(turn.toEntity())

    override suspend fun toggleFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite)

    override suspend fun deleteTurn(id: Long) {
        dao.getById(id)?.audioPath?.let { deleteAudioSafely(it) }
        dao.delete(id)
    }

    override suspend fun deleteConversation(conversationId: String) {
        // Delete audio files belonging to this conversation before the rows go away.
        dao.getTurnsForConversationOnce(conversationId)
            .filter { it.conversationId == conversationId }
            .mapNotNull { it.audioPath }
            .forEach { deleteAudioSafely(it) }
        dao.deleteConversation(conversationId)
    }

    override suspend fun clearAll() {
        dao.turnsWithAudio().mapNotNull { it.audioPath }.forEach { deleteAudioSafely(it) }
        dao.clearAll()
    }

    override suspend fun countTurns(): Int = dao.count()

    override suspend fun lastTurns(limit: Int): List<ConversationTurn> =
        dao.lastTurns(limit).map { it.toDomain() }

    private fun deleteAudioSafely(path: String) {
        runCatching {
            val file = File(path)
            if (file.exists() && file.parentFile?.canonicalPath?.startsWith(context.filesDir.canonicalPath) == true) {
                file.delete()
            }
        }
    }
}
