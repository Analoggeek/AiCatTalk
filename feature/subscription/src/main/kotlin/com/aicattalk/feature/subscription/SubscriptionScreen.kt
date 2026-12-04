package com.aicattalk.feature.subscription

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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aicattalk.core.designsystem.component.AnimatedCat
import com.aicattalk.core.designsystem.component.CatMoodVisual
import com.aicattalk.core.designsystem.component.GlassButton
import com.aicattalk.core.designsystem.component.GradientButton
import com.aicattalk.core.designsystem.component.GradientCard
import com.aicattalk.core.designsystem.theme.CatTalkColors
import com.aicattalk.core.model.FreeTierLimits
import com.aicattalk.core.model.SubscriptionTier

@Composable
fun SubscriptionScreen(
    padding: PaddingValues,
    onBack: () -> Unit,
    viewModel: SubscriptionViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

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
            Text("Cat Talk Premium", style = MaterialTheme.typography.titleLarge)
        }

        Spacer(Modifier.height(6.dp))

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AnimatedCat(CatMoodVisual.HAPPY, size = 140.dp)
        }
        Text(
            if (state.tier == SubscriptionTier.PREMIUM) "You're Premium 💜" else "Understand your cat, deeper",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
        Text(
            "Everything core stays free — including full cat → human analysis with the on-device engine.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
        )

        Spacer(Modifier.height(18.dp))

        PlanCard(
            title = "Free",
            price = "₹0",
            highlight = state.tier == SubscriptionTier.FREE,
            features = listOf(
                "Unlimited human → cat translation",
                "Cat → human analysis (on-device)",
                "${FreeTierLimits.MAX_CAT_PROFILES} cat profile",
                "3 sound categories",
                "${FreeTierLimits.CLOUD_RESPONSES_PER_MONTH} cloud AI readings / month"
            )
        )

        Spacer(Modifier.height(10.dp))

        PlanCard(
            title = "Premium",
            price = state.products.firstOrNull()?.price ?: "see store",
            highlight = state.tier == SubscriptionTier.PREMIUM,
            features = listOf(
                "Extended cloud AI analysis",
                "Unlimited cat profiles",
                "Full sound library + packs",
                "Advanced history & exports",
                "Priority improvements",
                "Support independent development"
            )
        )

        Spacer(Modifier.height(16.dp))

        if (state.tier != SubscriptionTier.PREMIUM) {
            GradientButton(
                text = if (state.purchaseInProgress) "Opening Play…" else "Go Premium",
                onClick = { state.products.firstOrNull()?.let { viewModel.purchase(it.productId) } },
                enabled = !state.purchaseInProgress,
                height = 56
            )
            if (!state.billingAvailable) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Google Play isn't available here, so purchases are disabled. " +
                        "The app never fakes a successful payment.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CatTalkColors.Amber300
                )
            }
        } else {
            GlassButton("Manage subscription in Play", onClick = onBack)
        }

        Spacer(Modifier.height(10.dp))
        GlassButton(
            if (state.isRestoring) "Restoring…" else "Restore purchases",
            onClick = viewModel::restore
        )

        Spacer(Modifier.height(14.dp))
        Text(
            "Subscriptions renew automatically through Google Play until cancelled. " +
                "This build ships without real product IDs configured — set them in the Play Console " +
                "and in BillingRepositoryImpl before publishing.",
            style = MaterialTheme.typography.labelSmall,
            color = CatTalkColors.InkLow
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "Cloud AI usage this month: ${state.monthlyUsage}",
            style = MaterialTheme.typography.labelSmall,
            color = CatTalkColors.InkLow
        )
        Spacer(Modifier.height(70.dp))
    }

    state.message?.let { msg ->
        AlertDialog(
            onDismissRequest = viewModel::dismissMessage,
            title = { Text("Play Billing") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = viewModel::dismissMessage) { Text("OK") } }
        )
    }
}

@Composable
private fun PlanCard(title: String, price: String, highlight: Boolean, features: List<String>) {
    GradientCard(Modifier.fillMaxWidth(), borderAlpha = if (highlight) 0.75f else 0.3f) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (highlight) {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(CatTalkColors.Amber300.copy(alpha = 0.18f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Star, null, tint = CatTalkColors.Amber300,
                            modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Current", style = MaterialTheme.typography.labelSmall,
                            color = CatTalkColors.Amber300)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(price, style = MaterialTheme.typography.titleMedium, color = CatTalkColors.Violet200)
            }
            Spacer(Modifier.height(8.dp))
            features.forEach { feature ->
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Check, null, tint = CatTalkColors.Mint400, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(feature, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
