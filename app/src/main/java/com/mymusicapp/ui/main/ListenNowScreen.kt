package com.mymusicapp.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mymusicapp.data.api.SpotifyEmbedHelper
import com.mymusicapp.data.model.Track
import com.mymusicapp.ui.components.AlbumItem
import com.mymusicapp.ui.components.HorizontalAlbumList
import com.mymusicapp.ui.components.HorizontalTrackList
import com.mymusicapp.ui.components.SectionHeader
import com.mymusicapp.ui.components.TrackArtwork
import com.mymusicapp.ui.player.PlayerViewModel
import java.util.Calendar

@Composable
fun ListenNowScreen(
    viewModel: MainViewModel,
    playerViewModel: PlayerViewModel,
    onMoodClick: (String) -> Unit = {},
    onNavigateToLibrary: () -> Unit = {}
) {
    val listenNowTracks by viewModel.listenNowTracks.collectAsStateWithLifecycle()
    val spotifyTopCharts by viewModel.spotifyTopCharts.collectAsStateWithLifecycle()
    val youtubeTrending by viewModel.youtubeTrending.collectAsStateWithLifecycle()
    val newReleases by viewModel.newReleases.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val isLoadingHome by viewModel.isLoadingHome.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        ListenNowHeader()

        if (isLoadingHome && listenNowTracks.isEmpty() && spotifyTopCharts.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                val heroList = spotifyTopCharts.ifEmpty { listenNowTracks }
                val heroTrack = heroList.firstOrNull()
                if (heroTrack != null) {
                    item {
                        FeaturedHeroCard(
                            track = heroTrack,
                            onPlayClick = { playerViewModel.playTrack(heroTrack, heroList, 0) }
                        )
                    }
                }

                if (recentlyPlayed.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "Recently Played",
                                onSeeAllClick = onNavigateToLibrary
                            )
                            HorizontalTrackList(
                                tracks = recentlyPlayed.take(10),
                                playerViewModel = playerViewModel
                            )
                        }
                    }
                }

                if (spotifyTopCharts.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "Spotify Global Top 50",
                                onSeeAllClick = {
                                    onMoodClick("https://open.spotify.com/playlist/${SpotifyEmbedHelper.PLAYLIST_GLOBAL_TOP_50}")
                                }
                            )
                            HorizontalTrackList(
                                tracks = spotifyTopCharts,
                                playerViewModel = playerViewModel
                            )
                        }
                    }
                }

                if (youtubeTrending.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "YouTube Music Trending",
                                onSeeAllClick = { onMoodClick("trending songs") }
                            )
                            HorizontalTrackList(
                                tracks = youtubeTrending,
                                playerViewModel = playerViewModel
                            )
                        }
                    }
                }

                if (listenNowTracks.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "Top Picks For You",
                                onSeeAllClick = { onMoodClick("top hits") }
                            )
                            HorizontalTrackList(
                                tracks = listenNowTracks.take(12),
                                playerViewModel = playerViewModel
                            )
                        }
                    }
                } else if (spotifyTopCharts.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Could not load tracks right now",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(onClick = { viewModel.refreshHome() }) {
                                Text("Retry")
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(title = "Made For You")
                        HorizontalAlbumList(
                            albums = getCuratedMixes(),
                            onClick = { album -> onMoodClick(album.query) }
                        )
                    }
                }

                val releaseList = newReleases.ifEmpty { listenNowTracks.drop(12).take(12) }
                if (releaseList.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "New Releases",
                                onSeeAllClick = { onMoodClick("new releases") }
                            )
                            HorizontalTrackList(
                                tracks = releaseList,
                                playerViewModel = playerViewModel
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FeaturedHeroCard(
    track: Track,
    onPlayClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable { onPlayClick() },
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFA243C).copy(alpha = 0.42f),
                            Color(0xFF1F1625),
                            Color(0xFF121216)
                        )
                    )
                )
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TrackArtwork(
                    artworkUrl = track.artworkUrl,
                    contentDescription = track.title,
                    modifier = Modifier.size(96.dp),
                    shape = RoundedCornerShape(14.dp)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "SPOTLIGHT • ${track.source.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onPlayClick,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFA243C),
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play Full Track", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
fun ListenNowHeader() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Listen Now",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Good ${getTimeOfDay()}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun getTimeOfDay(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "Morning"
        hour < 17 -> "Afternoon"
        hour < 21 -> "Evening"
        else -> "Night"
    }
}

private fun getCuratedMixes(): List<AlbumItem> {
    return listOf(
        AlbumItem("1", "Spotify Top 50", "Global chart hits", "", "https://open.spotify.com/playlist/${SpotifyEmbedHelper.PLAYLIST_GLOBAL_TOP_50}"),
        AlbumItem("2", "Chill Vibes", "Relaxing mix", "", "chill lofi"),
        AlbumItem("3", "Workout Mix", "High energy beats", "", "workout hits"),
        AlbumItem("4", "Today's Top Hits", "Spotify editorial", "", "https://open.spotify.com/playlist/${SpotifyEmbedHelper.PLAYLIST_TODAYS_TOP_HITS}")
    )
}
