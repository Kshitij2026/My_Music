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
import com.mymusicapp.data.model.Track
import com.mymusicapp.ui.components.CommonComponents.AlbumItem
import com.mymusicapp.ui.components.CommonComponents.HorizontalAlbumList
import com.mymusicapp.ui.components.CommonComponents.HorizontalTrackList
import com.mymusicapp.ui.components.CommonComponents.SectionHeader
import com.mymusicapp.ui.player.MediaPlaybackService
import com.mymusicapp.ui.player.PlayerViewModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun ListenNowScreen(
    viewModel: MainViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    playerViewModel: PlayerViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    onTabSelected: () -> Unit
) {
    val listenNowTracks = viewModel.listenNowTracks.collectAsStateWithLifecycle()
    val currentTrack = playerViewModel.currentTrack.collectAsStateWithLifecycle()
    val playbackState = playerViewModel.playbackState.collectAsStateWithLifecycle()
    val isPlaying = playbackState.value == MediaPlaybackService.PlaybackState.PLAYING

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 120.dp) // Space for mini player
        ) {
            // Header
            ListenNowHeader()

            // Content
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Recently Played Section
                if (listenNowTracks.value.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "Recently Played",
                            onSeeAllClick = { /* Navigate to recently played */ }
                        )
                    }
                    item {
                        HorizontalTrackList(
                            tracks = listenNowTracks.value.take(10),
                            playerViewModel = playerViewModel
                        )
                    }
                }

                // Made For You Section
                item {
                    SectionHeader(
                        title = "Made For You",
                        onSeeAllClick = { /* Navigate to personalized */ }
                    )
                }
                item {
                    HorizontalAlbumList(
                        albums = getMockAlbums(),
                        onClick = { /* Navigate to album */ }
                    )
                }

                // New Releases Section
                item {
                    SectionHeader(
                        title = "New Releases",
                        onSeeAllClick = { /* Navigate to new releases */ }
                    )
                }
                item {
                    HorizontalTrackList(
                        tracks = listenNowTracks.value.drop(10).take(10),
                        playerViewModel = playerViewModel
                    )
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

@Composable
fun ListenNowHeader() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Text(
            text = "Listen Now",
            style = androidx.compose.material3.MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 4.dp))
        Text(
            text = "Good ${getTimeOfDay()}",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun getTimeOfDay(): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "Morning"
        hour < 17 -> "Afternoon"
        hour < 21 -> "Evening"
        else -> "Night"
    }
}

private fun getMockAlbums(): List<AlbumItem> {
    return listOf(
        AlbumItem("1", "Chill Vibes", "Relaxing playlist", "mipmap://ic_album_placeholder"),
        AlbumItem("2", "Workout Mix", "High energy beats", "mipmap://ic_album_placeholder"),
        AlbumItem("3", "Focus Flow", "Deep concentration", "mipmap://ic_album_placeholder"),
        AlbumItem("4", "Evening Unwind", "Calm atmosphere", "mipmap://ic_album_placeholder")
    )
}