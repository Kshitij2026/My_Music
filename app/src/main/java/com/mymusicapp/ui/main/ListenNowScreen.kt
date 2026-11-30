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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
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
import com.mymusicapp.ui.player.MediaPlaybackService
import com.mymusicapp.ui.player.PlayerViewModel
import com.mymusicapp.ui.theme.MyMusicAppTheme
import coil3.compose.AsyncImage
import coil3.compose.requestSuccessListener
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

    androidx.compose.foundation.layout.Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 120.dp) // Space for mini player
        ) {
            // Header
            ListenNowHeader()

            // Content
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 0.dp, 16.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Recently Played Section
                if (listenNowTracks.value.isNotEmpty()) {
                    SectionHeader(
                        title = "Recently Played",
                        onSeeAllClick = { /* Navigate to recently played */ }
                    )

                    HorizontalTrackList(
                        tracks = listenNowTracks.value.take(10),
                        playerViewModel = playerViewModel
                    )
                }

                // Made For You Section
                SectionHeader(
                    title = "Made For You",
                    onSeeAllClick = { /* Navigate to personalized */ }
                )

                HorizontalAlbumList(
                    albums = getMockAlbums(),
                    playerViewModel = playerViewModel
                )

                // New Releases Section
                SectionHeader(
                    title = "New Releases",
                    onSeeAllClick = { /* Navigate to new releases */ }
                )

                HorizontalTrackList(
                    tracks = listenNowTracks.value.drop(10).take(10),
                    playerViewModel = playerViewModel
                )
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
    androidx.compose.foundation.layout.Column(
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

@Composable
fun SectionHeader(
    title: String,
    onSeeAllClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        androidx.compose.material3.TextButton(onClick = onSeeAllClick) {
            Text("See All", style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun HorizontalTrackList(
    tracks: List<com.mymusicapp.data.model.Track>,
    playerViewModel: PlayerViewModel
) {
    androidx.compose.foundation.lazy.LazyRow(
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
fun TrackCard(
    track: com.mymusicapp.data.model.Track,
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
            // Artwork
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = track.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(androidx.compose.material3.MaterialTheme.shapes.medium)
            )

            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 8.dp))

            // Title
            Text(
                text = track.title,
                style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            )

            // Artist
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
fun HorizontalAlbumList(
    albums: List<AlbumItem>,
    playerViewModel: PlayerViewModel
) {
    androidx.compose.foundation.lazy.LazyRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
    ) {
        items(albums) { album ->
            AlbumCard(
                album = album,
                onClick = { /* Navigate to album */ }
            )
        }
    }
}

@Composable
fun AlbumCard(
    album: AlbumItem,
    onClick: () -> Unit
) {
    val cardWidth = 180.dp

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
            // Artwork
            AsyncImage(
                model = album.artworkUrl,
                contentDescription = album.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(androidx.compose.material3.MaterialTheme.shapes.medium)
            )

            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 8.dp))

            // Title
            Text(
                text = album.title,
                style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            )

            // Subtitle
            Text(
                text = album.subtitle,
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

data class AlbumItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String
)

private fun getMockAlbums(): List<AlbumItem> {
    return listOf(
        AlbumItem("1", "Chill Vibes", "Playlist • 50 songs", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg"),
        AlbumItem("2", "Workout Mix", "Playlist • 40 songs", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg"),
        AlbumItem("3", "Focus Flow", "Playlist • 60 songs", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg"),
        AlbumItem("4", "Throwback Hits", "Playlist • 100 songs", "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/7a/3b/2c/7a3b2c8d-1a2b-3c4d-5e6f-7a8b9c0d1e2f/cover.jpg/600x600bb.jpg")
    )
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