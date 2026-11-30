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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mymusicapp.data.model.Track
import com.mymusicapp.ui.components.CommonComponents.CategoryCard
import com.mymusicapp.ui.components.CommonComponents.EmptyLibraryState
import com.mymusicapp.ui.components.CommonComponents.HorizontalPlaylistList
import com.mymusicapp.ui.components.CommonComponents.HorizontalTrackList
import com.mymusicapp.ui.components.CommonComponents.LibrarySectionHeader
import com.mymusicapp.ui.components.CommonComponents.LibraryHeader
import com.mymusicapp.ui.components.CommonComponents.PlaylistCard
import com.mymusicapp.ui.components.CommonComponents.SectionHeader
import com.mymusicapp.ui.components.CommonComponents.TrackCard
import com.mymusicapp.ui.player.MediaPlaybackService
import com.mymusicapp.ui.player.PlayerViewModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    viewModel: MainViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    playerViewModel: PlayerViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    onTabSelected: () -> Unit
) {
    val downloadedTracks = viewModel.downloadedTracks.collectAsStateWithLifecycle()
    val playlists = viewModel.playlists.collectAsStateWithLifecycle()
    val favoriteTracks = viewModel.favoriteTracks.collectAsStateWithLifecycle()
    val recentlyPlayed = viewModel.recentlyPlayed.collectAsStateWithLifecycle()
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
                .padding(bottom = 120.dp)
        ) {
            // Header
            LibraryHeader()

            // Content
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Downloaded Music Section
                item {
                    LibrarySectionHeader(
                        title = "Downloaded",
                        count = downloadedTracks.value.size,
                        onSeeAllClick = { /* Navigate to downloads */ }
                    )
                }

                if (downloadedTracks.value.isNotEmpty()) {
                    item {
                        HorizontalTrackList(
                            tracks = downloadedTracks.value.take(10),
                            playerViewModel = playerViewModel
                        )
                    }
                } else {
                    item {
                        EmptyLibraryState(
                            icon = androidx.compose.material.icons.filled.Download,
                            title = "No Downloads",
                            subtitle = "Download music to listen offline"
                        )
                    }
                }

                // Playlists Section
                item {
                    LibrarySectionHeader(
                        title = "Playlists",
                        count = playlists.value.size,
                        onSeeAllClick = { /* Navigate to playlists */ }
                    )
                }

                if (playlists.value.isNotEmpty()) {
                    item {
                        HorizontalPlaylistList(
                            playlists = playlists.value,
                            onClick = { /* Navigate to playlist */ }
                        )
                    }
                } else {
                    item {
                        EmptyLibraryState(
                            icon = androidx.compose.material.icons.filled.QueueMusic,
                            title = "No Playlists",
                            subtitle = "Create playlists to organize your music"
                        )
                    }
                }

                // Favorites Section
                item {
                    LibrarySectionHeader(
                        title = "Favorites",
                        count = favoriteTracks.value.size,
                        onSeeAllClick = { /* Navigate to favorites */ }
                    )
                }

                if (favoriteTracks.value.isNotEmpty()) {
                    item {
                        HorizontalTrackList(
                            tracks = favoriteTracks.value.take(10),
                            playerViewModel = playerViewModel
                        )
                    }
                } else {
                    item {
                        EmptyLibraryState(
                            icon = androidx.compose.material.icons.filled.Favorite,
                            title = "No Favorites",
                            subtitle = "Tap the heart icon to add songs to favorites"
                        )
                    }
                }

                // Recently Played Section
                item {
                    LibrarySectionHeader(
                        title = "Recently Played",
                        count = recentlyPlayed.value.size,
                        onSeeAllClick = { /* Navigate to recently played */ }
                    )
                }

                if (recentlyPlayed.value.isNotEmpty()) {
                    item {
                        HorizontalTrackList(
                            tracks = recentlyPlayed.value.take(10),
                            playerViewModel = playerViewModel
                        )
                    }
                } else {
                    item {
                        EmptyLibraryState(
                            icon = androidx.compose.material.icons.filled.History,
                            title = "Nothing Played Yet",
                            subtitle = "Your recently played music will appear here"
                        )
                    }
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
fun LibraryHeader() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Text(
            text = "Library",
            style = androidx.compose.material3.MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 4.dp))
        Text(
            text = "Your music collection",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun LibrarySectionHeader(
    title: String,
    count: Int,
    onSeeAllClick: () -> Unit
) {
    SectionHeader(
        title = title,
        count = count,
        onSeeAllClick = onSeeAllClick
    )
}