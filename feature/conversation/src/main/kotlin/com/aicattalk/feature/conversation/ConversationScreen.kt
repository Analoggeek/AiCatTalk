package com.aicattalk.feature.conversation

import android.Manifest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aicattalk.core.designsystem.component.AnimatedCat
import com.aicattalk.core.designsystem.component.CatMoodVisual
import com.aicattalk.core.designsystem.component.ConfidenceBar
import com.aicattalk.core.designsystem.component.GlassButton
import com.aicattalk.core.designsystem.component.GradientCard
import com.aicattalk.core.designsystem.component.LiveWaveform
import com.aicattalk.core.designsystem.component.MetaChip
import com.aicattalk.core.designsystem.theme.CatTalkColors
import com.aicattalk.core.model.CatTalkError
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.TurnDirection
import com.aicattalk.core.model.UserSettings
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun ConversationScreen(
    padding: PaddingValues,
    settings: UserSettings,
    initialConversationId: String?,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    viewModel: ConversationViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val micPermission = rememberPermissionState(Manifest.permission.RECORD_AUDIO)
    val listState = rememberLazyListState()
    var typed by remember { mutableStateOf("") }

    LaunchedEffect(initialConversationId) { viewModel.loadExisting(initialConversationId) }
    LaunchedEffect(state.turns.size) {
        if (state.turns.isNotEmpty()) listState.animateScrollToItem(state.turns.lastIndex)
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .imePadding()
            .statusBarsPadding()
    ) {
        // header
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    state.catName?.let { "Talking with $it" } ?: "Talk mode",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Two-way · ${settings.appLanguage.displayName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CatTalkColors.InkLow
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Hands-free", style = MaterialTheme.typography.labelSmall,
                    color = CatTalkColors.InkLow)
                Spacer(Modifier.width(4.dp))
                Switch(
                    checked = state.handsFree,
                    onCheckedChange = { viewModel.toggleHandsFree() }
                )
                IconButton(onClick = onOpenHistory) {
                    Icon(Icons.Rounded.History, "History", tint = CatTalkColors.Violet200)
                }
            }
        }

        // mic indicator — always visible while the microphone is open
        AnimatedVisibility(visible = state.showMicIndicator) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(CatTalkColors.Coral400.copy(alpha = 0.16f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(CatTalkColors.Coral400))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (state.phase == TalkPhase.LISTENING_CAT) "Microphone live — listening to your cat"
                        else "Microphone live — listening to you",
                        style = MaterialTheme.typography.labelSmall,
                        color = CatTalkColors.Coral400
                    )
                }
            }
        }

        // transcript
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.turns.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AnimatedCat(
                            mood = when (state.phase) {
                                TalkPhase.LISTENING_HUMAN, TalkPhase.LISTENING_CAT -> CatMoodVisual.LISTENING
                                TalkPhase.PLAYING_CAT -> CatMoodVisual.SPEAKING
                                else -> CatMoodVisual.IDLE
                            },
                            size = 150.dp
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            when (state.phase) {
                                TalkPhase.LISTENING_HUMAN -> "Listening…"
                                TalkPhase.THINKING -> "Working out what you meant…"
                                TalkPhase.PLAYING_CAT -> "Cat is answering…"
                                TalkPhase.LISTENING_CAT -> "Listening to your cat…"
                                TalkPhase.ANALYSING_CAT -> "Analysing acoustics…"
                                else -> "Tap the mic to start a conversation"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Turn-taking keeps the microphone open only while you're speaking or recording your cat.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                    }
                }
            }
            items(state.turns, key = { it.id }) { turn -> TurnBubble(turn) }

            if (state.interimText.isNotBlank()) {
                item {
                    TurnBubble(
                        ConversationTurn(
                            id = -1,
                            conversationId = state.conversationId,
                            direction = TurnDirection.HUMAN_TO_CAT,
                            userText = state.interimText,
                            detectedIntent = null,
                            isFavorite = false
                        ),
                        pending = true
                    )
                }
            }

            state.lastInterpretation?.takeIf { it.isConfident }?.let { interp ->
                item {
                    GradientCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Pets, null, tint = CatTalkColors.Pink300,
                                    modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Cat reading", style = MaterialTheme.typography.labelMedium)
                                Spacer(Modifier.weight(1f))
                                MetaChip(interp.mood.displayName, CatTalkColors.Pink300)
                            }
                            Spacer(Modifier.height(8.dp))
                            interp.interpretation?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                            Spacer(Modifier.height(8.dp))
                            ConfidenceBar(interp.confidence, label = "Possible reading")
                            interp.alternative?.let {
                                Spacer(Modifier.height(6.dp))
                                Text("Could also be: $it",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        state.error?.let { error ->
            ErrorRow(error, viewModel::dismissError)
        }

        // live waveform while cat recording
        if (state.phase == TalkPhase.LISTENING_CAT) {
            LiveWaveform(
                state = viewModel.waveform,
                active = true,
                barCount = 48,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            )
            Text(
                "● REC ${"%.1f".format(state.elapsedMs / 1000f)}s",
                style = MaterialTheme.typography.labelSmall,
                color = CatTalkColors.Coral400,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                textAlign = TextAlign.Center
            )
        }

        // controls
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.phase == TalkPhase.LISTENING_CAT || state.phase == TalkPhase.ANALYSING_CAT) {
                GradientButtonLike(
                    text = if (state.phase == TalkPhase.LISTENING_CAT) "Stop & analyse" else "Analysing…",
                    onClick = { if (state.phase == TalkPhase.LISTENING_CAT) viewModel.finishCatTurnEarly() },
                    modifier = Modifier.weight(1f)
                )
            } else {
                Box(
                    Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                if (state.phase == TalkPhase.LISTENING_HUMAN)
                                    listOf(CatTalkColors.Coral400, CatTalkColors.Pink500)
                                else listOf(CatTalkColors.Violet500, CatTalkColors.Blue500, CatTalkColors.Pink500)
                            )
                        )
                ) {
                    IconButton(
                        onClick = {
                            when {
                                !micPermission.status.isGranted -> micPermission.launchPermissionRequest()
                                state.phase == TalkPhase.LISTENING_HUMAN -> viewModel.finishHumanTurn()
                                else -> viewModel.startHumanTurn()
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            if (state.phase == TalkPhase.LISTENING_HUMAN) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = "Talk",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                GlassButton(
                    text = "Your cat answers",
                    icon = Icons.Rounded.Pets,
                    onClick = {
                        if (!micPermission.status.isGranted) micPermission.launchPermissionRequest()
                        else viewModel.startCatTurn()
                    },
                    modifier = Modifier.weight(1f),
                    height = 50
                )
            }
        }

        // typed fallback
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = typed,
                onValueChange = { typed = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Type instead…", style = MaterialTheme.typography.bodySmall) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                shape = RoundedCornerShape(16.dp),
                maxLines = 2
            )
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = {
                if (typed.isNotBlank()) {
                    viewModel.submitText(typed)
                    typed = ""
                }
            }) {
                Icon(Icons.Rounded.Send, "Send", tint = CatTalkColors.Violet200)
            }
        }
    }
}

