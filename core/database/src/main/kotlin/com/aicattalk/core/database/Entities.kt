package com.aicattalk.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "cat_profiles",
    indices = [Index(value = ["name"]), Index(value = ["is_active"])]
)
data class CatProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "age_months") val ageMonths: Int?,
    val breed: String?,
    val gender: String,
    @ColumnInfo(name = "favorite_food") val favoriteFood: String?,
    val personality: String,
    @ColumnInfo(name = "known_behavior") val knownBehavior: String,
    @ColumnInfo(name = "image_uri") val imageUri: String?,
    @ColumnInfo(name = "preferred_sound") val preferredSound: String,
    @ColumnInfo(name = "extra_context") val extraContext: String,
    @ColumnInfo(name = "is_active") val isActive: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

@Entity(
    tableName = "conversation_turns",
    indices = [
        Index(value = ["conversation_id"]),
        Index(value = ["created_at"]),
        Index(value = ["cat_profile_id"]),
        Index(value = ["is_favorite"])
    ]
)
data class ConversationTurnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "conversation_id") val conversationId: String,
    val direction: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "cat_profile_id") val catProfileId: Long?,
    @ColumnInfo(name = "user_text") val userText: String?,
    @ColumnInfo(name = "detected_intent") val detectedIntent: String?,
    @ColumnInfo(name = "user_language") val userLanguage: String?,
    val vocalization: String?,
    @ColumnInfo(name = "sound_type") val soundType: String?,
    @ColumnInfo(name = "sound_confidence") val soundConfidence: Float?,
    val mood: String?,
    @ColumnInfo(name = "mood_confidence") val moodConfidence: Float?,
    val interpretation: String?,
    val source: String?,
    @ColumnInfo(name = "audio_path") val audioPath: String?,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean = false,
    /** Full-text mirror used by [ConversationDao.search]; kept in sync on insert. */
    @ColumnInfo(name = "search_text") val searchText: String?
)

@Entity(tableName = "favorite_sounds", primaryKeys = ["asset_id"])
data class FavoriteSoundEntity(
    @ColumnInfo(name = "asset_id") val assetId: String,
    @ColumnInfo(name = "added_at") val addedAt: Long
)
