package com.aicattalk.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.aicattalk.app.navigation.CatTalkNavHost
import com.aicattalk.app.navigation.Destinations
import com.aicattalk.app.ui.CatTalkBottomBar
import com.aicattalk.core.designsystem.theme.CatTalkColors
import com.aicattalk.core.designsystem.theme.CatTalkTheme
import com.aicattalk.core.model.ThemeMode
import com.aicattalk.core.model.UserSettings
import androidx.compose.foundation.isSystemInDarkTheme

@Composable
fun CatTalkApp(state: AppUiState, onSettingsChanged: () -> Unit) {
    val dark = when (state.settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    CatTalkTheme(darkTheme = dark) {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val route = backStackEntry?.destination?.route
        val showBottomBar = Destinations.bottomBarRoutes.any { route?.startsWith(it) == true }

        Box(
            Modifier
                .fillMaxSize()
                .background(
                    if (dark) MaterialTheme.colorScheme.background
                    else MaterialTheme.colorScheme.background
                )
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (showBottomBar) {
                        CatTalkBottomBar(
                            currentRoute = route,
                            online = state.settings.cloudAiEnabled,
                            onNavigate = { dest ->
                                navController.navigate(dest) {
                                    popUpTo(Destinations.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            ) { padding ->
                CatTalkNavHost(
                    navController = navController,
                    settings = state.settings,
                    padding = padding,
                    onSettingsChanged = onSettingsChanged
                )
            }
        }
    }
}
