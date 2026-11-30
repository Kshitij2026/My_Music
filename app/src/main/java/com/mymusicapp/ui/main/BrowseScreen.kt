package com.mymusicapp.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mymusicapp.ui.components.CommonComponents.BrowseCategorySection
import com.mymusicapp.ui.components.CommonComponents.BrowseHeader
import com.mymusicapp.ui.components.CommonComponents.CategoryCard
import com.mymusicapp.ui.player.MediaPlaybackService
import com.mymusicapp.ui.player.PlayerViewModel

@Composable
fun BrowseScreen(
    viewModel: MainViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    playerViewModel: PlayerViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    onTabSelected: () -> Unit
) {
    val categories = viewModel.browseCategories.collectAsStateWithLifecycle()
    val currentTrack = playerViewModel.currentTrack.collectAsStateWithLifecycle()
    val playbackState = playerViewModel.playbackState.collectAsStateWithLifecycle()
    val isPlaying = playbackState.value == com.mymusicapp.ui.player.MediaPlaybackService.PlaybackState.PLAYING

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 120.dp)
        ) {
            // Header
            BrowseHeader()

            // Categories Grid
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                items(categories.value) { category ->
                    BrowseCategorySection(category = category, playerViewModel = playerViewModel)
                }
            }
        }

        // Mini Player
        if (currentTrack.value != null) {
            MiniPlayer(
                track = currentTrack.value!!,
                isPlaying = isPlaying,
                onPlayPauseClick = { playerViewModel.playPause() },
                onNextClick = { playerViewModel.playNext() },
                onExpandClick = { /* Navigate to full player */ }
            )
        }
    }
}