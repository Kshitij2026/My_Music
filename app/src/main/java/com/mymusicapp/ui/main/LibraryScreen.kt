package com.mymusicapp.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mymusicapp.data.model.PlaylistEntity
import com.mymusicapp.data.model.Track
import com.mymusicapp.ui.components.EmptyLibraryState
import com.mymusicapp.ui.components.HorizontalTrackList
import com.mymusicapp.ui.components.NothingBrandHeader
import com.mymusicapp.ui.components.PlaylistCard
import com.mymusicapp.ui.components.SectionHeader
import com.mymusicapp.ui.components.TrackArtwork
import com.mymusicapp.ui.player.PlayerViewModel

private sealed interface ActiveLibraryPlaylist {
    data object LikedSongs : ActiveLibraryPlaylist
    data object RecentlyPlayed : ActiveLibraryPlaylist
    data class Custom(val playlist: PlaylistEntity) : ActiveLibraryPlaylist
}

@Composable
fun LibraryScreen(
    viewModel: MainViewModel,
    playerViewModel: PlayerViewModel,
    glassEnabled: Boolean = true,
    onAppearanceClick: () -> Unit = {}
) {
    val downloadedTracks by viewModel.downloadedTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val favoriteTracks by viewModel.favoriteTracks.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var activePlaylist by remember { mutableStateOf<ActiveLibraryPlaylist?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        NothingBrandHeader(
            title = "Library",
            subtitle = "Your music collection",
            glassEnabled = glassEnabled,
            onAppearanceClick = onAppearanceClick
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 180.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            item(key = "playlists_section", contentType = "playlists") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BoxWeightWrapper(modifier = Modifier.weight(1f)) {
                            SectionHeader(
                                title = "Playlists",
                                count = 2 + playlists.size,
                                actionLabel = "New",
                                onSeeAllClick = { showCreatePlaylistDialog = true }
                            )
                        }
                        IconButton(
                            onClick = { showCreatePlaylistDialog = true },
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Create playlist",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp)
                    ) {
                        item(key = "smart_liked_songs") {
                            SmartPlaylistCard(
                                title = "Liked Songs",
                                songCount = favoriteTracks.size,
                                icon = Icons.Filled.Favorite,
                                gradientColors = listOf(Color(0xFFFA243C), Color(0xFF9E1242)),
                                artworkUrl = favoriteTracks.firstOrNull()?.artworkUrl,
                                onClick = { activePlaylist = ActiveLibraryPlaylist.LikedSongs }
                            )
                        }
                        item(key = "smart_recently_played") {
                            SmartPlaylistCard(
                                title = "Recently Played",
                                songCount = recentlyPlayed.size,
                                icon = Icons.Filled.History,
                                gradientColors = listOf(Color(0xFF5E5CE6), Color(0xFF28275A)),
                                artworkUrl = recentlyPlayed.firstOrNull()?.artworkUrl,
                                onClick = { activePlaylist = ActiveLibraryPlaylist.RecentlyPlayed }
                            )
                        }
                        items(playlists, key = { it.id }) { playlist ->
                            PlaylistCard(
                                playlist = playlist,
                                onClick = { activePlaylist = ActiveLibraryPlaylist.Custom(playlist) }
                            )
                        }
                    }
                }
            }

            item(key = "downloads_section", contentType = "track_row") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Downloaded",
                        count = downloadedTracks.size
                    )
                    if (downloadedTracks.isNotEmpty()) {
                        HorizontalTrackList(
                            tracks = downloadedTracks,
                            playerViewModel = playerViewModel
                        )
                    } else {
                        EmptyLibraryState(
                            icon = Icons.Filled.Download,
                            title = "No Downloads",
                            subtitle = "Download songs to listen offline"
                        )
                    }
                }
            }

            item(key = "favorites_section", contentType = "track_row") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Favorites",
                        count = favoriteTracks.size
                    )
                    if (favoriteTracks.isNotEmpty()) {
                        HorizontalTrackList(
                            tracks = favoriteTracks,
                            playerViewModel = playerViewModel
                        )
                    } else {
                        EmptyLibraryState(
                            icon = Icons.Filled.Favorite,
                            title = "No Favorites",
                            subtitle = "Tap the star icon to save your favorite songs"
                        )
                    }
                }
            }

            item(key = "recent_section", contentType = "track_row") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Recently Played",
                        count = recentlyPlayed.size
                    )
                    if (recentlyPlayed.isNotEmpty()) {
                        HorizontalTrackList(
                            tracks = recentlyPlayed,
                            playerViewModel = playerViewModel
                        )
                    } else {
                        EmptyLibraryState(
                            icon = Icons.Filled.History,
                            title = "Nothing Played Yet",
                            subtitle = "Songs you play will appear here"
                        )
                    }
                }
            }
        }
    }

    activePlaylist?.let { selection ->
        when (selection) {
            ActiveLibraryPlaylist.LikedSongs -> {
                PlaylistDetailSheet(
                    title = "Liked Songs",
                    subtitle = "All songs you've liked",
                    tracks = favoriteTracks,
                    canRemoveTracks = false,
                    canDeletePlaylist = false,
                    onPlayAll = {
                        if (favoriteTracks.isNotEmpty()) {
                            playerViewModel.playTrack(favoriteTracks.first(), favoriteTracks, 0)
                        }
                    },
                    onShufflePlay = {
                        if (favoriteTracks.isNotEmpty()) {
                            val shuffled = favoriteTracks.shuffled()
                            playerViewModel.playTrack(shuffled.first(), shuffled, 0)
                        }
                    },
                    onTrackClick = { idx, track ->
                        playerViewModel.playTrack(track, favoriteTracks, idx)
                    },
                    onRemoveTrack = {},
                    onDeletePlaylist = {},
                    onDismiss = { activePlaylist = null }
                )
            }
            ActiveLibraryPlaylist.RecentlyPlayed -> {
                PlaylistDetailSheet(
                    title = "Recently Played",
                    subtitle = "Your recent listening history",
                    tracks = recentlyPlayed,
                    canRemoveTracks = false,
                    canDeletePlaylist = false,
                    onPlayAll = {
                        if (recentlyPlayed.isNotEmpty()) {
                            playerViewModel.playTrack(recentlyPlayed.first(), recentlyPlayed, 0)
                        }
                    },
                    onShufflePlay = {
                        if (recentlyPlayed.isNotEmpty()) {
                            val shuffled = recentlyPlayed.shuffled()
                            playerViewModel.playTrack(shuffled.first(), shuffled, 0)
                        }
                    },
                    onTrackClick = { idx, track ->
                        playerViewModel.playTrack(track, recentlyPlayed, idx)
                    },
                    onRemoveTrack = {},
                    onDeletePlaylist = {},
                    onDismiss = { activePlaylist = null }
                )
            }
            is ActiveLibraryPlaylist.Custom -> {
                val customPlaylist = playlists.firstOrNull { it.id == selection.playlist.id } ?: selection.playlist
                val customTracks by viewModel.getPlaylistTracks(customPlaylist.id)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                PlaylistDetailSheet(
                    title = customPlaylist.name,
                    subtitle = customPlaylist.description.ifBlank { "Custom playlist" },
                    tracks = customTracks,
                    canRemoveTracks = true,
                    canDeletePlaylist = true,
                    onPlayAll = {
                        if (customTracks.isNotEmpty()) {
                            playerViewModel.playTrack(customTracks.first(), customTracks, 0)
                        }
                    },
                    onShufflePlay = {
                        if (customTracks.isNotEmpty()) {
                            val shuffled = customTracks.shuffled()
                            playerViewModel.playTrack(shuffled.first(), shuffled, 0)
                        }
                    },
                    onTrackClick = { idx, track ->
                        playerViewModel.playTrack(track, customTracks, idx)
                    },
                    onRemoveTrack = { track ->
                        viewModel.removeTrackFromPlaylist(customPlaylist.id, track.id)
                    },
                    onDeletePlaylist = {
                        viewModel.deletePlaylist(customPlaylist.id)
                        activePlaylist = null
                    },
                    onDismiss = { activePlaylist = null }
                )
            }
        }
    }

    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text("New Playlist") },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createPlaylist(newPlaylistName)
                        newPlaylistName = ""
                        showCreatePlaylistDialog = false
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SmartPlaylistCard(
    title: String,
    songCount: Int,
    icon: ImageVector,
    gradientColors: List<Color>,
    artworkUrl: String?,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(152.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(colors = gradientColors))
        ) {
            if (!artworkUrl.isNullOrBlank()) {
                TrackArtwork(
                    artworkUrl = artworkUrl,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(12.dp),
                    decodeSizePx = 320
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(colors = listOf(Color.Black.copy(alpha = 0.15f), gradientColors.last().copy(alpha = 0.78f))))
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "$songCount songs",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistDetailSheet(
    title: String,
    subtitle: String,
    tracks: List<Track>,
    canRemoveTracks: Boolean,
    canDeletePlaylist: Boolean,
    onPlayAll: () -> Unit,
    onShufflePlay: () -> Unit,
    onTrackClick: (Int, Track) -> Unit,
    onRemoveTrack: (Track) -> Unit,
    onDeletePlaylist: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$subtitle • ${tracks.size} songs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (canDeletePlaylist) {
                    IconButton(onClick = onDeletePlaylist) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Delete playlist",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (tracks.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onPlayAll,
                        modifier = Modifier.weight(1f),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play")
                    }
                    OutlinedButton(
                        onClick = onShufflePlay,
                        modifier = Modifier.weight(1f),
                        shape = CircleShape
                    ) {
                        Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Shuffle")
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(
                        items = tracks,
                        key = { index, track -> "${track.id}_$index" }
                    ) { index, track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onTrackClick(index, track) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtwork(
                                artworkUrl = track.artworkUrl,
                                contentDescription = track.title,
                                modifier = Modifier.size(46.dp),
                                shape = RoundedCornerShape(8.dp),
                                decodeSizePx = 128
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (canRemoveTracks) {
                                IconButton(onClick = { onRemoveTrack(track) }) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Remove from playlist",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                EmptyLibraryState(
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                    title = "Playlist Is Empty",
                    subtitle = "Use Add to Playlist on any song to add it here"
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun BoxWeightWrapper(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(modifier = modifier) {
        content()
    }
}