@Composable
private fun TurnBubble(turn: ConversationTurn, pending: Boolean = false) {
    val fromHuman = turn.direction == TurnDirection.HUMAN_TO_CAT
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (fromHuman) Arrangement.End else Arrangement.Start
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    if (fromHuman) CatTalkColors.Violet500.copy(alpha = if (pending) 0.35f else 0.9f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                )
                .padding(12.dp)
        ) {
            val primary = if (fromHuman) turn.userText else turn.interpretation
            Text(
                primary ?: if (fromHuman) "…" else "Sound detected",
                style = MaterialTheme.typography.bodyMedium,
                color = if (fromHuman) Color.White else MaterialTheme.colorScheme.onSurface
            )
            if (!fromHuman) {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    turn.soundType?.let { MetaChip(it.displayName, CatTalkColors.Pink300) }
                    turn.moodConfidence?.let {
                        Spacer(Modifier.width(6.dp))
                        MetaChip("${(it * 100).toInt()}%", CatTalkColors.InkLow)
                    }
                }
            } else {
                turn.detectedIntent?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Intent · ${it.displayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorRow(error: CatTalkError, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(error.userMessage, style = MaterialTheme.typography.labelLarge, color = CatTalkColors.Amber300)
            Text(error.recoveryHint, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            "Dismiss",
            style = MaterialTheme.typography.labelSmall,
            color = CatTalkColors.Violet200,
            modifier = Modifier
                .clip(CircleShape)
                .clickable { onDismiss() }
                .padding(6.dp)
        )
    }
}

@Composable
private fun GradientButtonLike(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(50.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(CatTalkColors.Violet400, CatTalkColors.Blue400, CatTalkColors.Pink400)
                )
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}
