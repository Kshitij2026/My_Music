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
import com.mymusicapp.ui.player.PlayerViewModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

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
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 0.dp, 16.dp, 24.dp),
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

@Composable
fun BrowseHeader() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Text(
            text = "Browse",
            style = androidx.compose.material3.MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 4.dp))
        Text(
            text = "Discover music by genre and mood",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun BrowseCategorySection(
    category: MainViewModel.BrowseCategory,
    playerViewModel: PlayerViewModel
) {
    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = category.title,
                style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            androidx.compose.material3.TextButton(onClick = { /* Search for category */ }) {
                Text("See All", style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
            }
        }

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 12.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
        ) {
            items(8) { index ->
                CategoryCard(
                    title = "${category.title} Mix ${index + 1}",
                    subtitle = "Playlist • ${(index + 1) * 10} songs",
                    artworkUrl = category.artworkUrl,
                    onClick = { /* Navigate to playlist */ }
                )
            }
        }
    }
}

@Composable
fun CategoryCard(
    title: String,
    subtitle: String,
    artworkUrl: String,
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
            AsyncImage(
                model = artworkUrl,
                contentDescription = title,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(androidx.compose.material3.MaterialTheme.shapes.medium)
            )

            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 8.dp))

            Text(
                text = title,
                style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            )

            Text(
                text = subtitle,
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