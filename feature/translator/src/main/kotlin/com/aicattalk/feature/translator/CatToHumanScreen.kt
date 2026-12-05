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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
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
import com.aicattalk.core.designsystem.component.StatusPill
import com.aicattalk.core.designsystem.theme.CatTalkColors
import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatTalkError
import com.aicattalk.core.model.InterpretationSource
import com.aicattalk.core.model.UserSettings
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun CatToHumanScreen(
    padding: PaddingValues,
    settings: UserSettings,
    onBack: () -> Unit,
    viewModel: CatToHumanViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val micPermission = rememberPermissionState(Manifest.permission.RECORD_AUDIO)

    val pulse = rememberInfiniteTransition(label = "rec")
    val recScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (state.isRecording) 1.08f else 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "recScale"
    )

    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .statusBarsPadding()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text("Cat → Human", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (state.interpretation != null) {
                IconButton(onClick = viewModel::reset) {
                    Icon(Icons.Rounded.Refresh, "Analyse another", tint = CatTalkColors.Violet200)
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        // Model availability is stated plainly — never implied.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.modelAvailable) {
                StatusPill("Trained model loaded", CatTalkColors.Mint400)
            } else {
                StatusPill("Signal analysis (no trained model)", CatTalkColors.Amber300)
            }
            if (settings.saveRecordings) {
                StatusPill("Saving audio", CatTalkColors.Blue300)
            }
        }

        Spacer(Modifier.height(14.dp))

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AnimatedCat(
                mood = when {
                    state.isRecording -> CatMoodVisual.LISTENING
                    state.isAnalyzing -> CatMoodVisual.IDLE
                    state.interpretation?.mood == CatMood.RELAXED -> CatMoodVisual.SLEEPY
                    state.interpretation != null -> CatMoodVisual.HAPPY
                    else -> CatMoodVisual.SLEEPY
                },
                size = 140.dp
            )
        }

        Spacer(Modifier.height(6.dp))
        Text(
            when {
                state.isRecording && !state.speechDetected -> "Listening… move closer to your cat"
                state.isRecording -> "Sound detected — keep going"
                state.isAnalyzing -> "Analysing acoustics…"
                else -> "Record your cat"
            },
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
        Text(
            "${settings.recordingMaxDurationSec}s max · ${if (settings.autoSilenceDetection) "auto-stop on silence" else "manual stop"} · " +
                "processed ${if (state.usedCloud) "with cloud AI (consented)" else "on this device"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(12.dp))

        // ---- waveform ----
        Box(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            LiveWaveform(
                state = viewModel.waveform,
                active = state.isRecording,
                barCount = 56
            )
        }

        Spacer(Modifier.height(8.dp))
        if (state.isRecording) {
            Text(
                "● REC ${"%.1f".format(state.elapsedMs / 1000f)}s",
                style = MaterialTheme.typography.labelMedium,
                color = CatTalkColors.Coral400,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }

        Spacer(Modifier.height(10.dp))

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(104.dp)
                    .scale(recScale)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            if (state.isRecording)
                                listOf(CatTalkColors.Coral400, CatTalkColors.Pink500)
                            else listOf(CatTalkColors.Violet500, CatTalkColors.Blue500, CatTalkColors.Pink500)
                        )
                    )
            ) {
                IconButton(
                    onClick = {
                        when {
                            state.isRecording -> viewModel.stopRecording()
                            micPermission.status.isGranted -> viewModel.startRecording()
                            else -> micPermission.launchPermissionRequest()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        if (state.isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (state.isRecording) "Stop recording" else "Record cat",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // ---- error ----
        AnimatedVisibility(visible = state.error != null) {
            state.error?.let { error ->
                GradientCard(Modifier.fillMaxWidth(), borderAlpha = 0.6f) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (error == CatTalkError.LowConfidence) Icons.Rounded.Info else Icons.Rounded.Bolt,
                                null,
                                tint = CatTalkColors.Amber300,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(error.userMessage, style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            error.recoveryHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        GlassButton(
                            text = "Dismiss",
                            onClick = viewModel::dismissError,
                            modifier = Modifier.width(130.dp),
                            height = 42
                        )
                    }
                }
            }
        }

        // ---- classification + interpretation ----
        state.classification?.let { classification ->
            Spacer(Modifier.height(6.dp))
            GradientCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("What we heard", style = MaterialTheme.typography.labelSmall, color = CatTalkColors.InkLow)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            classification.soundType.displayName,
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.weight(1f)
                        )
                        MetaChip(classification.modelVersion, color = CatTalkColors.InkLow)
                    }
                    Spacer(Modifier.height(10.dp))
                    ConfidenceBar(
                        confidence = classification.confidence,
                        label = "Acoustic match"
                    )
                    Spacer(Modifier.height(12.dp))
                    state.features?.let { f ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MetaChip("${f.durationMs} ms", CatTalkColors.Blue300)
                            MetaChip("${f.fundamentalHz.toInt()} Hz", CatTalkColors.Pink300)
                            MetaChip("${f.burstCount} burst${if (f.burstCount == 1) "" else "s"}", CatTalkColors.Violet300)
                            MetaChip("centroid ${f.spectralCentroidHz.toInt()}", CatTalkColors.InkLow)
                        }
                    }
                    classification.alternatives.take(2).let { alts ->
                        if (alts.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Also possible: " + alts.joinToString(", ") {
                                    "${it.soundType.displayName} ${(it.confidence * 100).toInt()}%"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        state.interpretation?.let { interp ->
            if (interp.isConfident) {
                Spacer(Modifier.height(12.dp))
                GradientCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Possible reading",
                                style = MaterialTheme.typography.labelSmall,
                                color = CatTalkColors.InkLow,
                                modifier = Modifier.weight(1f)
                            )
                            MetaChip(
                                when (interp.source) {
                                    InterpretationSource.CLOUD_MODEL -> "Cloud AI"
                                    InterpretationSource.RULE_BASED -> "On-device rules"
                                    InterpretationSource.ON_DEVICE_CLASSIFIER -> "On-device model"
                                    InterpretationSource.LOCAL_MODEL -> "Local model"
                                },
                                color = if (interp.source == InterpretationSource.CLOUD_MODEL)
                                    CatTalkColors.Blue300 else CatTalkColors.Mint400
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            interp.mood.displayName,
                            style = MaterialTheme.typography.headlineSmall
                        )
                        interp.interpretation?.let {
                            Text(it, style = MaterialTheme.typography.bodyLarge)
                        }
                        Spacer(Modifier.height(10.dp))
                        ConfidenceBar(interp.confidence, label = "Interpretation confidence")

                        interp.alternative?.let {
                            Spacer(Modifier.height(10.dp))
                            Text("Could also be: $it",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            interp.suggestedAction,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CatTalkColors.Mint400
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            interp.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = CatTalkColors.InkLow
                        )

                        interp.veterinaryAdvice?.let { advice ->
                            Spacer(Modifier.height(12.dp))
                            GradientCard(Modifier.fillMaxWidth(), borderAlpha = 0.55f) {
                                Row(Modifier.padding(12.dp)) {
                                    Icon(Icons.Rounded.Info, null, tint = CatTalkColors.Amber300,
                                        modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(advice, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassButton(
                                text = if (state.isSpeaking) "Stop" else "Speak it",
                                icon = Icons.Rounded.VolumeUp,
                                onClick = {
                                    if (state.isSpeaking) viewModel.stopSpeaking()
                                    else viewModel.speakInterpretation()
                                },
                                modifier = Modifier.weight(1f),
                                height = 46
                            )
                            GlassButton(
                                text = "Record again",
                                icon = Icons.Rounded.Refresh,
                                onClick = viewModel::reset,
                                modifier = Modifier.weight(1f),
                                height = 46
                            )
                        }
                    }
                }
            }
        }

        if (state.isAnalyzing) {
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        }

        Spacer(Modifier.height(18.dp))
        Text(
            "Sound features are measured on this device. Cloud AI, when enabled and consented, " +
                "receives only text features — never your audio. Confidence is a probability, not a fact.",
            style = MaterialTheme.typography.labelSmall,
            color = CatTalkColors.InkLow
        )
        Spacer(Modifier.height(100.dp))
    }
}
