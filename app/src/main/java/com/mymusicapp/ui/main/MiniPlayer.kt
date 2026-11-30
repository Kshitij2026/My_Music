package com.mymusicapp.ui.main

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mymusicapp.R
import com.mymusicapp.data.model.Track
import com.mymusicapp.ui.player.MediaPlaybackService
import com.mymusicapp.ui.player.PlayerViewModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun MiniPlayer(
    track: Track,
    isPlaying: Boolean,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onExpandClick: () -> Unit
) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 8.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = colors.surfaceContainerHighest
        ),
        shape = androidx.compose.material3.MaterialTheme.shapes.medium
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable { onExpandClick() }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Track Info
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Artwork
                    AsyncImage(
                        model = track.artworkUrl,
                        contentDescription = track.title,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(androidx.compose.material3.MaterialTheme.shapes.small)
                    )

                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(12.dp))

                    // Title & Artist
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = track.title,
                            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
                        )
                    }
                }

                // Playback Controls
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Previous (disabled in mini player)
                    IconButton(onClick = { /* playerViewModel.playPrevious() */ }) {
                        Icon(
                            androidx.compose.material.icons.filled.SkipPrevious,
                            contentDescription = "Previous",
                            tint = colors.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    // Play/Pause
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clickable { onPlayPauseClick() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isPlaying) {
                                androidx.compose.material.icons.filled.Pause
                            } else {
                                androidx.compose.material.icons.filled.PlayArrow
                            },
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = colors.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    // Next
                    IconButton(onClick = onNextClick) {
                        Icon(
                            androidx.compose.material.icons.filled.SkipNext,
                            contentDescription = "Next",
                            tint = colors.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    // Expand/Collapse
                    IconButton(onClick = onExpandClick) {
                        Icon(
                            androidx.compose.material.icons.filled.Fullscreen,
                            contentDescription = "Expand player",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}