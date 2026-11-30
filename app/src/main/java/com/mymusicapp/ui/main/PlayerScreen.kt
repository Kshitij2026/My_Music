package com.mymusicapp.ui.main

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.blendMode
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.drawscope.drawRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mymusicapp.R
import com.mymusicapp.data.model.LyricLine
import com.mymusicapp.data.model.Track
import com.mymusicapp.ui.player.MediaPlaybackService
import com.mymusicapp.ui.player.PlayerViewModel
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.transform.Transformation
import coil3.transform.transformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PlayerScreen(
    playerViewModel: PlayerViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
) {
    val currentTrack = playerViewModel.currentTrack.collectAsStateWithLifecycle()
    val playbackState = playerViewModel.playbackState.collectAsStateWithLifecycle()
    val currentPosition = playerViewModel.currentPosition.collectAsStateWithLifecycle()
    val totalDuration = playerViewModel.totalDuration.collectAsStateWithLifecycle()
    val lyrics = playerViewModel.lyrics.collectAsStateWithLifecycle()
    val isPlaying = playbackState.value == MediaPlaybackService.PlaybackState.PLAYING
    val shuffleMode = playerViewModel.shuffleMode.collectAsStateWithLifecycle()
    val repeatMode = playerViewModel.repeatMode.collectAsStateWithLifecycle()
    val volume = playerViewModel.volume.collectAsStateWithLifecycle()

    // Dynamic colors from artwork
    val dominantColors by remember { mutableStateOf<DominantColors?>(null) }
    val artworkBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val context = LocalContext.current

    // Extract colors from artwork
    LaunchedEffect(currentTrack.value?.artworkUrl) {
        val url = currentTrack.value?.artworkUrl
        if (url != null) {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    val imageRequest = ImageRequest.Builder(context)
                        .data(url)
                        .target(512, 512)
                        .build()
                    val drawable = coil3.ImageLoader(context).execute(imageRequest).drawable
                    if (drawable != null) {
                        val bmp = Bitmap.createBitmap(drawable.intrinsicWidth, drawable.intrinsicHeight, Bitmap.Config.ARGB_8888)
                        val canvas = android.graphics.Canvas(bmp)
                        drawable.setBounds(0, 0, canvas.width, canvas.height)
                        drawable.draw(canvas)
                        bmp
                    } else null
                } catch (e: Exception) {
                    null
                }
            }

            if (bitmap != null) {
                artworkBitmap.value = bitmap
                val colors = extractDominantColors(bitmap)
                dominantColors.value = colors
            }
        }
    }

    val showLyrics = remember { mutableStateOf(false) }

    val backgroundColor = dominantColors?.vibrant?.toArgb() ?:
                         dominantColors?.muted?.toArgb() ?:
                         androidx.compose.material3.MaterialTheme.colorScheme.surface.toArgb()

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        // Background with dynamic gradient
        Box(
            modifier = Modifier.fillMaxSize()
        ) {
            // Full-screen artwork background
            AsyncImage(
                model = currentTrack.value?.artworkUrl,
                contentDescription = "Album artwork",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            // Gradient overlay for text readability
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // Apply a dark gradient overlay
                    }
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0x88000000),
                                Color(0xCC000000),
                                Color(0xFF000000)
                            ),
                            startY = 0f,
                            endY = 1f
                        )
                    )
            )

            // Dynamic color tint
            if (dominantColors != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(dominantColors!!.vibrant?.copy(alpha = 0.3f).toArgb() ?: Color.Transparent.toArgb()),
                                    Color(dominantColors!!.darkVibrant?.copy(alpha = 0.5f).toArgb() ?: Color.Transparent.toArgb()),
                                    Color(0xFF000000)
                                )
                            )
                        )
                )
            }
        }

        // Main Content
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Bar
            PlayerTopBar(
                onCloseClick = { /* Navigate back */ }
            )

            // Artwork & Track Info
            if (!showLyrics.value) {
                PlayerArtworkSection(
                    track = currentTrack.value,
                    artworkBitmap = artworkBitmap,
                    dominantColors = dominantColors
                )
            } else {
                PlayerLyricsSection(
                    lyrics = lyrics.value,
                    currentPosition = currentPosition.value,
                    dominantColors = dominantColors
                )
            }

            // Track Info (always visible when not in lyrics mode)
            if (!showLyrics.value && currentTrack.value != null) {
                PlayerTrackInfo(
                    track = currentTrack.value!!,
                    dominantColors = dominantColors,
                    onLyricsClick = { showLyrics.value = true }
                )
            }

            // Playback Controls
            PlayerControls(
                isPlaying = isPlaying,
                currentPosition = currentPosition.value,
                totalDuration = totalDuration.value,
                onPlayPauseClick = { playerViewModel.playPause() },
                onPreviousClick = { playerViewModel.playPrevious() },
                onNextClick = { playerViewModel.playNext() },
                onSeek = { position -> playerViewModel.seekTo(position) },
                onShuffleClick = { playerViewModel.toggleShuffle() },
                onRepeatClick = { playerViewModel.toggleRepeat() },
                shuffleMode = shuffleMode.value,
                repeatMode = repeatMode.value,
                dominantColors = dominantColors,
                onLyricsClick = { showLyrics.value = true }
            )

            // Volume Slider
            PlayerVolumeControl(
                volume = volume.value,
                onVolumeChange = { playerViewModel.setVolume(it) },
                dominantColors = dominantColors
            )

            // Queue button
            PlayerQueueButton(dominantColors = dominantColors)

            // Bottom spacing for navigation bar
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
fun PlayerTopBar(onCloseClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .height(56.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.IconButton(onClick = onCloseClick) {
            Icon(
                androidx.compose.material.icons.filled.Close,
                contentDescription = "Close player",
                tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp)
            )
        }

        Text(
            text = "Now Playing",
            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
        )

        androidx.compose.material3.IconButton(onClick = { /* Show menu */ }) {
            Icon(
                androidx.compose.material.icons.filled.MoreVert,
                contentDescription = "More options",
                tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun PlayerArtworkSection(
    track: Track?,
    artworkBitmap: Bitmap?,
    dominantColors: DominantColors?
) {
    val artworkSize = 280.dp

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 24.dp))

        Box(
            modifier = Modifier.size(artworkSize),
            contentAlignment = Alignment.Center
        ) {
            // Shadow/glow effect
            if (dominantColors != null) {
                Box(
                    modifier = Modifier
                        .size(artworkSize)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    Color(dominantColors.vibrant?.copy(alpha = 0.4f).toArgb() ?: Color.Transparent.toArgb()),
                                    Color.Transparent
                                ),
                                center = androidx.compose.ui.geometry.Offset(artworkSize.value / 2, artworkSize.value / 2),
                                radius = artworkSize.value * 0.7f
                            )
                        )
                        .clip(androidx.compose.foundation.shape.CircleShape)
                )
            }

            // Artwork
            AsyncImage(
                model = track?.artworkUrl,
                contentDescription = track?.title ?: "Album artwork",
                modifier = Modifier
                    .size(artworkSize)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .shadow(20.dp, RoundedCornerShape(8.dp), androidx.compose.material3.MaterialTheme.colorScheme.shadow.toArgb())
            )
        }

        // Animated equalizer bars when playing
        if (track != null) {
            AnimatedEqualizer()
        }
    }
}

