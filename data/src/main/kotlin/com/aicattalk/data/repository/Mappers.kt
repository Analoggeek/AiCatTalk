package com.aicattalk.data.repository

import com.aicattalk.core.database.CatProfileEntity
import com.aicattalk.core.database.ConversationSummaryRow
import com.aicattalk.core.database.ConversationTurnEntity
import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.CatSoundType
import com.aicattalk.core.model.CatVocalization
import com.aicattalk.core.model.ConversationSummary
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.HumanIntent
import com.aicattalk.core.model.InterpretationSource
import com.aicattalk.core.model.TurnDirection

internal fun CatProfileEntity.toDomain(): CatProfile = CatProfile(
    id = id,
    name = name,
    ageMonths = ageMonths,
    breed = breed,
    gender = runCatching { CatProfile.Gender.valueOf(gender) }.getOrDefault(CatProfile.Gender.UNKNOWN),
    favoriteFood = favoriteFood,
    personality = runCatching { CatProfile.Personality.valueOf(personality) }
        .getOrDefault(CatProfile.Personality.PLAYFUL),
    knownBehavior = knownBehavior,
    imageUri = imageUri,
    preferredSound = runCatching { CatVocalization.valueOf(preferredSound) }
        .getOrDefault(CatVocalization.SHORT_MEOW),
    extraContext = extraContext,
    isActive = isActive,
    createdAt = createdAt
)

internal fun CatProfile.toEntity(): CatProfileEntity = CatProfileEntity(
    id = id,
    name = name.trim(),
    ageMonths = ageMonths,
    breed = breed?.trim()?.takeIf { it.isNotEmpty() },
    gender = gender.name,
    favoriteFood = favoriteFood?.trim()?.takeIf { it.isNotEmpty() },
    personality = personality.name,
    knownBehavior = knownBehavior.take(400),
    imageUri = imageUri,
    preferredSound = preferredSound.name,
    extraContext = extraContext.take(400),
    isActive = isActive,
    createdAt = createdAt
)

internal fun ConversationTurnEntity.toDomain(): ConversationTurn = ConversationTurn(
    id = id,
    conversationId = conversationId,
    direction = runCatching { TurnDirection.valueOf(direction) }.getOrDefault(TurnDirection.HUMAN_TO_CAT),
    createdAt = createdAt,
    catProfileId = catProfileId,
    userText = userText,
    detectedIntent = HumanIntent.fromNameOrNull(detectedIntent),
    userLanguage = userLanguage,
    vocalization = vocalization?.let { runCatching { CatVocalization.valueOf(it) }.getOrNull() },
    soundType = soundType?.let { runCatching { CatSoundType.valueOf(it) }.getOrNull() },
    soundConfidence = soundConfidence,
    mood = mood?.let { runCatching { CatMood.valueOf(it) }.getOrNull() },
    moodConfidence = moodConfidence,
    interpretation = interpretation,
    source = source?.let { runCatching { InterpretationSource.valueOf(it) }.getOrNull() },
    audioPath = audioPath,
    isFavorite = isFavorite
)

internal fun ConversationTurn.toEntity(): ConversationTurnEntity = ConversationTurnEntity(
    id = id,
    conversationId = conversationId,
    direction = direction.name,
    createdAt = createdAt,
    catProfileId = catProfileId,
    userText = userText,
    detectedIntent = detectedIntent?.name,
    userLanguage = userLanguage,
    vocalization = vocalization?.name,
    soundType = soundType?.name,
    soundConfidence = soundConfidence,
    mood = mood?.name,
    moodConfidence = moodConfidence,
    interpretation = interpretation,
    source = source?.name,
    audioPath = audioPath,
    isFavorite = isFavorite,
    searchText = listOfNotNull(userText, interpretation).joinToString(" ").take(2000)
)

internal fun ConversationSummaryRow.toDomain(): ConversationSummary = ConversationSummary(
    conversationId = conversationId,
    lastMessage = lastMessage ?: "",
    lastTimestamp = lastTimestamp,
    turnCount = turnCount,
    catName = catName
)
