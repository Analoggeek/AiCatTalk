package com.aicattalk.app.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.aicattalk.core.model.UserSettings
import com.aicattalk.feature.catprofile.CatProfileScreen
import com.aicattalk.feature.conversation.ConversationScreen
import com.aicattalk.feature.conversation.HistoryScreen
import com.aicattalk.feature.home.HomeScreen
import com.aicattalk.feature.settings.AboutScreen
import com.aicattalk.feature.settings.PrivacyPolicyScreen
import com.aicattalk.feature.settings.SettingsScreen
import com.aicattalk.feature.settings.TermsScreen
import com.aicattalk.feature.soundlibrary.SoundLibraryScreen
import com.aicattalk.feature.subscription.SubscriptionScreen
import com.aicattalk.feature.translator.CatToHumanScreen
import com.aicattalk.feature.translator.HumanToCatScreen

@Composable
fun CatTalkNavHost(
    navController: NavHostController,
    settings: UserSettings,
    padding: PaddingValues,
    onSettingsChanged: () -> Unit
) {
    NavHost(
        navController = navController,
        startDestination = Destinations.HOME
    ) {
        composable(Destinations.HOME) {
            HomeScreen(
                padding = padding,
                settings = settings,
                onHumanToCat = { navController.navigate(Destinations.TRANSLATOR) },
                onCatToHuman = { navController.navigate(Destinations.CAT_TO_HUMAN) },
                onStartTalking = { navController.navigate(Destinations.conversation()) },
                onOpenConversations = { navController.navigate(Destinations.HISTORY) },
                onOpenSoundLibrary = { navController.navigate(Destinations.SOUND_LIBRARY) },
                onOpenCatProfile = { navController.navigate(Destinations.CAT_PROFILE) },
                onOpenSubscription = { navController.navigate(Destinations.SUBSCRIPTION) },
                onOpenSettings = { navController.navigate(Destinations.SETTINGS) }
            )
        }
        composable(Destinations.TRANSLATOR) {
            HumanToCatScreen(
                padding = padding,
                settings = settings,
                onBack = navController::popBackStack
            )
        }
        composable(Destinations.CAT_TO_HUMAN) {
            CatToHumanScreen(
                padding = padding,
                settings = settings,
                onBack = navController::popBackStack
            )
        }
        composable(
            route = Destinations.CONVERSATION_MODE,
            arguments = listOf(navArgument("conversationId") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            })
        ) { entry ->
            ConversationScreen(
                padding = padding,
                settings = settings,
                initialConversationId = entry.arguments?.getString("conversationId"),
                onBack = navController::popBackStack,
                onOpenHistory = { navController.navigate(Destinations.HISTORY) }
            )
        }
        composable(Destinations.HISTORY) {
            HistoryScreen(
                padding = padding,
                onOpenConversation = { id -> navController.navigate(Destinations.conversation(id)) },
                onBack = navController::popBackStack
            )
        }
        composable(Destinations.CAT_PROFILE) {
            CatProfileScreen(
                padding = padding,
                onBack = navController::popBackStack,
                onUpgrade = { navController.navigate(Destinations.SUBSCRIPTION) }
            )
        }
        composable(Destinations.SOUND_LIBRARY) {
            SoundLibraryScreen(
                padding = padding,
                settings = settings,
                onBack = navController::popBackStack,
                onUpgrade = { navController.navigate(Destinations.SUBSCRIPTION) }
            )
        }
        composable(Destinations.SETTINGS) {
            SettingsScreen(
                padding = padding,
                onBack = navController::popBackStack,
                onOpenSubscription = { navController.navigate(Destinations.SUBSCRIPTION) },
                onOpenAbout = { navController.navigate(Destinations.ABOUT) },
                onOpenPrivacy = { navController.navigate(Destinations.PRIVACY) },
                onOpenTerms = { navController.navigate(Destinations.TERMS) }
            )
        }
        composable(Destinations.SUBSCRIPTION) {
            SubscriptionScreen(
                padding = padding,
                onBack = navController::popBackStack
            )
        }
        composable(Destinations.ABOUT) { AboutScreen(onBack = navController::popBackStack) }
        composable(Destinations.PRIVACY) { PrivacyPolicyScreen(onBack = navController::popBackStack) }
        composable(Destinations.TERMS) { TermsScreen(onBack = navController::popBackStack) }
    }
}