@Composable
fun AnimatedEqualizer() {
    val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "")
    val barHeights = (0..4).map { index ->
        infiniteTransition.animateFloat(
            initialValue = 0.3f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = 600 + index * 100,
                    easing = androidx.compose.animation.core.LinearEasing
                ),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
            ),
            label = "bar$index"
        )
    }

    Row(
        modifier = Modifier
            .padding(top = 16.dp)
            .height(24.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        barHeights.forEachIndexed { index, height ->
            androidx.compose.animation.graphics.vector.AnimatedVector(
                // Simple bar representation
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleY = height.value
                        transformOrigin = androidx.compose.ui.graphics.transformOrigin(0.5f, 1f)
                    }
                    .background(
                        androidx.compose.material3.MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(2.dp)
                    )
            )
        }
    }
}

@Composable
fun PlayerTrackInfo(
    track: Track,
    dominantColors: DominantColors?,
    onLyricsClick: () -> Unit
) {
    val textColor = dominantColors?.vibrant?.copy(alpha = 0.9f)
        ?: androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    val secondaryColor = dominantColors?.muted?.copy(alpha = 0.7f)
        ?: androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = track.title,
            style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = textColor,
            textAlign = androidx.compose.ui.text.TextAlign.Center,
            maxLines = 2,
            overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 4.dp))

        Text(
            text = track.artist,
            style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
            color = secondaryColor,
            textAlign = androidx.compose.ui.text.TextAlign.Center,
            maxLines = 1,
            overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 4.dp))

        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = track.album,
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                color = secondaryColor.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
            )

            if (track.source != null) {
                Text(
                    text = " • ",
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = secondaryColor.copy(alpha = 0.5f)
                )
                Text(
                    text = track.source.name,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = secondaryColor.copy(alpha = 0.5f)
                )
            }
        }

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 16.dp))

        // Lyrics button
        androidx.compose.material3.OutlinedButton(
            onClick = onLyricsClick,
            modifier = Modifier.width(120.dp),
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                contentColor = textColor,
                containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = 0.1f),
                borderColor = textColor.copy(alpha = 0.3f)
            ),
            shape = androidx.compose.material3.MaterialTheme.shapes.full
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    androidx.compose.material.icons.filled.Lyrics,
                    contentDescription = "Lyrics",
                    tint = textColor,
                    modifier = Modifier.size(18.dp).padding(end = 8.dp)
                )
                Text(
                    text = "Lyrics",
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    color = textColor
                )
            }
        }
    }
}

