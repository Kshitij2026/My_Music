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
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mymusicapp.MyMusicApplication
import com.mymusicapp.ui.components.AppearanceSettingsSheet
import com.mymusicapp.ui.components.GlassSurface
import com.mymusicapp.ui.player.MediaPlaybackService
import com.mymusicapp.ui.player.PlayerViewModel
import com.mymusicapp.ui.player.PlayerViewModelFactory
import com.mymusicapp.ui.theme.MyMusicAppTheme

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels {
        val app = application as MyMusicApplication
        MainViewModelFactory(app, app.getRepository())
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
        preferHighRefreshRate()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        requestNotificationPermissionIfNeeded()

        setContent {
            val darkThemeEnabled by mainViewModel.darkThemeEnabled.collectAsStateWithLifecycle()
            MyMusicAppTheme(darkTheme = darkThemeEnabled) {
                AppRoot(
                    mainViewModel = mainViewModel,
                    playerViewModel = playerViewModel,
                    darkThemeEnabled = darkThemeEnabled
                )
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

    private fun preferHighRefreshRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val activeDisplay = display ?: return
            val currentMode = activeDisplay.mode
            val bestMode = activeDisplay.supportedModes
                .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                .maxByOrNull { it.refreshRate }
            if (bestMode != null && bestMode.modeId != currentMode.modeId) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = bestMode.modeId
                }
            }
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
    playerViewModel: PlayerViewModel,
    darkThemeEnabled: Boolean = true
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "listen_now"
    val isPlayerOpen = currentRoute == "player"

    val currentTrack by playerViewModel.currentTrack.collectAsStateWithLifecycle()
    val playbackState by playerViewModel.playbackState.collectAsStateWithLifecycle()
    val errorMessage by playerViewModel.errorMessage.collectAsStateWithLifecycle()
    val glassEffectEnabled by mainViewModel.glassEffectEnabled.collectAsStateWithLifecycle()
    val ambientModeEnabled by mainViewModel.ambientModeEnabled.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showAppearanceSheet by remember { mutableStateOf(false) }

    LaunchedEffect(errorMessage) {
        val message = errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        playerViewModel.clearError()
    }

    val navigateToTab = remember(navController) {
        { route: String ->
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(
                when {
                    glassEffectEnabled && darkThemeEnabled -> Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF1A0D14),
                            Color(0xFF0A0A0E),
                            Color(0xFF0F1219)
                        )
                    )
                    glassEffectEnabled && !darkThemeEnabled -> Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFF2F4),
                            Color(0xFFF6F6FA),
                            Color(0xFFEDF1F7)
                        )
                    )
                    else -> Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.colorScheme.surface
                        )
                    )
                }
            ),
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
        // Content spans full height so scrolling cards visibly pass underneath the floating Glass bars
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (isPlayerOpen) Modifier else Modifier.statusBarsPadding())
        ) {
            NavHost(
                navController = navController,
                startDestination = "listen_now",
                enterTransition = { fadeIn(animationSpec = tween(140)) },
                exitTransition = { fadeOut(animationSpec = tween(100)) },
                popEnterTransition = { fadeIn(animationSpec = tween(140)) },
                popExitTransition = { fadeOut(animationSpec = tween(100)) }
            ) {
                composable("listen_now") {
                    ListenNowScreen(
                        viewModel = mainViewModel,
                        playerViewModel = playerViewModel,
                        glassEnabled = glassEffectEnabled,
                        onAppearanceClick = { showAppearanceSheet = true },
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
                        glassEnabled = glassEffectEnabled,
                        onAppearanceClick = { showAppearanceSheet = true },
                        onCategorySelected = { query ->
                            mainViewModel.search(query)
                            navigateToTab("search")
                        }
                    )
                }
                composable("search") {
                    SearchScreen(
                        viewModel = mainViewModel,
                        playerViewModel = playerViewModel,
                        glassEnabled = glassEffectEnabled,
                        onAppearanceClick = { showAppearanceSheet = true }
                    )
                }
                composable("library") {
                    LibraryScreen(
                        viewModel = mainViewModel,
                        playerViewModel = playerViewModel,
                        glassEnabled = glassEffectEnabled,
                        onAppearanceClick = { showAppearanceSheet = true }
                    )
                }
                composable(
                    route = "player",
                    enterTransition = {
                        slideInVertically(
                            animationSpec = tween(240, easing = FastOutSlowInEasing),
                            initialOffsetY = { it / 2 }
                        ) + fadeIn(animationSpec = tween(180))
                    },
                    exitTransition = {
                        slideOutVertically(
                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                            targetOffsetY = { it / 2 }
                        ) + fadeOut(animationSpec = tween(150))
                    }
                ) {
                    PlayerScreen(
                        playerViewModel = playerViewModel,
                        glassEffectEnabled = glassEffectEnabled,
                        ambientModeEnabled = ambientModeEnabled,
                        onToggleGlassEffect = { mainViewModel.setGlassEffectEnabled(it) },
                        onToggleAmbientMode = { mainViewModel.setAmbientModeEnabled(it) },
                        onCloseClick = { navController.popBackStack() }
                    )
                }
            }
        }

        // Soft backdrop fade behind floating bars so passing art tints the glass without obscuring text
        if (!isPlayerOpen) {
            val fadeBase = if (darkThemeEnabled) Color(0xFF0A0A0E) else Color(0xFFF6F6FA)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .then(
                        if (glassEffectEnabled) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        fadeBase.copy(alpha = 0.72f),
                                        fadeBase.copy(alpha = 0.92f)
                                    )
                                )
                            )
                        } else {
                            Modifier.background(MaterialTheme.colorScheme.surface)
                        }
                    )
                    .navigationBarsPadding()
            ) {
                currentTrack?.let { track ->
                    MiniPlayer(
                        track = track,
                        isPlaying = playbackState == MediaPlaybackService.PlaybackState.PLAYING,
                        isBuffering = playbackState == MediaPlaybackService.PlaybackState.BUFFERING,
                        playerViewModel = playerViewModel,
                        glassEnabled = glassEffectEnabled,
                        onPlayPauseClick = { playerViewModel.playPause() },
                        onNextClick = { playerViewModel.playNext() },
                        onExpandClick = { navController.navigate("player") }
                    )
                }

                BottomNavigationBar(
                    currentRoute = currentRoute,
                    glassEnabled = glassEffectEnabled,
                    onTabClick = { route -> navigateToTab(route) }
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (isPlayerOpen) 16.dp else 148.dp)
        )
        }
    }

    if (showAppearanceSheet) {
        AppearanceSettingsSheet(
            glassEffectEnabled = glassEffectEnabled,
            ambientModeEnabled = ambientModeEnabled,
            darkThemeEnabled = darkThemeEnabled,
            onToggleGlassEffect = { mainViewModel.setGlassEffectEnabled(it) },
            onToggleAmbientMode = { mainViewModel.setAmbientModeEnabled(it) },
            onToggleDarkTheme = { mainViewModel.setDarkThemeEnabled(it) },
            onDismiss = { showAppearanceSheet = false }
        )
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
    glassEnabled: Boolean,
    onTabClick: (String) -> Unit
) {
    val tabs = listOf(
        BottomNavItem("listen_now", "Home", Icons.Filled.Home),
        BottomNavItem("browse", "Browse", Icons.Filled.Explore),
        BottomNavItem("search", "Search", Icons.Filled.Search),
        BottomNavItem("library", "Library", Icons.Filled.LibraryMusic)
    )

    GlassSurface(
        glassEnabled = glassEnabled,
        shape = RoundedCornerShape(26.dp),
        solidColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val isSelected = currentRoute == tab.route
                val tint = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onTabClick(tab.route) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(23.dp)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = tint
                    )
                }
            }
        }
    }
}
