package com.mymusicapp.ui.main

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mymusicapp.data.api.SpotifyEmbedHelper
import com.mymusicapp.data.model.Track
import com.mymusicapp.ui.components.AddToPlaylistSheet
import com.mymusicapp.ui.components.GlassSurface
import com.mymusicapp.ui.components.NothingBrandHeader
import com.mymusicapp.ui.components.TrackArtwork
import com.mymusicapp.ui.player.PlayerViewModel
import java.util.Locale

@Composable
fun SearchScreen(
    viewModel: MainViewModel,
    playerViewModel: PlayerViewModel,
    glassEnabled: Boolean = true,
    onAppearanceClick: () -> Unit = {}
) {
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val selectedSource by viewModel.selectedSourceFilter.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val searchError by viewModel.searchError.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val favoriteTracks by viewModel.favoriteTracks.collectAsStateWithLifecycle()
    val favoriteIds = remember(favoriteTracks) { favoriteTracks.map { it.id }.toSet() }
    val keyboardController = LocalSoftwareKeyboardController.current

    val filteredResults = remember(searchResults, selectedSource) {
        if (selectedSource == null) searchResults
        else searchResults.filter { it.source == selectedSource }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        NothingBrandHeader(
            title = "Search",
            glassEnabled = glassEnabled,
            onAppearanceClick = onAppearanceClick
        )

        SearchBar(
            queryText = searchQuery,
            glassEnabled = glassEnabled,
            onQueryChange = { viewModel.updateSearchQuery(it) },
            onSearchClick = {
                keyboardController?.hide()
                viewModel.search(searchQuery)
            }
        )

        if (searchResults.isNotEmpty() && !isSearching) {
            val availableSources = remember(searchResults) {
                searchResults.map { it.source }.distinct()
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedSource == null,
                        onClick = { viewModel.setSourceFilter(null) },
                        label = { Text("All (${searchResults.size})") }
                    )
                }
                items(availableSources) { source ->
                    FilterChip(
                        selected = selectedSource == source,
                        onClick = {
                            viewModel.setSourceFilter(if (selectedSource == source) null else source)
                        },
                        label = { Text(source.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
        }

        when {
            searchQuery.isNotBlank() && isSearching -> SearchLoading()
            searchQuery.isNotBlank() && searchError != null -> {
                SearchError(
                    error = searchError!!,
                    onRetry = { viewModel.search(searchQuery) }
                )
            }
            searchQuery.isNotBlank() && filteredResults.isEmpty() -> SearchEmptyState()
            searchQuery.isNotBlank() -> {
                SearchResultsList(
                    tracks = filteredResults,
                    searchQuery = searchQuery,
                    favoriteIds = favoriteIds,
                    playerViewModel = playerViewModel,
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onDownload = { viewModel.downloadTrack(it) }
                )
            }
            else -> {
                SearchSuggestions(
                    recentSearches = recentSearches,
                    onQuerySelected = { query ->
                        keyboardController?.hide()
                        viewModel.search(query)
                    },
                    onClearRecent = { viewModel.clearRecentSearches() }
                )
            }
        }
    }
}

@Composable
fun SearchBar(
    queryText: String,
    glassEnabled: Boolean,
    onQueryChange: (String) -> Unit,
    onSearchClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlassSurface(
            glassEnabled = glassEnabled,
            shape = RoundedCornerShape(14.dp),
            solidColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.weight(1f)
        ) {
            TextField(
                value = queryText,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Songs, artists, or Spotify link") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                trailingIcon = {
                    if (queryText.isNotBlank()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchClick() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    focusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }

        if (queryText.isNotBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = onSearchClick) {
                Text("Search", style = MaterialTheme.typography.labelLarge)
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
        CircularProgressIndicator(
            modifier = Modifier.size(44.dp),
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Searching YouTube, Spotify, JioSaavn & more...",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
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
            Icons.Filled.ErrorOutline,
            contentDescription = "Error",
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.error
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = error,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onRetry) {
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
            Icons.Filled.MusicOff,
            contentDescription = "No results",
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "No results found",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Try a different song, artist, or Spotify URL",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
fun SearchResultsList(
    tracks: List<Track>,
    searchQuery: String,
    favoriteIds: Set<String>,
    playerViewModel: PlayerViewModel,
    onToggleFavorite: (Track) -> Unit,
    onDownload: (Track) -> Unit
) {
    val playlists by playerViewModel.playlists.collectAsStateWithLifecycle()
    var playlistPickerTrack by remember { mutableStateOf<Track?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 180.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        itemsIndexed(
            items = tracks,
            key = { index, track -> "${track.id}_$index" },
            contentType = { _, _ -> "search_result" }
        ) { index, track ->
            SearchResultItem(
                track = track,
                isFavorite = favoriteIds.contains(track.id),
                onClick = {
                    val queue = com.mymusicapp.data.repository.buildSearchPlaybackQueue(
                        clickedTrack = track,
                        clickedIndex = index,
                        searchResults = tracks,
                        searchQuery = searchQuery
                    )
                    playerViewModel.playTrack(
                        track = track,
                        queue = queue,
                        index = 0,
                        searchContext = searchQuery
                    )
                },
                onAddToQueueClick = { playerViewModel.addToQueue(track) },
                onAddToPlaylistClick = { playlistPickerTrack = track },
                onToggleFavorite = { onToggleFavorite(track) },
                onDownloadClick = { onDownload(track) }
            )
        }
    }

    playlistPickerTrack?.let { selected ->
        AddToPlaylistSheet(
            track = selected,
            playlists = playlists,
            onAddToPlaylist = { playlistId ->
                playerViewModel.addTrackToPlaylist(playlistId, selected)
                playlistPickerTrack = null
            },
            onCreateAndAdd = { name ->
                playerViewModel.createPlaylistWithTrack(name, selected)
                playlistPickerTrack = null
            },
            onDismiss = { playlistPickerTrack = null }
        )
    }
}

@Composable
fun SearchResultItem(
    track: Track,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onAddToQueueClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownloadClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArtwork(
            artworkUrl = track.artworkUrl,
            contentDescription = track.title,
            modifier = Modifier.size(54.dp),
            shape = RoundedCornerShape(8.dp)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (track.album.isNotBlank()) {
                    Text(
                        text = track.album,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = " • ",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
                Text(
                    text = track.source.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primary.copy(alpha = 0.85f)
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        if (track.duration > 0) {
            Text(
                text = formatDuration(track.duration),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }

        IconButton(onClick = onClick) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "Play",
                tint = colors.primary
            )
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More options",
                    tint = colors.onSurfaceVariant
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Add to Playlist") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onAddToPlaylistClick()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Add to Queue") },
                    leadingIcon = { Icon(Icons.Filled.AddCircleOutline, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onAddToQueueClick()
                    }
                )
                DropdownMenuItem(
                    text = { Text(if (isFavorite) "Remove Favorite" else "Add to Favorites") },
                    leadingIcon = {
                        Icon(
                            if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onToggleFavorite()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Download") },
                    leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onDownloadClick()
                    }
                )
            }
        }
    }
}

@Composable
fun SearchSuggestions(
    recentSearches: List<String>,
    onQuerySelected: (String) -> Unit,
    onClearRecent: () -> Unit
) {
    val quickPicks = listOf(
        "Spotify Global Top 50" to "https://open.spotify.com/playlist/${SpotifyEmbedHelper.PLAYLIST_GLOBAL_TOP_50}",
        "Spotify Today's Hits" to "https://open.spotify.com/playlist/${SpotifyEmbedHelper.PLAYLIST_TODAYS_TOP_HITS}",
        "YouTube Music Hits" to "trending music 2025",
        "Pop" to "pop",
        "Bollywood" to "arijit singh",
        "Hip-Hop" to "hip hop",
        "Electronic" to "electronic",
        "Rock" to "rock"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 180.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Charts & Genres",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(quickPicks) { (label, query) ->
                        FilterChip(
                            selected = false,
                            onClick = { onQuerySelected(query) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        if (recentSearches.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent Searches",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    TextButton(onClick = onClearRecent) {
                        Text("Clear")
                    }
                }
            }

            items(recentSearches) { query ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onQuerySelected(query) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = query,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Filled.NorthEast,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

private fun formatDuration(millis: Long): String {
    if (millis <= 0) return ""
    val seconds = (millis / 1000).toInt()
    val minutes = seconds / 60
    val secs = seconds % 60
    return String.format(Locale.US, "%d:%02d", minutes, secs)
}