@Composable
fun PlayerLyricsSection(
    lyrics: List<LyricLine>,
    currentPosition: Long,
    dominantColors: DominantColors?
) {
    val textColor = dominantColors?.vibrant?.copy(alpha = 0.9f)
        ?: androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    val secondaryColor = dominantColors?.muted?.copy(alpha = 0.7f)
        ?: androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
    val highlightColor = dominantColors?.vibrant
        ?: androidx.compose.material3.MaterialTheme.colorScheme.primary

    // Find current lyric line
    val currentLineIndex = remember(currentPosition, lyrics) {
        lyrics.indexOfFirst { line ->
            line.timestamp <= currentPosition &&
            (lyrics.indexOf(line) == lyrics.lastIndex || lyrics[lyrics.indexOf(line) + 1].timestamp > currentPosition)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Lyrics",
            style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = textColor
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 24.dp))

        if (lyrics.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    androidx.compose.material.icons.filled.Lyrics,
                    contentDescription = "No lyrics",
                    tint = secondaryColor.copy(alpha = 0.4f),
                    modifier = Modifier.size(64.dp)
                )
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 16.dp))
                Text(
                    text = "No lyrics available",
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                    color = secondaryColor
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .width(300.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                userScrollEnabled = true
            ) {
                items(lyrics) { line ->
                    val isCurrent = lyrics.indexOf(line) == currentLineIndex
                    LyricLineItem(
                        line = line,
                        isCurrent = isCurrent,
                        textColor = textColor,
                        highlightColor = highlightColor,
                        secondaryColor = secondaryColor
                    )
                }
            }
        }
    }
}

@Composable
fun LyricLineItem(
    line: LyricLine,
    isCurrent: Boolean,
    textColor: Color,
    highlightColor: Color,
    secondaryColor: Color
) {
    Text(
        text = if (line.text.isBlank()) "♪" else line.text,
        style = androidx.compose.material3.MaterialTheme.typography.bodyLarge.copy(
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
            fontSize = if (isCurrent) 18.sp else 16.sp
        ),
        color = if (isCurrent) highlightColor else textColor.copy(alpha = if (isCurrent) 1f else 0.6f),
        textAlign = androidx.compose.ui.text.TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .animateContentSize()
    )
}

