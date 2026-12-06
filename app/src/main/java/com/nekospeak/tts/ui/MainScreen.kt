package com.nekospeak.tts.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nekospeak.tts.data.DistributionModels
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.ui.navigation.Screen
import com.nekospeak.tts.ui.screens.SettingsScreen
import com.nekospeak.tts.ui.screens.VoicesScreen
import com.nekospeak.tts.ui.screens.VoiceRecorderScreen
import com.nekospeak.tts.ui.screens.OnboardingScreen
import com.nekospeak.tts.ui.screens.ModelManagerScreen

@Composable
fun MainScreen() {
    val navController = rememberNavController()
    val context = LocalContext.current
    val prefs = remember { PrefsManager.forApp(context) }
    
    val startDestination = remember { if (prefs.isOnboardingComplete) Screen.Voices.route else Screen.Onboarding.route }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    
    // Hide bottom bar on certain screens
    val hideBottomBarRoutes = listOf(
        Screen.Onboarding.route,
        Screen.VoiceRecorder.route,
        Screen.ModelManager.route
    )
    val showBottomBar = currentRoute != null && currentRoute !in hideBottomBarRoutes
    
    // Recorder returns an owned draft ID, never its disposable working path.
    var pendingCloneId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCloneName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    
    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                BottomNavBar(navController)
            }
        },
        contentWindowInsets = WindowInsets.navigationBars
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Onboarding.route) {
                OnboardingScreen(navController = navController)
            }
            
            composable(Screen.Voices.route) {
                VoicesScreen(
                    navController = navController,
                    pendingVoiceCloneData = pendingCloneId?.let { it to pendingCloneName },
                    onVoiceCloneHandled = { pendingCloneId = null; pendingCloneName = "" }
                )
            }
            
            composable(Screen.Settings.route) {
                SettingsScreen(navController = navController)
            }
            
            composable(Screen.ReaderOverrides.route) {
                com.nekospeak.tts.ui.screens.ReaderOverridesScreen(onBack = { navController.popBackStack() },onModels = { id -> navController.navigate(Screen.ModelManager.route + (id?.let { "?filter=${android.net.Uri.encode(it)}" } ?: "")) })
            }

            composable(Screen.Audio.route) {
                com.nekospeak.tts.ui.screens.AudioOutputScreen(navController = navController)
            }
            
            if (!DistributionModels.offlineOnly) composable(Screen.VoiceRecorder.route) {
                VoiceRecorderScreen(
                    onBack = {navController.popBackStack()},
                    onVoiceRecorded = { draftId, name ->
                        pendingCloneName = name; pendingCloneId = draftId
                    }
                )
            }
            
            if (!DistributionModels.offlineOnly) composable(Screen.ModelManager.route + "?filter={filter}", arguments=listOf(androidx.navigation.navArgument("filter"){ type=androidx.navigation.NavType.StringType;defaultValue="" })) { entry ->
                com.nekospeak.tts.ui.screens.ModelManagerScreen(navController = navController,initialQuery=entry.arguments?.getString("filter").orEmpty())
            }
        }
    }
}

@Composable
fun BottomNavBar(navController: NavHostController) {
    NavigationBar {
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry?.destination

        val items = listOf(
            Screen.Voices to Icons.AutoMirrored.Filled.List,
            Screen.Settings to Icons.Default.Settings
        )

        items.forEach { (screen, icon) ->
            NavigationBarItem(
                modifier = Modifier.testTag("tab:${screen.route}"),
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(screen.title) },
                selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true,
                onClick = {
                    navController.selectMainTab(screen)
                }
            )
        }
    }
}

internal fun androidx.navigation.NavController.selectMainTab(screen: Screen) {
    navigate(screen.route) {
        // After first-run Finish, Onboarding has been popped. Voices is the actual tab root.
        popUpTo(Screen.Voices.route) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
