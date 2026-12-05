package com.aicattalk.feature.soundlibrary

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aicattalk.core.designsystem.component.EmptyState
import com.aicattalk.core.designsystem.component.GradientCard
import com.aicattalk.core.designsystem.component.MetaChip
import com.aicattalk.core.designsystem.component.StatusPill
import com.aicattalk.core.designsystem.theme.CatTalkColors
import com.aicattalk.core.model.SoundAsset
import com.aicattalk.core.model.UserSettings
import com.aicattalk.feature.soundlibrary.R

@Composable
fun SoundLibraryScreen(
    padding: PaddingValues,
    settings: UserSettings,
    onBack: () -> Unit,
    onUpgrade: () -> Unit,
    viewModel: SoundLibraryViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().padding(padding).statusBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Column(Modifier.weight(1f)) {
                Text("Sound library", style = MaterialTheme.typography.titleLarge)
                Text(
                    "${results.size} clips · volume ${(settings.soundVolume * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = CatTalkColors.InkLow
                )
            }
            if (!state.isPremium) StatusPill("Free preview", CatTalkColors.Amber300)
        }

        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::onQueryChanged,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text(stringResource(R.string.sound_search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = CatTalkColors.InkLow) },
            shape = MaterialTheme.shapes.large,
            singleLine = true
        )

        Spacer(Modifier.height(8.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CategoryChip("All", state.categoryId == null) { viewModel.selectCategory(null) }
            viewModel.categories.forEach { category ->
                CategoryChip(category.title, state.categoryId == category.id) {
                    viewModel.selectCategory(category.id)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (results.isEmpty()) {
                item { EmptyState("Nothing here", "Try another word or category.") }
            }
            items(results, key = { it.id }) { asset ->
                AssetRow(
                    asset = asset,
                    playing = state.playingAssetId == asset.id,
                    favorite = asset.id in favorites,
                    locked = viewModel.isLocked(asset),
                    onPlay = { viewModel.play(asset) },
                    onFavorite = { viewModel.toggleFavorite(asset) },
                    onLocked = onUpgrade
                )
            }
            item {
                Text(
                    "Every clip ships with the app or is generated by the built-in engine. " +
                        "Replace with licensed recordings using the documented filenames — see AUDIO_LICENSING.md.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CatTalkColors.InkLow,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }
    }

    state.playingMissing?.let { missing ->
        if (missing == "premium") {
            AlertDialog(
                onDismissRequest = viewModel::dismissMissing,
                title = { Text(stringResource(R.string.sound_premium_title)) },
                text = { Text(stringResource(R.string.sound_premium_body)) },
                confirmButton = {
                    TextButton(onClick = { viewModel.dismissMissing(); onUpgrade() }) { Text(stringResource(R.string.sound_see_premium)) }
                },
                dismissButton = { TextButton(onClick = viewModel::dismissMissing) { Text("Not now") } }
            )
        } else {
            AlertDialog(
                onDismissRequest = viewModel::dismissMissing,
                title = { Text("Clip not installed") },
                text = {
                    Text(
                        "The audio file for this asset isn't bundled in this build. " +
                            "Add it to app/src/main/assets/cat_sounds/ (see assets/cat_sounds/README.md) " +
                            "or run tools/generate_procedural_cat_sounds.py. Playback is never faked."
                    )
                },
                confirmButton = { TextButton(onClick = viewModel::dismissMissing) { Text("OK") } }
            )
        }
    }
}

@Composable
private fun CategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(
                if (selected) CatTalkColors.Violet400.copy(alpha = 0.28f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) CatTalkColors.Violet200 else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AssetRow(
    asset: SoundAsset,
    playing: Boolean,
    favorite: Boolean,
    locked: Boolean,
    onPlay: () -> Unit,
    onFavorite: () -> Unit,
    onLocked: () -> Unit
) {
    GradientCard(Modifier.fillMaxWidth(), onClick = if (locked) onLocked else onPlay) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(
                        if (playing) CatTalkColors.Pink400.copy(alpha = 0.3f)
                        else CatTalkColors.Violet400.copy(alpha = 0.16f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    when {
                        locked -> Icons.Rounded.Lock
                        playing -> Icons.Rounded.Pause
                        else -> Icons.Rounded.PlayArrow
                    },
                    contentDescription = null,
                    tint = if (locked) CatTalkColors.InkLow else CatTalkColors.Violet200,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    asset.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MetaChip(asset.vocalization.displayName, CatTalkColors.Blue300)
                    MetaChip("${"%.1f".format(asset.durationMs / 1000f)}s", CatTalkColors.InkLow)
                }
            }
            IconButton(onClick = onFavorite) {
                Icon(
                    if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    "Favourite",
                    tint = if (favorite) CatTalkColors.Pink400 else CatTalkColors.InkLow,
                    modifier = Modifier.size(18.dp)
                )
            }
            Icon(
                Icons.Rounded.VolumeUp, null,
                tint = if (locked) CatTalkColors.InkLow else CatTalkColors.Violet200,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
