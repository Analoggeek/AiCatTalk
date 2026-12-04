package com.aicattalk.feature.conversation

import android.content.Intent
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aicattalk.core.common.toRelativeTime
import com.aicattalk.core.designsystem.component.EmptyState
import com.aicattalk.core.designsystem.component.GradientCard
import com.aicattalk.core.designsystem.component.MetaChip
import com.aicattalk.core.designsystem.component.SectionHeader
import com.aicattalk.core.designsystem.theme.CatTalkColors
import com.aicattalk.core.model.ConversationSummary
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.TurnDirection
import java.io.File
import com.aicattalk.feature.conversation.R

@Composable
fun HistoryScreen(
    padding: PaddingValues,
    onOpenConversation: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val summaries by viewModel.summaries.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDeleteAll by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .statusBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Column(Modifier.weight(1f)) {
                Text("Conversations", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Saved audio: ${state.audioUsage}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CatTalkColors.InkLow
                )
            }
            IconButton(onClick = { viewModel.exportConversation() }) {
                Icon(Icons.Rounded.FileDownload, "Export all", tint = CatTalkColors.Violet200)
            }
            IconButton(onClick = { confirmDeleteAll = true }) {
                Icon(Icons.Rounded.Delete, "Delete all", tint = CatTalkColors.Coral400)
            }
        }

        // search + filters
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::onQueryChanged,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text(stringResource(R.string.history_search_hint)) },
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
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChipCustom("All", state.direction == null) { viewModel.setDirection(null) }
            FilterChipCustom("You → Cat", state.direction == TurnDirection.HUMAN_TO_CAT) {
                viewModel.setDirection(TurnDirection.HUMAN_TO_CAT)
            }
            FilterChipCustom("Cat → You", state.direction == TurnDirection.CAT_TO_HUMAN) {
                viewModel.setDirection(TurnDirection.CAT_TO_HUMAN)
            }
            FilterChipCustom("★ Favourites", state.favoritesOnly) { viewModel.toggleFavorites() }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (state.searchMode) {
                item { SectionHeader("Search results (${state.results.size})") }
                if (state.results.isEmpty()) {
                    item { EmptyState("Nothing found", "Try a different word or clear the filters.") }
                }
                items(state.results, key = { "s-${it.id}" }) { turn ->
                    TurnRow(
                        turn = turn,
                        onFavorite = { viewModel.toggleFavorite(turn) },
                        onDelete = { viewModel.deleteTurn(turn) },
                        onOpen = { onOpenConversation(turn.conversationId) }
                    )
                }
            } else {
                item { SectionHeader("Recent conversations") }
                if (summaries.isEmpty()) {
                    item {
                        EmptyState(
                            title = "No conversations yet",
                            message = "Start talking from the home screen. Recordings are kept only if you enable saving."
                        )
                    }
                }
                items(summaries, key = { it.conversationId }) { summary ->
                    ConversationRow(
                        summary = summary,
                        onOpen = { onOpenConversation(summary.conversationId) },
                        onDelete = { viewModel.deleteConversation(summary.conversationId) },
                        onExport = { viewModel.exportConversation(summary.conversationId) }
                    )
                }
            }
        }
    }

    // export share sheet
    state.exportedFile?.let { path ->
        val file = File(path)
        AlertDialog(
            onDismissRequest = viewModel::dismissExport,
            title = { Text(stringResource(R.string.history_export_title)) },
            text = { Text(stringResource(R.string.history_export_done)) },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        val uri = FileProvider.getUriForFile(
                            context, "${context.packageName}.fileprovider", file
                        )
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share summary"))
                    }
                    viewModel.dismissExport()
                }) { Text("Share") }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissExport) { Text("Close") } }
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text(stringResource(R.string.history_delete_all_title)) },
            text = { Text(stringResource(R.string.history_delete_all_body)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAll()
                    confirmDeleteAll = false
                }) { Text("Delete all", color = CatTalkColors.Coral400) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun FilterChipCustom(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(
                if (selected) CatTalkColors.Violet400.copy(alpha = 0.25f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) CatTalkColors.Violet200 else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ConversationRow(
    summary: ConversationSummary,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit
) {
    GradientCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    summary.lastMessage.ifBlank { "Conversation" },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    summary.catName?.let {
                        MetaChip(it, CatTalkColors.Pink300)
                        Spacer(Modifier.width(6.dp))
                    }
                    MetaChip("${summary.turnCount} turns", CatTalkColors.Blue300)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        summary.lastTimestamp.toRelativeTime(),
                        style = MaterialTheme.typography.labelSmall,
                        color = CatTalkColors.InkLow
                    )
                }
            }
            IconButton(onClick = onExport) {
                Icon(Icons.Rounded.FileDownload, "Export", tint = CatTalkColors.InkLow, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, "Delete", tint = CatTalkColors.Coral400, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun TurnRow(
    turn: ConversationTurn,
    onFavorite: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit
) {
    GradientCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    turn.userText ?: turn.interpretation ?: "—",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MetaChip(
                        if (turn.direction == TurnDirection.HUMAN_TO_CAT) "You" else "Cat",
                        if (turn.direction == TurnDirection.HUMAN_TO_CAT) CatTalkColors.Blue300 else CatTalkColors.Pink300
                    )
                    turn.moodConfidence?.let {
                        Spacer(Modifier.width(6.dp))
                        MetaChip("${(it * 100).toInt()}%", CatTalkColors.Mint400)
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        turn.createdAt.toRelativeTime(),
                        style = MaterialTheme.typography.labelSmall,
                        color = CatTalkColors.InkLow
                    )
                }
            }
            IconButton(onClick = onFavorite) {
                Icon(
                    if (turn.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    "Favourite",
                    tint = if (turn.isFavorite) CatTalkColors.Pink400 else CatTalkColors.InkLow,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, "Delete", tint = CatTalkColors.Coral400, modifier = Modifier.size(18.dp))
            }
        }
    }
}
