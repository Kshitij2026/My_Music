package com.mymusicapp.ui.main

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.mymusicapp.ui.components.GenrePreferencesSheet
import com.mymusicapp.ui.components.GlassSurface
import com.mymusicapp.ui.components.HorizontalAlbumList
import com.mymusicapp.ui.components.HorizontalTrackList
import com.mymusicapp.ui.components.NothingBrandHeader
import com.mymusicapp.ui.components.SectionHeader
import com.mymusicapp.ui.components.TrackArtwork
import com.mymusicapp.ui.player.PlayerViewModel
import java.util.Calendar

@Composable
fun ListenNowScreen(
    viewModel: MainViewModel,
    playerViewModel: PlayerViewModel,
    glassEnabled: Boolean = true,
    onAppearanceClick: () -> Unit = {},
    onMoodClick: (String) -> Unit = {},
    onNavigateToLibrary: () -> Unit = {}
) {
    val listenNowTracks by viewModel.listenNowTracks.collectAsStateWithLifecycle()
    val spotifyTopCharts by viewModel.spotifyTopCharts.collectAsStateWithLifecycle()
    val youtubeTrending by viewModel.youtubeTrending.collectAsStateWithLifecycle()
    val newReleases by viewModel.newReleases.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val selectedGenres by viewModel.selectedGenres.collectAsStateWithLifecycle()
    val genreHomeTracks by viewModel.genreHomeTracks.collectAsStateWithLifecycle()
    val searchBasedQuery by viewModel.searchBasedHomeQuery.collectAsStateWithLifecycle()
    val searchBasedTracks by viewModel.searchBasedHomeTracks.collectAsStateWithLifecycle()
    val isLoadingHome by viewModel.isLoadingHome.collectAsStateWithLifecycle()
    var showGenreSheet by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        NothingBrandHeader(
            title = "Home",
            subtitle = "Good ${getTimeOfDay()}",
            glassEnabled = glassEnabled,
            onAppearanceClick = onAppearanceClick
        )

        if (isLoadingHome && listenNowTracks.isEmpty() && spotifyTopCharts.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else {
            val heroList = remember(spotifyTopCharts, listenNowTracks) {
                spotifyTopCharts.ifEmpty { listenNowTracks }
            }
            val recentList = remember(recentlyPlayed) { recentlyPlayed.take(10) }
            val picksList = remember(listenNowTracks) { listenNowTracks.take(12) }
            val releaseList = remember(newReleases, listenNowTracks) {
                newReleases.ifEmpty { listenNowTracks.drop(12).take(12) }
            }
            val curatedMixes = remember { getCuratedMixes() }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 180.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                val heroTrack = heroList.firstOrNull()
                if (heroTrack != null) {
                    item(key = "hero", contentType = "hero") {
                        FeaturedHeroCard(
                            track = heroTrack,
                            glassEnabled = glassEnabled,
                            onPlayClick = { playerViewModel.playTrack(heroTrack, heroList, 0) }
                        )
                    }
                }

                // Quick genre taste selector bar + full genre picker dialog trigger
                item(key = "genre_selector", contentType = "genre_chips") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = "Your Genres",
                            actionLabel = "Customize",
                            onSeeAllClick = { showGenreSheet = true }
                        )
                        val isDark = com.mymusicapp.ui.theme.LocalDarkTheme.current
                        val glassChipBorder = if (glassEnabled) {
                            androidx.compose.foundation.BorderStroke(
                                width = 0.75.dp,
                                color = if (isDark) Color.White.copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.10f)
                            )
                        } else null
                        val glassChipColors = FilterChipDefaults.filterChipColors(
                            containerColor = if (glassEnabled) {
                                if (isDark) Color(0x66222630) else Color(0x99FFFFFF)
                            } else Color.Transparent,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.onSurface,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White,
                            selectedLeadingIconColor = Color.White
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp)
                        ) {
                            item(key = "edit_genres_pill") {
                                FilterChip(
                                    selected = false,
                                    onClick = { showGenreSheet = true },
                                    label = { Text("Pick Genres") },
                                    border = glassChipBorder,
                                    colors = glassChipColors,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Tune,
                                            contentDescription = "Choose genres",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }
                            items(viewModel.availableGenres, key = { it.id }) { genre ->
                                val isSelected = selectedGenres.contains(genre.id)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.toggleGenre(genre.id) },
                                    label = { Text(genre.label) },
                                    border = if (isSelected) null else glassChipBorder,
                                    leadingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    } else null,
                                    colors = glassChipColors
                                )
                            }
                        }
                    }
                }

                if (searchBasedTracks.isNotEmpty() && searchBasedQuery.isNotBlank()) {
                    item(key = "search_personalized", contentType = "track_row") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "Because You Searched \"$searchBasedQuery\"",
                                actionLabel = "Search",
                                onSeeAllClick = { onMoodClick(searchBasedQuery) }
                            )
                            HorizontalTrackList(
                                tracks = searchBasedTracks,
                                playerViewModel = playerViewModel
                            )
                        }
                    }
                }

                selectedGenres.forEach { genreId ->
                    val option = viewModel.availableGenres.firstOrNull { it.id == genreId }
                    val genreTracks = genreHomeTracks[genreId].orEmpty()
                    if (option != null && genreTracks.isNotEmpty()) {
                        item(key = "genre_feed_$genreId", contentType = "track_row") {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                SectionHeader(
                                    title = "${option.label} For You",
                                    actionLabel = "Explore",
                                    onSeeAllClick = { onMoodClick(option.query) }
                                )
                                HorizontalTrackList(
                                    tracks = genreTracks,
                                    playerViewModel = playerViewModel
                                )
                            }
                        }
                    }
                }

                if (recentList.isNotEmpty()) {
                    item(key = "recent", contentType = "track_row") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "Recently Played",
                                onSeeAllClick = onNavigateToLibrary
                            )
                            HorizontalTrackList(
                                tracks = recentList,
                                playerViewModel = playerViewModel
                            )
                        }
                    }
                }

                if (spotifyTopCharts.isNotEmpty()) {
                    item(key = "spotify_top", contentType = "track_row") {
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
                    item(key = "youtube_trending", contentType = "track_row") {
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

                if (picksList.isNotEmpty()) {
                    item(key = "top_picks", contentType = "track_row") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "Top Picks For You",
                                onSeeAllClick = { onMoodClick("top hits") }
                            )
                            HorizontalTrackList(
                                tracks = picksList,
                                playerViewModel = playerViewModel
                            )
                        }
                    }
                } else if (spotifyTopCharts.isEmpty()) {
                    item(key = "retry_home", contentType = "retry") {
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

                item(key = "made_for_you", contentType = "album_row") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(title = "Made For You")
                        HorizontalAlbumList(
                            albums = curatedMixes,
                            onClick = { album -> onMoodClick(album.query) }
                        )
                    }
                }

                if (releaseList.isNotEmpty()) {
                    item(key = "new_releases", contentType = "track_row") {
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

    if (showGenreSheet) {
        GenrePreferencesSheet(
            availableGenres = viewModel.availableGenres,
            selectedGenreIds = selectedGenres,
            onToggleGenre = { viewModel.toggleGenre(it) },
            onDismiss = { showGenreSheet = false }
        )
    }
}

@Composable
fun FeaturedHeroCard(
    track: Track,
    glassEnabled: Boolean,
    onPlayClick: () -> Unit
) {
    GlassSurface(
        glassEnabled = glassEnabled,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable { onPlayClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFA243C).copy(alpha = if (glassEnabled) 0.28f else 0.42f),
                            Color(0xFF1F1625).copy(alpha = if (glassEnabled) 0.55f else 0.92f),
                            Color(0xFF121216).copy(alpha = if (glassEnabled) 0.65f else 0.96f)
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
                        Text("Play", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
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
