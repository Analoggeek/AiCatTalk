package com.aicattalk.feature.catprofile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.aicattalk.core.designsystem.component.CatMoodVisual
import com.aicattalk.core.designsystem.component.AnimatedCat
import com.aicattalk.core.designsystem.component.EmptyState
import com.aicattalk.core.designsystem.component.GradientButton
import com.aicattalk.core.designsystem.component.GradientCard
import com.aicattalk.core.designsystem.component.MetaChip
import com.aicattalk.core.designsystem.theme.CatTalkColors
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.CatVocalization
import com.aicattalk.feature.catprofile.R

@Composable
fun CatProfileScreen(
    padding: PaddingValues,
    onBack: () -> Unit,
    onUpgrade: () -> Unit,
    viewModel: CatProfileViewModel = hiltViewModel()
) {
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf<CatProfile?>(null) }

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
            Text("My cats", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = viewModel::startCreate) {
                Icon(Icons.Rounded.Add, "Add cat", tint = CatTalkColors.Violet200)
            }
        }

        Spacer(Modifier.height(8.dp))

        if (profiles.isEmpty()) {
            GradientCard(Modifier.fillMaxWidth()) {
                EmptyState(
                    title = "Add your first cat",
                    message = "A profile lets the app use breed, age and personality only as gentle hints — never to pretend certainty."
                )
            }
            Spacer(Modifier.height(12.dp))
            GradientButton(text = "Create profile", icon = Icons.Rounded.Add, onClick = viewModel::startCreate)
        } else {
            profiles.forEach { profile ->
                ProfileCard(
                    profile = profile,
                    onActivate = { viewModel.setActive(profile) },
                    onEdit = { viewModel.startEdit(profile) },
                    onDelete = { confirmDelete = profile }
                )
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (state.isPremium) "Premium: unlimited cat profiles"
                else "Free plan: ${state.profileLimit} cat profile. Premium unlocks more.",
                style = MaterialTheme.typography.labelSmall,
                color = CatTalkColors.InkLow
            )
            if (!state.isPremium) {
                Spacer(Modifier.height(8.dp))
                GradientButton(text = "Unlock more profiles", onClick = onUpgrade, height = 48)
            }
        }

        Spacer(Modifier.height(40.dp))
        Text(
            "Profiles only nudge interpretations. Audio alone cannot prove hunger, affection or illness.",
            style = MaterialTheme.typography.labelSmall,
            color = CatTalkColors.InkLow
        )
        Spacer(Modifier.height(100.dp))
    }

    if (state.editor.visible) {
        ProfileEditorDialog(
            editor = state.editor,
            onUpdate = viewModel::updateEditor,
            onImagePicked = viewModel::onImagePicked,
            onPreview = viewModel::previewSound,
            onSave = viewModel::save,
            onDismiss = viewModel::closeEditor
        )
    }

    if (state.limitReached) {
        AlertDialog(
            onDismissRequest = viewModel::dismissLimit,
            title = { Text("Profile limit reached") },
            text = { Text("The free plan includes ${state.profileLimit} cat profile. Premium unlocks unlimited profiles and deeper analysis.") },
            confirmButton = { TextButton(onClick = { viewModel.dismissLimit(); onUpgrade() }) { Text("See Premium") } },
            dismissButton = { TextButton(onClick = viewModel::dismissLimit) { Text("Not now") } }
        )
    }

    confirmDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${profile.name}?") },
            text = { Text(stringResource(R.string.profile_deleted_note)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(profile)
                    confirmDelete = null
                }) { Text("Delete", color = CatTalkColors.Coral400) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ProfileCard(
    profile: CatProfile,
    onActivate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    GradientCard(Modifier.fillMaxWidth(), onClick = onActivate) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(CatTalkColors.Violet400.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                if (profile.imageUri != null) {
                    AsyncImage(
                        model = profile.imageUri,
                        contentDescription = profile.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp).clip(CircleShape)
                    )
                } else {
                    Icon(Icons.Rounded.Pets, null, tint = CatTalkColors.Violet200)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(profile.name, style = MaterialTheme.typography.titleMedium)
                    if (profile.isActive) {
                        Spacer(Modifier.width(6.dp))
                        MetaChip("Active", CatTalkColors.Mint400)
                    }
                }
                Text(
                    listOfNotNull(
                        profile.breed?.takeIf { it.isNotBlank() },
                        profile.personality.label,
                        profile.ageMonths?.let { if (it < 12) "$it mo" else "${it / 12} yr" },
                        profile.favoriteFood?.takeIf { it.isNotBlank() }?.let { "likes $it" }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, "Edit", tint = CatTalkColors.InkLow, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, "Delete", tint = CatTalkColors.Coral400, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun ProfileEditorDialog(
    editor: ProfileEditorState,
    onUpdate: ((ProfileEditorState) -> ProfileEditorState) -> Unit,
    onImagePicked: (String?) -> Unit,
    onPreview: (CatVocalization) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        onImagePicked(uri?.toString())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editor.editingId == 0L) "New cat" else "Edit cat") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(CatTalkColors.Violet400.copy(alpha = 0.2f))
                            .clickable {
                                picker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (editor.imageUri != null) {
                            AsyncImage(
                                model = editor.imageUri, contentDescription = "Cat photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(64.dp).clip(CircleShape)
                            )
                        } else {
                            Text("+ Photo", style = MaterialTheme.typography.labelSmall, color = CatTalkColors.Violet200)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Photo stays on this device.",
                        style = MaterialTheme.typography.labelSmall,
                        color = CatTalkColors.InkLow
                    )
                }
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = editor.name,
                    onValueChange = { v -> onUpdate { it.copy(name = v, error = null) } },
                    label = { Text("Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editor.ageMonths,
                        onValueChange = { v ->
                            if (v.all { it.isDigit() } || v.isEmpty()) onUpdate { it.copy(ageMonths = v.take(3), error = null) }
                        },
                        label = { Text("Age (months)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = editor.breed,
                        onValueChange = { v -> onUpdate { it.copy(breed = v.take(40)) } },
                        label = { Text("Breed") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = editor.favoriteFood,
                    onValueChange = { v -> onUpdate { it.copy(favoriteFood = v.take(40)) } },
                    label = { Text("Favourite food") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = editor.knownBehavior,
                    onValueChange = { v -> onUpdate { it.copy(knownBehavior = v.take(200)) } },
                    label = { Text(stringResource(R.string.profile_notes_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2
                )

                Spacer(Modifier.height(12.dp))
                Text("Gender", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CatProfile.Gender.entries.forEach { g ->
                        ChipOption(g.label, editor.gender == g) { onUpdate { s -> s.copy(gender = g) } }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Personality", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CatProfile.Personality.entries.forEach { p ->
                        ChipOption(p.label, editor.personality == p) { onUpdate { s -> s.copy(personality = p) } }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Preferred response sound", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        CatVocalization.SHORT_MEOW, CatVocalization.FRIENDLY_GREETING,
                        CatVocalization.SOFT_PURR, CatVocalization.EXCITED_CHIRP, CatVocalization.TRILL
                    ).forEach { v ->
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(
                                    if (editor.preferredSound == v) CatTalkColors.Violet400.copy(alpha = 0.3f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                )
                                .clickable {
                                    onUpdate { s -> s.copy(preferredSound = v) }
                                    onPreview(v)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(v.displayName, style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Rounded.VolumeUp, null, tint = CatTalkColors.Violet200,
                                modifier = Modifier.size(12.dp))
                        }
                    }
                }

                editor.error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.labelSmall, color = CatTalkColors.Coral400)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Profile details only adjust interpretation priors slightly. They never justify a definitive translation.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CatTalkColors.InkLow
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSave) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ChipOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(
                if (selected) CatTalkColors.Violet400.copy(alpha = 0.3f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(Icons.Rounded.Check, null, tint = CatTalkColors.Violet200, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