@Composable
fun PlayerControls(
    isPlaying: Boolean,
    currentPosition: Long,
    totalDuration: Long,
    onPlayPauseClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffleClick: () -> Unit,
    onRepeatClick: () -> Unit,
    shuffleMode: Boolean,
    repeatMode: Int, // 0=off, 1=all, 2=one
    dominantColors: DominantColors?,
    onLyricsClick: () -> Unit
) {
    val controlColor = dominantColors?.vibrant
        ?: androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    val secondaryColor = dominantColors?.muted
        ?: androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Progress Bar
        PlayerProgressBar(
            currentPosition = currentPosition,
            totalDuration = totalDuration,
            onSeek = onSeek,
            progressColor = controlColor,
            bufferColor = controlColor.copy(alpha = 0.3f),
            trackColor = secondaryColor.copy(alpha = 0.3f)
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 16.dp))

        // Main Controls
        Row(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Shuffle
            androidx.compose.material3.IconButton(onClick = onShuffleClick) {
                Icon(
                    androidx.compose.material.icons.filled.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (shuffleMode) controlColor else secondaryColor.copy(alpha = 0.5f),
                    modifier = Modifier.size(24.dp)
                )
            }

            // Previous
            androidx.compose.material3.IconButton(onClick = onPreviousClick) {
                Icon(
                    androidx.compose.material.icons.filled.SkipPrevious,
                    contentDescription = "Previous",
                    tint = controlColor,
                    modifier = Modifier.size(36.dp)
                )
            }

            // Play/Pause (Large)
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clickable { onPlayPauseClick() },
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.Canvas(modifier = Modifier.size(64.dp)) {
                    // Background circle
                    drawCircle(
                        color = controlColor.copy(alpha = 0.15f),
                        radius = 32.dp.toPx(),
                        center = androidx.compose.ui.geometry.Offset(32.dp.toPx(), 32.dp.toPx())
                    )
                }

                Icon(
                    if (isPlaying) {
                        androidx.compose.material.icons.filled.Pause
                    } else {
                        androidx.compose.material.icons.filled.PlayArrow
                    },
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = controlColor,
                    modifier = Modifier.size(32.dp)
                )
            }

            // Next
            androidx.compose.material3.IconButton(onClick = onNextClick) {
                Icon(
                    androidx.compose.material.icons.filled.SkipNext,
                    contentDescription = "Next",
                    tint = controlColor,
                    modifier = Modifier.size(36.dp)
                )
            }

            // Repeat
            androidx.compose.material3.IconButton(onClick = onRepeatClick) {
                Icon(
                    when (repeatMode) {
                        1 -> androidx.compose.material.icons.filled.Repeat
                        2 -> androidx.compose.material.icons.filled.RepeatOne
                        else -> androidx.compose.material.icons.filled.Repeat
                    },
                    contentDescription = when (repeatMode) {
                        1 -> "Repeat all"
                        2 -> "Repeat one"
                        else -> "Repeat off"
                    },
                    tint = if (repeatMode != 0) controlColor else secondaryColor.copy(alpha = 0.5f),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 16.dp))

        // Lyrics Button
        androidx.compose.material3.TextButton(onClick = onLyricsClick) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    androidx.compose.material.icons.filled.Lyrics,
                    contentDescription = "Lyrics",
                    tint = secondaryColor,
                    modifier = Modifier.size(20.dp).padding(end = 8.dp)
                )
                Text(
                    text = "Lyrics",
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    color = secondaryColor
                )
            }
        }
    }
}

@Composable
fun PlayerProgressBar(
    currentPosition: Long,
    totalDuration: Long,
    onSeek: (Long) -> Unit,
    progressColor: Color,
    bufferColor: Color,
    trackColor: Color
) {
    val progress = if (totalDuration > 0) currentPosition.toFloat() / totalDuration.toFloat() else 0f
    val sliderPosition = remember { mutableStateOf(progress) }
    val isDragging = remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTime(currentPosition),
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formatTime(totalDuration),
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 4.dp))

        Slider(
            modifier = Modifier.fillMaxWidth(),
            value = if (isDragging.value) sliderPosition.value else progress,
            onValueChange = { value ->
                sliderPosition.value = value
                isDragging.value = true
            },
            onValueChangeFinished = {
                val seekPosition = (sliderPosition.value * totalDuration).toLong()
                onSeek(seekPosition)
                isDragging.value = false
            },
            enabled = totalDuration > 0,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = progressColor,
                trackColor = trackColor,
                activeTrackColor = progressColor,
                inactiveTrackColor = trackColor
            ),
            thumb = { enabled, pressed, focused, hovered ->
                androidx.compose.foundation.Canvas(modifier = Modifier.size(16.dp)) {
                    drawCircle(
                        color = progressColor,
                        radius = if (pressed) 8.dp.toPx() else 6.dp.toPx(),
                        center = androidx.compose.ui.geometry.Offset(8.dp.toPx(), 8.dp.toPx())
                    )
                }
            }
        )
    }
}

