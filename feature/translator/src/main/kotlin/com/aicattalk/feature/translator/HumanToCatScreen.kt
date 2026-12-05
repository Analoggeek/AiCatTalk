package com.aicattalk.feature.translator

import android.Manifest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aicattalk.core.designsystem.component.AnimatedCat
import com.aicattalk.core.designsystem.component.CatMoodVisual
import com.aicattalk.core.designsystem.component.GlassButton
import com.aicattalk.core.designsystem.component.GradientButton
import com.aicattalk.core.designsystem.component.GradientCard
import com.aicattalk.core.designsystem.component.MetaChip
import com.aicattalk.core.designsystem.theme.CatTalkColors
import com.aicattalk.core.model.CatTalkError
import com.aicattalk.core.model.UserSettings
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.aicattalk.feature.translator.R

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun HumanToCatScreen(
    padding: PaddingValues,
    settings: UserSettings,
    onBack: () -> Unit,
    viewModel: HumanToCatViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val micPermission = rememberPermissionState(Manifest.permission.RECORD_AUDIO)
    var typed by remember { mutableStateOf("") }

    val pulse = rememberInfiniteTransition(label = "mic")
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (state.isListening) 1.12f else 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulseScale"
    )

    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 20.dp)
            .statusBarsPadding()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text("Human → Cat", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = viewModel::newConversation) {
                Icon(Icons.Rounded.AutoAwesome, "New conversation", tint = CatTalkColors.Violet200)
            }
        }

        Spacer(Modifier.height(8.dp))

        // ---- cat hero / state ----
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AnimatedCat(
                mood = when {
                    state.isPlaying -> CatMoodVisual.SPEAKING
                    state.isListening -> CatMoodVisual.LISTENING
                    state.plan != null -> CatMoodVisual.HAPPY
                    else -> CatMoodVisual.IDLE
                },
                size = 150.dp
            )
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = when {
                state.isListening -> state.listeningHint
                state.isProcessing -> "Understanding what you meant…"
                state.isPlaying -> "Your cat is answering…"
                state.plan != null -> "Here's how your cat might answer"
                else -> "Say something to your cat"
            },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "Speak or type in ${settings.interpretationLanguage.displayName}. " +
                "We match your meaning to a cat-style vocalisation — not a literal translation.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
        )

        Spacer(Modifier.height(16.dp))

        // ---- primary mic button ----
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(110.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                CatTalkColors.Violet500,
                                CatTalkColors.Blue500,
                                CatTalkColors.Pink500
                            )
                        )
                    )
                    .then(
                        Modifier.padding(0.dp)
                    )
            ) {
                IconButton(
                    onClick = {
                        when {
                            state.isListening -> viewModel.stopListening()
                            micPermission.status.isGranted -> viewModel.startListening()
                            else -> micPermission.launchPermissionRequest()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        if (state.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (state.isListening) "Stop listening" else "Start listening",
                        tint = androidx.compose.ui.graphics.Color.White,
                        modifier = Modifier.size(42.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            when {
                state.isListening -> "Listening — tap to stop. Nothing is recorded in the background."
                micPermission.status.isGranted -> "Tap to speak"
                else -> "Microphone permission is needed to hear your voice"
            },
            style = MaterialTheme.typography.labelSmall,
            color = CatTalkColors.InkLow,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(18.dp))

        // ---- typed fallback ----
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.human_to_cat_examples)) },
            trailingIcon = {
                IconButton(onClick = {
                    if (typed.isNotBlank()) {
                        viewModel.submitTyped(typed)
                        typed = ""
                    }
                }) {
                    Icon(Icons.Rounded.Send, "Send", tint = CatTalkColors.Violet200)
                }
            },
            shape = MaterialTheme.shapes.large,
            maxLines = 3
        )

        Spacer(Modifier.height(16.dp))

        // ---- errors ----
        AnimatedVisibility(visible = state.error != null) {
            val error = state.error
            if (error != null) {
                GradientCard(Modifier.fillMaxWidth(), borderAlpha = 0.6f) {
                    Column(Modifier.padding(14.dp)) {
                        Text(error.userMessage, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            error.recoveryHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Row {
                            GlassButton(
                                text = "Dismiss",
                                onClick = viewModel::dismissError,
                                modifier = Modifier.width(130.dp),
                                height = 42
                            )
                            if (error is CatTalkError.MicPermissionDenied) {
                                Spacer(Modifier.width(8.dp))
                                GlassButton(
                                    text = "Allow mic",
                                    onClick = { micPermission.launchPermissionRequest() },
                                    modifier = Modifier.width(150.dp),
                                    height = 42
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---- result ----
        state.plan?.let { plan ->
            Spacer(Modifier.height(8.dp))
            GradientCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MetaChip("Intent: ${plan.intent.displayName}")
                        Spacer(Modifier.width(8.dp))
                        MetaChip("${(plan.confidence * 100).toInt()}% match", color = CatTalkColors.Mint400)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("You said", style = MaterialTheme.typography.labelSmall, color = CatTalkColors.InkLow)
                    Text(plan.userText, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(12.dp))
                    Text("Cat response", style = MaterialTheme.typography.labelSmall, color = CatTalkColors.InkLow)
                    Text(plan.displayText, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        plan.vocalizations.forEach { v ->
                            MetaChip(v.displayName, color = CatTalkColors.Pink300)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        plan.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GradientButton(
                            text = if (state.isPlaying) "Playing…" else "Play cat sound",
                            icon = Icons.Rounded.VolumeUp,
                            onClick = {
                                if (state.isPlaying) viewModel.stopPlayback() else viewModel.playPlan()
                            },
                            modifier = Modifier.weight(1f),
                            height = 48
                        )
                        GlassButton(
                            text = "Replay offline",
                            icon = Icons.Rounded.GraphicEq,
                            onClick = viewModel::replayOffline,
                            modifier = Modifier.weight(1f),
                            height = 48
                        )
                    }
                }
            }
        }

        if (state.isProcessing) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            "Cat responses are playful approximations built from real cat recordings, " +
                "not a real language. Treat every result as a possible reading.",
            style = MaterialTheme.typography.labelSmall,
            color = CatTalkColors.InkLow
        )
        Spacer(Modifier.height(100.dp))
    }
}
