package com.singstudio.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.singstudio.app.ui.home.HomeScreen
import com.singstudio.app.ui.library.LibraryScreen
import com.singstudio.app.ui.practice.PracticeScreen
import com.singstudio.app.ui.recordings.RecordingsScreen
import com.singstudio.app.ui.settings.SettingsScreen

sealed class SingStudioTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    data object Home : SingStudioTab("home", "Home", Icons.Rounded.Home)
    data object Library : SingStudioTab("library", "Library", Icons.Rounded.LibraryMusic)
    data object Practice : SingStudioTab("practice", "Practice", Icons.Rounded.Mic)
    data object Recordings : SingStudioTab("recordings", "Recordings", Icons.Rounded.GraphicEq)
    data object Settings : SingStudioTab("settings", "Settings", Icons.Rounded.Settings)
}

private val bottomTabs = listOf(
    SingStudioTab.Home,
    SingStudioTab.Library,
    SingStudioTab.Practice,
    SingStudioTab.Recordings,
    SingStudioTab.Settings
)

@Composable
fun SingStudioNavHost() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openPracticeWithMedia: (Long?) -> Unit = { mediaId ->
        val route = if (mediaId != null && mediaId > 0L) {
            "practice?mediaId=$mediaId"
        } else {
            "practice"
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                bottomTabs.forEach { tab ->
                    val selected = currentRoute?.startsWith(tab.route) == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = { navigateToTab(tab.route) },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, maxLines = 1) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = SingStudioTab.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(SingStudioTab.Home.route) {
                HomeScreen(
                    onOpenPractice = openPracticeWithMedia,
                    onOpenLibrary = { navigateToTab(SingStudioTab.Library.route) },
                    onOpenRecordings = { navigateToTab(SingStudioTab.Recordings.route) }
                )
            }
            composable(SingStudioTab.Library.route) {
                LibraryScreen(
                    onOpenPractice = { id -> openPracticeWithMedia(id) }
                )
            }
            composable(
                route = "practice?mediaId={mediaId}",
                arguments = listOf(
                    navArgument("mediaId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    }
                )
            ) { entry ->
                val mediaId = entry.arguments?.getLong("mediaId")?.takeIf { it > 0L }
                PracticeScreen(mediaId = mediaId)
            }
            composable(SingStudioTab.Practice.route) {
                PracticeScreen(mediaId = null)
            }
            composable(SingStudioTab.Recordings.route) {
                RecordingsScreen()
            }
            composable(SingStudioTab.Settings.route) {
                SettingsScreen()
            }
        }
    }
}
