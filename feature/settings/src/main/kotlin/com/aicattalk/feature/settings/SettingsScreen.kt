package com.aicattalk.feature.settings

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aicattalk.core.designsystem.component.GlassButton
import com.aicattalk.core.designsystem.component.GradientButton
import com.aicattalk.core.designsystem.component.GradientCard
import com.aicattalk.core.designsystem.component.SectionHeader
import com.aicattalk.core.designsystem.component.StatusPill
import com.aicattalk.core.designsystem.theme.CatTalkColors
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.core.model.ThemeMode
import com.aicattalk.feature.settings.R

@Composable
fun SettingsScreen(
    padding: PaddingValues,
    onBack: () -> Unit,
    onOpenSubscription: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenTerms: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val ui by viewModel.state.collectAsStateWithLifecycle()
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var consentDialog by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }

        Spacer(Modifier.height(8.dp))

        // ---------- premium ----------
        GradientCard(Modifier.fillMaxWidth(), onClick = onOpenSubscription) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.WorkspacePremium, null, tint = CatTalkColors.Amber300)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (settings.subscriptionTier.name == "PREMIUM") "Premium active" else "Cat Talk Premium",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        if (settings.subscriptionTier.name == "PREMIUM")
                            "Unlimited profiles · extended AI · all sound packs"
                        else "More profiles, deeper analysis, more cloud AI",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    if (settings.subscriptionTier.name == "PREMIUM") "PRO" else "Free",
                    if (settings.subscriptionTier.name == "PREMIUM") CatTalkColors.Amber300 else CatTalkColors.InkLow
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionHeader("Language")
        Spacer(Modifier.height(8.dp))
        LanguagePicker(
            title = "App language",
            subtitle = "Menus, buttons and AI text",
            selected = settings.appLanguage,
            onSelect = viewModel::setAppLanguage
        )
        Spacer(Modifier.height(8.dp))
        LanguagePicker(
            title = "Speech input language",
            subtitle = "What you speak into the microphone",
            selected = settings.speechInputLanguage,
            onSelect = viewModel::setSpeechLanguage
        )
        Spacer(Modifier.height(8.dp))
        LanguagePicker(
            title = "Cat interpretation language",
            subtitle = "Language of cat → human results",
            selected = settings.interpretationLanguage,
            onSelect = viewModel::setInterpretLanguage
        )

        Spacer(Modifier.height(20.dp))
        SectionHeader("Appearance")
        Spacer(Modifier.height(8.dp))
        GradientCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Theme", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(
                                    if (settings.themeMode == mode) CatTalkColors.Violet400.copy(alpha = 0.3f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                                .clickable { viewModel.setTheme(mode) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (settings.themeMode == mode) {
                                Icon(Icons.Rounded.Check, null, tint = CatTalkColors.Violet200,
                                    modifier = Modifier.size(12.dp))
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(mode.name.lowercase().replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionHeader("Audio")
        Spacer(Modifier.height(8.dp))
        GradientCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                SliderRow("Volume", settings.soundVolume, { viewModel.setVolume(it) }, "%.0f%%".format(settings.soundVolume * 100))
                SliderRow("Playback speed", (settings.playbackSpeed - 0.5f) / 1.5f,
                    { viewModel.setPlaybackSpeed(0.5f + it * 1.5f) }, "%.2fx".format(settings.playbackSpeed))
                SliderRow("Microphone sensitivity", settings.microphoneSensitivity,
                    viewModel::setSensitivity, "%.0f%%".format(settings.microphoneSensitivity * 100))

                Spacer(Modifier.height(8.dp))
                ToggleRow("Auto-stop on silence", "Ends a recording when the room goes quiet",
                    settings.autoSilenceDetection, viewModel::setAutoSilence)
                if (settings.autoSilenceDetection) {
                    Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Silence tail", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        listOf(500 to "0.5s", 900 to "0.9s", 1500 to "1.5s").forEach { (ms, label) ->
                            Box(
                                Modifier
                                    .padding(end = 6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (settings.silenceTailMs == ms) CatTalkColors.Violet400.copy(alpha = 0.28f)
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    )
                                    .clickable { viewModel.setSilenceTail(ms) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text(label, style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text("Max recording length", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(8, 12, 15, 30).forEach { sec ->
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(
                                    if (settings.recordingMaxDurationSec == sec)
                                        CatTalkColors.Violet400.copy(alpha = 0.28f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                                .clickable { viewModel.setMaxRecording(sec) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) { Text("${sec}s", style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionHeader("Privacy")
        Spacer(Modifier.height(8.dp))
        GradientCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                ToggleRow(
                    title = "Save recordings",
                    subtitle = "Off by default. When on, WAV files stay in app storage and you can delete them anytime.",
                    checked = settings.saveRecordings,
                    onToggle = viewModel::setSaveRecordings
                )
                Spacer(Modifier.height(10.dp))
                ToggleRow(
                    title = "Cloud AI",
                    subtitle = "Sends text features (never audio) to your configured provider",
                    checked = settings.cloudAiEnabled,
                    onToggle = { enabled ->
                        if (enabled && !settings.cloudConsentGranted) consentDialog = true
                        else viewModel.setCloudEnabled(enabled)
                    }
                )
                Spacer(Modifier.height(10.dp))
                ToggleRow(
                    title = "Anonymous usage analytics",
                    subtitle = "Off by default. No audio, no transcripts, no identifiers.",
                    checked = settings.analyticsOptIn,
                    onToggle = viewModel::setAnalytics
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("Privacy policy", onClick = onOpenPrivacy, modifier = Modifier.weight(1f), height = 42)
                    GlassButton("Terms", onClick = onOpenTerms, modifier = Modifier.weight(1f), height = 42)
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionHeader("AI provider")
        Spacer(Modifier.height(8.dp))
        GradientCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Key, null, tint = CatTalkColors.Violet200)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (ui.apiKeyPresent) "API key stored (encrypted)" else "No API key configured",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = settings.aiBaseUrl,
                    onValueChange = viewModel::setAiBaseUrl,
                    label = { Text("Base URL (https://…)") },
                    placeholder = { Text("https://api.openai.com/v1") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = settings.aiModel,
                    onValueChange = viewModel::setAiModel,
                    label = { Text("Model") },
                    placeholder = { Text("gpt-4o-mini") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton(
                        "Set API key",
                        onClick = { viewModel.showApiKeyDialog(true) },
                        modifier = Modifier.weight(1f),
                        height = 42
                    )
                    if (ui.apiKeyPresent) {
                        GlassButton(
                            "Remove key",
                            onClick = viewModel::clearApiKey,
                            modifier = Modifier.weight(1f),
                            height = 42
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Any OpenAI-compatible endpoint works. Without a key the app uses on-device " +
                        "analysis and rule-based interpretation — it never pretends to have AI it doesn't.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CatTalkColors.InkLow
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionHeader("Storage & data")
        Spacer(Modifier.height(8.dp))
        GradientCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                InfoRow("Saved conversations", "${ui.savedTurnCount} turns")
                InfoRow("Saved recordings", ui.recordingSize)
                InfoRow("Cache", ui.cacheSize)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton(
                        "Clear cache",
                        icon = Icons.Rounded.CleaningServices,
                        onClick = viewModel::clearCache,
                        modifier = Modifier.weight(1f),
                        height = 42
                    )
                    GlassButton(
                        "Delete everything",
                        icon = Icons.Rounded.DeleteForever,
                        onClick = { confirmDeleteAll = true },
                        modifier = Modifier.weight(1f),
                        height = 42
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionHeader("About")
        Spacer(Modifier.height(8.dp))
        GradientCard(Modifier.fillMaxWidth(), onClick = onOpenAbout) {
            Column(Modifier.padding(14.dp)) {
                Text("Cat Talk AI 1.0.0", style = MaterialTheme.typography.titleMedium)
                Text(
                    "A two-way cat companion. Interpretations are probabilistic, never medical advice.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(100.dp))
    }

    if (consentDialog) {
        AlertDialog(
            onDismissRequest = { consentDialog = false },
            title = { Text("Allow cloud AI?") },
            text = {
                Text(
                    "When cloud AI is on, Cat Talk AI sends your sentence and a numeric summary of " +
                        "acoustic features to the AI provider you configure (e.g. OpenAI). Audio is never " +
                        "uploaded. The provider's own privacy terms apply. You can turn this off at any time."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setCloudConsent(true)
                    viewModel.setCloudEnabled(true)
                    consentDialog = false
                }) { Text("I agree") }
            },
            dismissButton = {
                TextButton(onClick = { consentDialog = false }) { Text("No thanks") }
            }
        )
    }

    if (ui.showApiKeyDialog) {
        var key by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { viewModel.showApiKeyDialog(false) },
            title = { Text("API key") },
            text = {
                Column {
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        label = { Text("Paste your API key") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Stored encrypted with the Android Keystore. Never logged, never included in exports.",
                        style = MaterialTheme.typography.labelSmall,
                        color = CatTalkColors.InkLow
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.saveApiKey(key) }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { viewModel.showApiKeyDialog(false) }) { Text("Cancel") } }
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text(stringResource(R.string.settings_delete_all_title)) },
            text = { Text(stringResource(R.string.settings_delete_all_body)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAllHistory()
                    confirmDeleteAll = false
                }) { Text("Delete", color = CatTalkColors.Coral400) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("Cancel") } }
        )
    }

    ui.message?.let { msg ->
        AlertDialog(
            onDismissRequest = viewModel::dismissMessage,
            title = { Text("Done") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = viewModel::dismissMessage) { Text("OK") } }
        )
    }
}

@Composable
private fun LanguagePicker(
    title: String,
    subtitle: String,
    selected: SupportedLanguage,
    onSelect: (SupportedLanguage) -> Unit
) {
    GradientCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Language, null, tint = CatTalkColors.Violet200, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(subtitle, style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF8A82A6))
                }
                Text(selected.displayName, style = MaterialTheme.typography.labelLarge,
                    color = CatTalkColors.Violet200)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScrollCompat(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SupportedLanguage.entries.forEach { lang ->
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(
                                if (selected == lang) CatTalkColors.Violet400.copy(alpha = 0.3f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                            .clickable { onSelect(lang) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(lang.displayName, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.horizontalScrollCompat(): Modifier =
    // `horizontalScroll` is a Modifier factory; `this.then(...)` is redundant and
    // the fully-qualified call did not bring the symbol into scope.
    this.horizontalScroll(rememberScrollState())

@Composable
private fun SliderRow(label: String, value: Float, onChange: (Float) -> Unit, valueLabel: String) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = CatTalkColors.Violet200)
        }
        Slider(value = value, onValueChange = onChange, valueRange = 0f..1f)
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}
