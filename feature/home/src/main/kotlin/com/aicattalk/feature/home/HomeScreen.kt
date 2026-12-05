package com.aicattalk.feature.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.aicattalk.feature.home.R
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aicattalk.core.designsystem.component.AnimatedCat
import com.aicattalk.core.designsystem.component.CatMoodVisual
import com.aicattalk.core.designsystem.component.ConnectionPill
import com.aicattalk.core.designsystem.component.EmptyState
import com.aicattalk.core.designsystem.component.GlassButton
import com.aicattalk.core.designsystem.component.GradientButton
import com.aicattalk.core.designsystem.component.GradientCard
import com.aicattalk.core.designsystem.component.MetaChip
import com.aicattalk.core.designsystem.component.SectionHeader
import com.aicattalk.core.designsystem.component.StatusPill
import com.aicattalk.core.designsystem.theme.CatTalkColors
import com.aicattalk.core.designsystem.theme.LocalCatTalkColors
import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.ConnectionState
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.core.model.TurnDirection
import com.aicattalk.core.model.UserSettings

@Composable
fun HomeScreen(
    padding: PaddingValues,
    settings: UserSettings,
    onHumanToCat: () -> Unit,
    onCatToHuman: () -> Unit,
    onStartTalking: () -> Unit,
    onOpenConversations: () -> Unit,
    onOpenSoundLibrary: () -> Unit,
    onOpenCatProfile: () -> Unit,
    onOpenSubscription: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val extras = LocalCatTalkColors.current
    val haptics = LocalHapticFeedback.current
    val greeting = greetingFor(settings.appLanguage)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(horizontal = 20.dp)
            .statusBarsPadding()
    ) {
        Spacer(Modifier.height(8.dp))

        // ---------- top bar ----------
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "CAT TALK AI",
                    style = MaterialTheme.typography.labelMedium,
                    color = CatTalkColors.Violet200,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    greeting,
                    style = MaterialTheme.typography.headlineSmall
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ConnectionPill(online = state.connection == ConnectionState.ONLINE)
                Spacer(Modifier.width(8.dp))
                if (!state.isPremium) {
                    IconButton(onClick = onOpenSubscription) {
                        Icon(
                            Icons.Rounded.WorkspacePremium,
                            contentDescription = "Go Premium",
                            tint = CatTalkColors.Amber300
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // ---------- hero ----------
        GradientCard(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .background(extras.heroGradient)
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        AnimatedCat(
                            mood = when {
                                state.cat == null -> CatMoodVisual.IDLE
                                state.mood == CatMood.RELAXED -> CatMoodVisual.SLEEPY
                                state.mood == CatMood.EXCITED || state.mood == CatMood.PLAYFUL -> CatMoodVisual.HAPPY
                                else -> CatMoodVisual.IDLE
                            },
                            size = 170.dp
                        )
                        // premium badge
                        if (state.isPremium) {
                            StatusPill(
                                text = "PREMIUM",
                                color = CatTalkColors.Amber300,
                                modifier = Modifier.align(Alignment.TopEnd)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "CAT TALK AI",
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White
                    )
                    Text(
                        "Two-way conversation, honestly interpreted",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // ---------- primary actions ----------
        GradientButton(
            text = "Start talking",
            icon = Icons.Rounded.Mic,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onStartTalking()
            }
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton(
                text = "Human → Cat",
                icon = Icons.Rounded.GraphicEq,
                onClick = onHumanToCat,
                modifier = Modifier.weight(1f)
            )
            GlassButton(
                text = "Cat → Human",
                icon = Icons.Rounded.Pets,
                onClick = onCatToHuman,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(22.dp))

        // ---------- mood card ----------
        SectionHeader("Cat mood")
        Spacer(Modifier.height(8.dp))
        GradientCard(Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    moodColor(state.mood).copy(alpha = 0.35f),
                                    CatTalkColors.Violet400.copy(alpha = 0.25f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = moodColor(state.mood))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(state.moodHeadline, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        state.moodDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.playPreview()
                }) {
                    Icon(Icons.Rounded.PlayArrow, "Play a sample meow", tint = CatTalkColors.Violet200)
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        // ---------- my cat ----------
        SectionHeader("My cat", action = "Manage", onAction = onOpenCatProfile)
        Spacer(Modifier.height(8.dp))
        GradientCard(Modifier.fillMaxWidth(), onClick = onOpenCatProfile) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(CatTalkColors.Violet400.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Pets, null, tint = CatTalkColors.Violet200)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        state.cat?.name ?: "Add your cat",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        state.cat?.let {
                            listOfNotNull(
                                it.breed?.takeIf { b -> b.isNotBlank() },
                                it.personality.label,
                                it.ageMonths?.let { m -> if (m < 12) "$m months" else "${m / 12} yrs" }
                            ).joinToString(" · ").ifBlank { "Profile ready" }
                        } ?: "A profile makes interpretations a little more personal.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.Rounded.ArrowForward, null, tint = CatTalkColors.InkLow)
            }
        }

        Spacer(Modifier.height(22.dp))

        // ---------- recent ----------
        SectionHeader("Recent conversation", action = "See all", onAction = onOpenConversations)
        Spacer(Modifier.height(8.dp))
        if (state.recent.isEmpty()) {
            GradientCard(Modifier.fillMaxWidth()) {
                EmptyState(
                    title = "Nothing yet",
                    message = "Your first conversation will appear here. Audio is only saved if you turn it on."
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.recent.forEach { turn ->
                    GradientCard(Modifier.fillMaxWidth(), onClick = onOpenConversations) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            MetaChip(
                                text = if (turn.direction == TurnDirection.HUMAN_TO_CAT) "YOU" else "CAT",
                                color = if (turn.direction == TurnDirection.HUMAN_TO_CAT) CatTalkColors.Blue300
                                else CatTalkColors.Pink300
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    turn.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    turn.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            turn.confidence?.let {
                                MetaChip(text = "${(it * 100).toInt()}%", color = CatTalkColors.Mint400)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                turn.timeAgo,
                                style = MaterialTheme.typography.labelSmall,
                                color = CatTalkColors.InkLow
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        // ---------- quick access ----------
        SectionHeader("Sound library")
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            listOf(
                Triple("Cute meows", "cute_meows", CatTalkColors.Pink300),
                Triple("Purring", "purring", CatTalkColors.Mint400),
                Triple("Playful", "playful", CatTalkColors.Amber300),
                Triple("Kitten", "kitten", CatTalkColors.Blue300)
            ).forEach { (title, _, tint) ->
                GradientCard(
                    modifier = Modifier.width(132.dp),
                    onClick = onOpenSoundLibrary
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Icon(Icons.Rounded.LibraryMusic, null, tint = tint, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(title, style = MaterialTheme.typography.labelLarge)
                        Text(
                            "Preview",
                            style = MaterialTheme.typography.labelSmall,
                            color = CatTalkColors.InkLow
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.disclaimer_interpretation) + " " +
                stringResource(R.string.disclaimer_medical),
            style = MaterialTheme.typography.labelSmall,
            color = CatTalkColors.InkLow
        )
        Spacer(Modifier.height(100.dp))
    }
}

private fun greetingFor(language: SupportedLanguage): String = when (language) {
    // Hinglish readers use Latin script, so the greeting must not be Devanagari.
    SupportedLanguage.HINDI -> "नमस्ते 👋"
    SupportedLanguage.HINGLISH -> "Namaste 👋"
    SupportedLanguage.SPANISH -> "Hola 👋"
    SupportedLanguage.FRENCH -> "Bonjour 👋"
    SupportedLanguage.GERMAN -> "Hallo 👋"
    SupportedLanguage.JAPANESE -> "こんにちは 👋"
    SupportedLanguage.CHINESE -> "你好 👋"
    SupportedLanguage.ARABIC -> "مرحبا 👋"
    SupportedLanguage.ENGLISH -> "Welcome back 👋"
}

@Composable
private fun moodColor(mood: CatMood): Color {
    val extras = LocalCatTalkColors.current
    return when (mood) {
        CatMood.RELAXED -> extras.online
        CatMood.INTERESTED -> CatTalkColors.Blue400
        CatMood.ATTENTION_SEEKING -> CatTalkColors.Violet400
        CatMood.EXCITED, CatMood.PLAYFUL -> CatTalkColors.Pink400
        CatMood.HUNGRY -> CatTalkColors.Amber500
        CatMood.FEARFUL, CatMood.IRRITATED, CatMood.DEFENSIVE -> CatTalkColors.Coral400
        CatMood.POSSIBLE_DISCOMFORT -> CatTalkColors.Amber500
        CatMood.UNKNOWN -> CatTalkColors.InkLow
    }
}

