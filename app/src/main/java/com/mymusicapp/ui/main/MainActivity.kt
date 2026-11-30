package com.mymusicapp.ui.main

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mymusicapp.R
import com.mymusicapp.ui.theme.MyMusicAppTheme
import com.mymusicapp.ui.player.MediaPlaybackService
import com.mymusicapp.ui.player.PlayerScreen

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()
    private val playerViewModel: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyMusicAppTheme {
                Surface(
                    modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    AppNavHost(mainViewModel, playerViewModel)
                }
            }
        }
    }

    @Composable
    fun AppNavHost(mainViewModel: MainViewModel, playerViewModel: PlayerViewModel) {
        val navController = rememberNavController()
        val selectedTab = mainViewModel.selectedTab.collectAsStateWithLifecycle()

        NavHost(navController, startDestination = "listen_now") {
            composable("listen_now") {
                ListenNowScreen(
                    viewModel = mainViewModel,
                    playerViewModel = playerViewModel,
                    onTabSelected = { mainViewModel.setSelectedTab(0) }
                )
            }
            composable("browse") {
                BrowseScreen(
                    viewModel = mainViewModel,
                    playerViewModel = playerViewModel,
                    onTabSelected = { mainViewModel.setSelectedTab(1) }
                )
            }
            composable("search") {
                SearchScreen(
                    viewModel = mainViewModel,
                    playerViewModel = playerViewModel,
                    onTabSelected = { mainViewModel.setSelectedTab(2) }
                )
            }
            composable("library") {
                LibraryScreen(
                    viewModel = mainViewModel,
                    playerViewModel = playerViewModel,
                    onTabSelected = { mainViewModel.setSelectedTab(3) }
                )
            }
            composable("player") {
                PlayerScreen(playerViewModel = playerViewModel)
            }
        }

        // Bottom Navigation
        BottomNavigationBar(
            selectedTab = selectedTab.value,
            onTabClick = { index ->
                mainViewModel.setSelectedTab(index)
                navController.navigate(getRouteForTab(index)) {
                    popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        )
    }

    private fun getRouteForTab(index: Int): String {
        return when (index) {
            0 -> "listen_now"
            1 -> "browse"
            2 -> "search"
            3 -> "library"
            else -> "listen_now"
        }
    }
}

@Composable
fun BottomNavigationBar(
    selectedTab: Int,
    onTabClick: (Int) -> Unit
) {
    val tabs = listOf(
        BottomNavItem(0, "Listen Now", "ic_listen_now"),
        BottomNavItem(1, "Browse", "ic_browse"),
        BottomNavItem(2, "Search", "ic_search"),
        BottomNavItem(3, "Library", "ic_library")
    )

    androidx.compose.material3.BottomNavigation(
        backgroundColor = androidx.compose.ui.graphics.Color(
            androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHighest.toArgb()
        ),
        modifier = androidx.compose.ui.Modifier
            .fillMaxWidth()
            .height(72.dp)
            .padding(bottom = 8.dp)
    ) {
        tabs.forEach { tab ->
            val isSelected = selectedTab == tab.index
            BottomNavigationItem(
                icon = @Composable { Icon(tab.icon, contentDescription = tab.label) },
                label = @Composable { Text(tab.label, style = androidx.compose.material3.Typography.labelSmall) },
                selected = isSelected,
                onClick = { onTabClick(tab.index) },
                selectedContentColor = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                unselectedContentColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                alwaysShowLabel = true
            )
        }
    }
}

data class BottomNavItem(
    val index: Int,
    val label: String,
    val icon: String
)

@Composable
fun Icon(name: String, contentDescription: String) {
    androidx.compose.material.icons.filled.Icon(
        when (name) {
            "ic_listen_now" -> androidx.compose.material.icons.filled.Home
            "ic_browse" -> androidx.compose.material.icons.filled.Explore
            "ic_search" -> androidx.compose.material.icons.filled.Search
            "ic_library" -> androidx.compose.material.icons.filled.LibraryMusic
            else -> androidx.compose.material.icons.filled.Home
        },
        contentDescription = contentDescription,
        modifier = androidx.compose.ui.Modifier.size(24.dp)
    )
}