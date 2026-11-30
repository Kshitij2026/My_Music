package com.mymusicapp.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mymusicapp.ui.components.AlbumItem
import com.mymusicapp.ui.components.HorizontalAlbumList
import com.mymusicapp.ui.components.HorizontalTrackList
import com.mymusicapp.ui.components.SectionHeader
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
    val newReleases by viewModel.newReleases.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val isLoadingHome by viewModel.isLoadingHome.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        ListenNowHeader()

        if (isLoadingHome && listenNowTracks.isEmpty()) {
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
                } else {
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
        AlbumItem("1", "Chill Vibes", "Relaxing mix", "", "chill lofi"),
        AlbumItem("2", "Workout Mix", "High energy beats", "", "workout hits"),
        AlbumItem("3", "Focus Flow", "Deep concentration", "", "instrumental focus"),
        AlbumItem("4", "Evening Unwind", "Calm acoustic", "", "acoustic evening")
    )
}
