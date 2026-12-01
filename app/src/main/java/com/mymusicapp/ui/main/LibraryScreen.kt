package com.mymusicapp.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mymusicapp.ui.components.EmptyLibraryState
import com.mymusicapp.ui.components.HorizontalPlaylistList
import com.mymusicapp.ui.components.HorizontalTrackList
import com.mymusicapp.ui.components.NothingBrandHeader
import com.mymusicapp.ui.components.SectionHeader
import com.mymusicapp.ui.player.PlayerViewModel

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
            item {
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

            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BoxWeightWrapper(modifier = Modifier.weight(1f)) {
                            SectionHeader(
                                title = "Playlists",
                                count = playlists.size,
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
                    if (playlists.isNotEmpty()) {
                        HorizontalPlaylistList(
                            playlists = playlists,
                            onClick = { /* Future playlist detail view */ }
                        )
                    } else {
                        EmptyLibraryState(
                            icon = Icons.AutoMirrored.Filled.QueueMusic,
                            title = "No Playlists",
                            subtitle = "Create playlists to organize your music"
                        )
                    }
                }
            }

            item {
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

            item {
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
private fun BoxWeightWrapper(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    androidx.compose.foundation.layout.Box(modifier = modifier) {
        content()
    }
}
