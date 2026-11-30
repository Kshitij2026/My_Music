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
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    viewModel: MainViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    playerViewModel: PlayerViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    onTabSelected: () -> Unit
) {
    val searchQuery = viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults = viewModel.searchResults.collectAsStateWithLifecycle()
    val isSearching = viewModel.isSearching.collectAsStateWithLifecycle()
    val searchError = viewModel.searchError.collectAsStateWithLifecycle()
    val currentTrack = playerViewModel.currentTrack.collectAsStateWithLifecycle()
    val playbackState = playerViewModel.playbackState.collectAsStateWithLifecycle()
    val isPlaying = playbackState.value == MediaPlaybackService.PlaybackState.PLAYING

    var queryText by mutableStateOf("")
    val focusRequester = androidx.compose.ui.focus.FocusRequester()

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 120.dp)
        ) {
            // Search Bar
            SearchBar(
                queryText = queryText,
                onQueryChange = { queryText = it },
                onSearchClick = { viewModel.search(queryText) },
                focusRequester = focusRequester,
                isSearching = isSearching.value
            )

            // Search Results or Empty State
            if (queryText.isNotBlank()) {
                if (isSearching.value) {
                    SearchLoading()
                } else if (searchError.value != null) {
                    SearchError(error = searchError.value!!, onRetry = { viewModel.search(queryText) })
                } else if (searchResults.value.isEmpty()) {
                    SearchEmptyState()
                } else {
                    SearchResultsList(
                        tracks = searchResults.value,
                        playerViewModel = playerViewModel
                    )
                }
            } else {
                SearchSuggestions()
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
fun SearchBar(
    queryText: String,
    onQueryChange: (String) -> Unit,
    onSearchClick: () -> Unit,
    focusRequester: androidx.compose.ui.focus.FocusRequester,
    isSearching: Boolean
) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .height(56.dp)
    ) {
        androidx.compose.material3.TextField(
            value = queryText,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(end = 8.dp),
            placeholder = { Text("Search songs, artists, albums") },
            leadingIcon = { Icon(androidx.compose.material.icons.filled.Search, contentDescription = "Search") },
            trailingIcon = {
                if (queryText.isNotBlank()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(androidx.compose.material.icons.filled.Close, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = androidx.compose.ui.text.input.KeyboardOptions(
                imeAction = androidx.compose.ui.text.input.ImeAction.Search
            ),
            keyboardActions = androidx.compose.ui.text.input.KeyboardActions(
                onSearch = onSearchClick
            ),
            colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                containerColor = colors.surfaceContainerHighest,
                focusedContainerColor = colors.surfaceContainerHighest,
                unfocusedContainerColor = colors.surfaceContainerHighest
            )
        )

        if (queryText.isNotBlank()) {
            androidx.compose.material3.TextButton(onClick = onSearchClick) {
                Text("Search", style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun SearchLoading() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        androidx.compose.material3.CircularProgressIndicator(
            modifier = Modifier.size(48.dp),
            color = androidx.compose.material3.MaterialTheme.colorScheme.primary
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 16.dp))
        Text(
            text = "Searching...",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun SearchError(error: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            androidx.compose.material.icons.filled.ErrorOutline,
            contentDescription = "Error",
            modifier = Modifier.size(48.dp),
            tint = androidx.compose.material3.MaterialTheme.colorScheme.error
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 16.dp))
        Text(
            text = "Error: $error",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 16.dp))
        androidx.compose.material3.FilledButton(onClick = onRetry) {
            Text("Retry")
        }
    }
}

@Composable
fun SearchEmptyState() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            androidx.compose.material.icons.filled.MusicOff,
            contentDescription = "No results",
            modifier = Modifier.size(64.dp),
            tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 16.dp))
        Text(
            text = "No results found",
            style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 8.dp))
        Text(
            text = "Try a different search term",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
fun SearchResultsList(
    tracks: List<com.mymusicapp.data.model.Track>,
    playerViewModel: PlayerViewModel
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(tracks) { track ->
            SearchResultItem(
                track = track,
                onClick = { playerViewModel.playTrack(track, tracks, tracks.indexOf(track)) },
                onPlayClick = { playerViewModel.playTrack(track, tracks, tracks.indexOf(track)) },
                onAddToQueueClick = { playerViewModel.addToQueue(track) }
            )
        }
    }
}

@Composable
fun SearchResultItem(
    track: com.mymusicapp.data.model.Track,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    onAddToQueueClick: () -> Unit
) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Artwork
        AsyncImage(
            model = track.artworkUrl,
            contentDescription = track.title,
            modifier = Modifier
                .size(56.dp)
                .clip(androidx.compose.material3.MaterialTheme.shapes.small)
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(16.dp))

        // Track Info
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = track.title,
                style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 2.dp))
            Text(
                text = track.artist,
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 2.dp))
            Row {
                Text(
                    text = track.album,
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
                )
                if (track.source != null) {
                    Text(
                        text = " • ${track.source.name}",
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            }
        }

        // Duration
        Text(
            text = formatDuration(track.duration),
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))

        // Play Button
        androidx.compose.material3.IconButton(onClick = onPlayClick) {
            Icon(
                androidx.compose.material.icons.filled.PlayArrow,
                contentDescription = "Play",
                tint = colors.primary
            )
        }

        // More Options
        androidx.compose.material3.IconButton(onClick = onAddToQueueClick) {
            Icon(
                androidx.compose.material.icons.filled.AddCircleOutline,
                contentDescription = "Add to queue",
                tint = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SearchSuggestions() {
    val suggestions = listOf("Pop", "Rock", "Hip Hop", "Electronic", "Indie", "R&B", "Country", "Latin")
    val recentSearches = listOf("Taylor Swift", "The Beatles", "Drake", "Billie Eilish")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Browse by Genre
        item {
            VStack(spacing = 8.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Browse by Genre", style = androidx.compose.material3.MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(suggestions) { genre ->
                        GenreChip(label = genre)
                    }
                }
            }
        }

        // Recent Searches
        if (recentSearches.isNotEmpty()) {
            item {
                VStack(spacing = 8.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Recent Searches", style = androidx.compose.material3.MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        androidx.compose.material3.TextButton(onClick = { /* Clear history */ }) {
                            Text("Clear")
                        }
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(recentSearches) { search ->
                            RecentSearchItem(label = search)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GenreChip(label: String) {
    androidx.compose.material3.FilterChip(
        selected = false,
        onClick = { /* Search for genre */ },
        label = { Text(label, style = androidx.compose.material3.MaterialTheme.typography.labelLarge) },
        modifier = Modifier.height(40.dp)
    )
}

@Composable
fun RecentSearchItem(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .clickable { /* Search again */ }
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            androidx.compose.material.icons.filled.History,
            contentDescription = "Recent",
            tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp).padding(end = 16.dp)
        )
        Text(
            text = label,
            style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Icon(
            androidx.compose.material.icons.filled.NorthEast,
            contentDescription = "Search",
            tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
fun VStack(spacing: androidx.compose.ui.unit.Dp = 0.dp, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing), content = content)
}

private fun formatDuration(millis: Long): String {
    val seconds = (millis / 1000).toInt()
    val minutes = seconds / 60
    val secs = seconds % 60
    return String.format("%d:%02d", minutes, secs)
}