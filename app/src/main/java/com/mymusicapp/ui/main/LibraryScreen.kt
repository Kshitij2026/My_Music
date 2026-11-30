package com.mymusicapp.ui.main

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mymusicapp.R
import com.mymusicapp.data.model.Track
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
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 0.dp, 16.dp, 24.dp),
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
                            playerViewModel = playerViewModel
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = title,
                style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "$count items",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        androidx.compose.material3.TextButton(onClick = onSeeAllClick) {
            Text("See All", style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun HorizontalTrackList(
    tracks: List<Track>,
    playerViewModel: PlayerViewModel
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
    ) {
        items(tracks) { track ->
            TrackCard(
                track = track,
                onClick = { playerViewModel.playTrack(track, tracks, tracks.indexOf(track)) },
                onPlayClick = { playerViewModel.playTrack(track, tracks, tracks.indexOf(track)) }
            )
        }
    }
}

@Composable
fun HorizontalPlaylistList(
    playlists: List<com.mymusicapp.data.database.PlaylistEntity>,
    playerViewModel: PlayerViewModel
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
    ) {
        items(playlists) { playlist ->
            PlaylistCard(
                playlist = playlist,
                onClick = { /* Navigate to playlist */ }
            )
        }
    }
}

@Composable
fun PlaylistCard(
    playlist: com.mymusicapp.data.database.PlaylistEntity,
    onClick: () -> Unit
) {
    val cardWidth = 160.dp

    Card(
        modifier = Modifier
            .width(cardWidth)
            .fillMaxHeight()
            .clickable { onClick() },
        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer
        ),
        shape = androidx.compose.material3.MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Playlist Artwork (use first track or placeholder)
            playlist.artworkUrl?.let {
                AsyncImage(
                    model = it,
                    contentDescription = playlist.name,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(androidx.compose.material3.MaterialTheme.shapes.medium)
                )
            }

            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 8.dp))

            Text(
                text = playlist.name,
                style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            )

            Text(
                text = "${playlist.trackCount} songs",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, bottom = 8.dp)
            )
        }
    }
}

@Composable
fun TrackCard(
    track: Track,
    onClick: () -> Unit,
    onPlayClick: () -> Unit
) {
    val cardWidth = 160.dp

    Card(
        modifier = Modifier
            .width(cardWidth)
            .fillMaxHeight()
            .clickable { onClick() },
        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer
        ),
        shape = androidx.compose.material3.MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = track.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(androidx.compose.material3.MaterialTheme.shapes.medium)
            )

            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 8.dp))

            Text(
                text = track.title,
                style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            )

            Text(
                text = track.artist,
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, bottom = 8.dp)
            )
        }
    }
}

@Composable
fun EmptyLibraryState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            icon,
            contentDescription = title,
            modifier = Modifier.size(48.dp),
            tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        )
        Text(
            text = title,
            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = subtitle,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = androidx.compose.ui.text.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
    }
}