@Composable
fun PlayerVolumeControl(
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    dominantColors: DominantColors?
) {
    val controlColor = dominantColors?.vibrant
        ?: androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    val trackColor = dominantColors?.muted?.copy(alpha = 0.3f)
        ?: androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            androidx.compose.material.icons.filled.VolumeDown,
            contentDescription = "Volume down",
            tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )

        Slider(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
            value = volume,
            onValueChange = onVolumeChange,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = controlColor,
                trackColor = trackColor,
                activeTrackColor = controlColor,
                inactiveTrackColor = trackColor
            ),
            thumb = { _, _, _, _ ->
                androidx.compose.foundation.Canvas(modifier = Modifier.size(12.dp)) {
                    drawCircle(
                        color = controlColor,
                        radius = 6.dp.toPx(),
                        center = androidx.compose.ui.geometry.Offset(6.dp.toPx(), 6.dp.toPx())
                    )
                }
            }
        )

        Icon(
            androidx.compose.material.icons.filled.VolumeUp,
            contentDescription = "Volume up",
            tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
fun PlayerQueueButton(dominantColors: DominantColors?) {
    val controlColor = dominantColors?.vibrant
        ?: androidx.compose.material3.MaterialTheme.colorScheme.onSurface

    androidx.compose.material3.OutlinedButton(
        onClick = { /* Show queue */ },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 8.dp),
        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
            contentColor = controlColor,
            containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = 0.1f),
            borderColor = controlColor.copy(alpha = 0.3f)
        ),
        shape = androidx.compose.material3.MaterialTheme.shapes.full
    ) {
        Row(
            modifier = Modifier.padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                androidx.compose.material.icons.filled.QueueMusic,
                contentDescription = "Queue",
                tint = controlColor,
                modifier = Modifier.size(20.dp).padding(end = 8.dp)
            )
            Text(
                text = "Up Next",
                style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                color = controlColor
            )
        }
    }
}

data class DominantColors(
    val vibrant: Color?,
    val darkVibrant: Color?,
    val lightVibrant: Color?,
    val muted: Color?,
    val darkMuted: Color?,
    val lightMuted: Color?
)

private fun extractDominantColors(bitmap: Bitmap): DominantColors {
    // Use Android's Palette API equivalent logic
    val colors = mutableListOf<Color>()

    // Sample pixels from bitmap
    val width = bitmap.width
    val height = bitmap.height
    val sampleSize = max(1, (width * height / 10000).toInt())

    for (x in 0 until width step sampleSize) {
        for (y in 0 until height step sampleSize) {
            val pixel = bitmap.getPixel(x, y)
            val color = Color(Color.red(pixel), Color.green(pixel), Color.blue(pixel), Color.alpha(pixel) / 255f)
            colors.add(color)
        }
    }

    // Simple clustering to find dominant colors
    // In a real app, use Palette.from(bitmap).generate()
    val vibrant = colors.maxByOrNull { color ->
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
        hsv[1] * hsv[2] // saturation * value
    }

    val muted = colors.minByOrNull { color ->
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
        hsv[1] // saturation
    }

    return DominantColors(
        vibrant = vibrant,
        darkVibrant = vibrant?.copy(alpha = 0.7f),
        lightVibrant = vibrant?.copy(alpha = 0.3f),
        muted = muted,
        darkMuted = muted?.copy(alpha = 0.7f),
        lightMuted = muted?.copy(alpha = 0.3f)
    )
}

private fun formatTime(millis: Long): String {
    if (millis < 0) return "0:00"
    val seconds = (millis / 1000).toInt()
    val minutes = seconds / 60
    val secs = seconds % 60
    return String.format("%d:%02d", minutes, secs)
}