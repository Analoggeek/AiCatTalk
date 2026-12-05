package com.aicattalk.app.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.aicattalk.app.R
import com.aicattalk.app.navigation.Destinations
import com.aicattalk.core.designsystem.theme.CatTalkColors

private data class Tab(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector
)

private val tabs = listOf(
    Tab(Destinations.HOME, R.string.nav_home, Icons.Rounded.Home),
    Tab(Destinations.TRANSLATOR, R.string.nav_translator, Icons.Rounded.Translate),
    Tab(Destinations.HISTORY, R.string.nav_conversations, Icons.Rounded.History),
    Tab(Destinations.CAT_PROFILE, R.string.nav_my_cat, Icons.Rounded.Pets),
    Tab(Destinations.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings)
)

@Composable
fun CatTalkBottomBar(
    currentRoute: String?,
    online: Boolean,
    onNavigate: (String) -> Unit
) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val selected = currentRoute?.startsWith(tab.route) == true
                val label = stringResource(tab.labelRes)
                val scale by animateFloatAsState(if (selected) 1f else 0.94f, label = "tabScale")
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { if (!selected) onNavigate(tab.route) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.height(30.dp)) {
                        if (selected) {
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                CatTalkColors.Violet400.copy(alpha = 0.35f),
                                                CatTalkColors.Pink400.copy(alpha = 0.28f)
                                            )
                                        )
                                    )
                            )
                        }
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = label,
                            tint = if (selected) CatTalkColors.Violet200 else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp).scale(scale)
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) CatTalkColors.Violet200 else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
