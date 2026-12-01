package com.mymusicapp.ui.main

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mymusicapp.MyMusicApplication
import com.mymusicapp.ui.player.MediaPlaybackService
import com.mymusicapp.ui.player.PlayerViewModel
import com.mymusicapp.ui.player.PlayerViewModelFactory
import com.mymusicapp.ui.theme.MyMusicAppTheme

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels {
        MainViewModelFactory((application as MyMusicApplication).getRepository())
    }

    private val playerViewModel: PlayerViewModel by viewModels {
        PlayerViewModelFactory((application as MyMusicApplication).getRepository())
    }

    private var isServiceBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? MediaPlaybackService.LocalBinder ?: return
            playerViewModel.attachService(binder.getService())
            isServiceBound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            playerViewModel.detachService()
            isServiceBound = false
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()

        setContent {
            MyMusicAppTheme {
                AppRoot(mainViewModel = mainViewModel, playerViewModel = playerViewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val intent = Intent(this, MediaPlaybackService::class.java)
        startService(intent)
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    override fun onStop() {
        super.onStop()
        if (isServiceBound) {
            unbindService(serviceConnection)
            playerViewModel.detachService()
            isServiceBound = false
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

@Composable
fun AppRoot(
    mainViewModel: MainViewModel,
    playerViewModel: PlayerViewModel
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "listen_now"
    val isPlayerOpen = currentRoute == "player"

    val currentTrack by playerViewModel.currentTrack.collectAsStateWithLifecycle()
    val playbackState by playerViewModel.playbackState.collectAsStateWithLifecycle()
    val currentPosition by playerViewModel.currentPosition.collectAsStateWithLifecycle()
    val totalDuration by playerViewModel.totalDuration.collectAsStateWithLifecycle()
    val errorMessage by playerViewModel.errorMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val miniProgress = if (totalDuration > 0) {
        (currentPosition.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    LaunchedEffect(errorMessage) {
        val message = errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        playerViewModel.clearError()
    }

    val navigateToTab = { route: String ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (!isPlayerOpen) {
                Column {
                    currentTrack?.let { track ->
                        MiniPlayer(
                            track = track,
                            isPlaying = playbackState == MediaPlaybackService.PlaybackState.PLAYING,
                            isBuffering = playbackState == MediaPlaybackService.PlaybackState.BUFFERING,
                            progress = miniProgress,
                            onPlayPauseClick = { playerViewModel.playPause() },
                            onNextClick = { playerViewModel.playNext() },
                            onExpandClick = { navController.navigate("player") }
                        )
                    }

                    BottomNavigationBar(
                        currentRoute = currentRoute,
                        onTabClick = { route -> navigateToTab(route) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = "listen_now"
            ) {
                composable("listen_now") {
                    ListenNowScreen(
                        viewModel = mainViewModel,
                        playerViewModel = playerViewModel,
                        onMoodClick = { query ->
                            mainViewModel.search(query)
                            navigateToTab("search")
                        },
                        onNavigateToLibrary = { navigateToTab("library") }
                    )
                }
                composable("browse") {
                    BrowseScreen(
                        viewModel = mainViewModel,
                        playerViewModel = playerViewModel,
                        onCategorySelected = { query ->
                            mainViewModel.search(query)
                            navigateToTab("search")
                        }
                    )
                }
                composable("search") {
                    SearchScreen(
                        viewModel = mainViewModel,
                        playerViewModel = playerViewModel
                    )
                }
                composable("library") {
                    LibraryScreen(
                        viewModel = mainViewModel,
                        playerViewModel = playerViewModel
                    )
                }
                composable("player") {
                    PlayerScreen(
                        playerViewModel = playerViewModel,
                        onCloseClick = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}

private data class BottomNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

@Composable
fun BottomNavigationBar(
    currentRoute: String,
    onTabClick: (String) -> Unit
) {
    val tabs = listOf(
        BottomNavItem("listen_now", "Listen Now", Icons.Filled.Home),
        BottomNavItem("browse", "Browse", Icons.Filled.Explore),
        BottomNavItem("search", "Search", Icons.Filled.Search),
        BottomNavItem("library", "Library", Icons.Filled.LibraryMusic)
    )

    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        tabs.forEach { tab ->
            val isSelected = currentRoute == tab.route
            NavigationBarItem(
                selected = isSelected,
                onClick = { onTabClick(tab.route) },
                icon = {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        modifier = Modifier.size(24.dp)
                    )
                },
                label = {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                )
            )
        }
    }
}
