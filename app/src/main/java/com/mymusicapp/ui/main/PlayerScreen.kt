package com.mymusicapp.ui.main

import android.graphics.Bitmap
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.mymusicapp.data.model.LyricLine
import com.mymusicapp.data.model.Track
import com.mymusicapp.ui.components.TrackArtwork
import com.mymusicapp.ui.player.MediaPlaybackService
import com.mymusicapp.ui.player.PlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    playerViewModel: PlayerViewModel,
    onCloseClick: () -> Unit = {}
) {
    val currentTrack by playerViewModel.currentTrack.collectAsStateWithLifecycle()
    val playbackState by playerViewModel.playbackState.collectAsStateWithLifecycle()
    val currentPosition by playerViewModel.currentPosition.collectAsStateWithLifecycle()
    val totalDuration by playerViewModel.totalDuration.collectAsStateWithLifecycle()
    val lyrics by playerViewModel.lyrics.collectAsStateWithLifecycle()
    val isLoadingLyrics by playerViewModel.isLoadingLyrics.collectAsStateWithLifecycle()
    val queue by playerViewModel.queue.collectAsStateWithLifecycle()
    val currentQueueIndex by playerViewModel.currentQueueIndex.collectAsStateWithLifecycle()
    val shuffleMode by playerViewModel.shuffleMode.collectAsStateWithLifecycle()
    val repeatMode by playerViewModel.repeatMode.collectAsStateWithLifecycle()
    val volume by playerViewModel.volume.collectAsStateWithLifecycle()
    val isFavorite by playerViewModel.isFavorite(currentTrack?.id.orEmpty())
        .collectAsStateWithLifecycle(initialValue = false)

    val isPlaying = playbackState == MediaPlaybackService.PlaybackState.PLAYING
    val isBuffering = playbackState == MediaPlaybackService.PlaybackState.BUFFERING

    var dominantColors by remember { mutableStateOf<DominantColors?>(null) }
    var showLyrics by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(currentTrack?.artworkUrl) {
        val url = currentTrack?.artworkUrl
        if (url.isNullOrBlank()) {
            dominantColors = null
            return@LaunchedEffect
        }
        dominantColors = withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(256, 256)
                    .allowHardware(false)
                    .build()
                val result = ImageLoader(context).execute(request)
                if (result is SuccessResult) {
                    val bitmap = result.image.toBitmap()
                    extractDominantColors(bitmap)
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    val topGradientColor = dominantColors?.darkVibrant ?: Color(0xFF2B1018)
    val midGradientColor = dominantColors?.darkMuted ?: Color(0xFF141418)
    val bottomGradientColor = Color(0xFF08080A)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(topGradientColor, midGradientColor, bottomGradientColor)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            PlayerTopBar(
                isFavorite = isFavorite,
                onCloseClick = onCloseClick,
                onFavoriteClick = { currentTrack?.let { playerViewModel.toggleFavorite(it) } },
                onDownloadClick = { currentTrack?.let { playerViewModel.downloadTrack(it) } }
            )

            if (!showLyrics) {
                PlayerArtworkSection(
                    track = currentTrack,
                    isPlaying = isPlaying,
                    dominantColors = dominantColors,
                    modifier = Modifier.weight(1f, fill = false)
                )
            } else {
                PlayerLyricsSection(
                    lyrics = lyrics,
                    isLoading = isLoadingLyrics,
                    currentPosition = currentPosition,
                    dominantColors = dominantColors,
                    modifier = Modifier.weight(1f)
                )
            }

            currentTrack?.let { track ->
                PlayerTrackInfo(
                    track = track,
                    showLyrics = showLyrics,
                    onToggleLyrics = { showLyrics = !showLyrics }
                )
            }

            PlayerControls(
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                currentPosition = currentPosition,
                totalDuration = totalDuration,
                onPlayPauseClick = { playerViewModel.playPause() },
                onPreviousClick = { playerViewModel.playPrevious() },
                onNextClick = { playerViewModel.playNext() },
                onSeek = { playerViewModel.seekTo(it) },
                onShuffleClick = { playerViewModel.toggleShuffle() },
                onRepeatClick = { playerViewModel.toggleRepeat() },
                shuffleMode = shuffleMode,
                repeatMode = repeatMode,
                accentColor = dominantColors?.vibrant ?: MaterialTheme.colorScheme.primary
            )

            PlayerVolumeControl(
                volume = volume,
                onVolumeChange = { playerViewModel.setVolume(it) }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TextButton(onClick = { showLyrics = !showLyrics }) {
                    Icon(
                        imageVector = Icons.Filled.Lyrics,
                        contentDescription = "Lyrics",
                        tint = if (showLyrics) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (showLyrics) "Artwork" else "Lyrics",
                        color = if (showLyrics) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.8f)
                    )
                }

                TextButton(onClick = { showQueueSheet = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = "Queue",
                        tint = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Up Next (${queue.size})",
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
            }
        }

        if (showQueueSheet) {
            ModalBottomSheet(
                onDismissRequest = { showQueueSheet = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Playing Next",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (queue.isNotEmpty()) {
                            TextButton(onClick = { playerViewModel.clearQueue() }) {
                                Text("Clear")
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(
                        modifier = Modifier.height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(queue, key = { index, t -> "${t.id}_$index" }) { index, track ->
                            val isCurrent = index == currentQueueIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        else Color.Transparent
                                    )
                                    .clickable {
                                        playerViewModel.playTrack(track, queue, index)
                                    }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TrackArtwork(
                                    artworkUrl = track.artworkUrl,
                                    contentDescription = track.title,
                                    modifier = Modifier.size(44.dp),
                                    shape = RoundedCornerShape(6.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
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
                                IconButton(onClick = { playerViewModel.removeFromQueue(index) }) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Remove",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
fun PlayerTopBar(
    isFavorite: Boolean,
    onCloseClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onDownloadClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onCloseClick) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = "Close player",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }

        Text(
            text = "Now Playing",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.85f)
        )

        Row {
            IconButton(onClick = onFavoriteClick) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else Color.White
                )
            }
            IconButton(onClick = onDownloadClick) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = "Download",
                    tint = Color.White
                )
            }
        }
    }
}

@Composable
fun PlayerArtworkSection(
    track: Track?,
    isPlaying: Boolean,
    dominantColors: DominantColors?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(280.dp),
            contentAlignment = Alignment.Center
        ) {
            if (dominantColors?.vibrant != null) {
                Box(
                    modifier = Modifier
                        .size(292.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    dominantColors.vibrant.copy(alpha = 0.35f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            TrackArtwork(
                artworkUrl = track?.artworkUrl,
                contentDescription = track?.title ?: "Album artwork",
                modifier = Modifier
                    .size(268.dp)
                    .shadow(20.dp, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp)
            )
        }

        if (isPlaying) {
            Spacer(modifier = Modifier.height(14.dp))
            AnimatedEqualizer()
        }
    }
}

@Composable
fun AnimatedEqualizer() {
    val infiniteTransition = rememberInfiniteTransition(label = "eq")
    val barHeights = (0..4).map { index ->
        infiniteTransition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 450 + index * 90,
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar$index"
        )
    }

    Row(
        modifier = Modifier.height(20.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        barHeights.forEach { height ->
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleY = height.value
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .background(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(2.dp)
                    )
            )
        }
    }
}

@Composable
fun PlayerTrackInfo(
    track: Track,
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (track.album.isNotBlank()) "${track.artist} • ${track.album}" else track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        OutlinedButton(
            onClick = onToggleLyrics,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
            shape = CircleShape
        ) {
            Text(
                text = if (showLyrics) "Cover" else track.source.name,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White
            )
        }
    }
}

@Composable
fun PlayerLyricsSection(
    lyrics: List<LyricLine>,
    isLoading: Boolean,
    currentPosition: Long,
    dominantColors: DominantColors?,
    modifier: Modifier = Modifier
) {
    val highlightColor = dominantColors?.lightVibrant ?: Color.White

    val currentLineIndex = remember(currentPosition, lyrics) {
        lyrics.indexOfLast { it.timestamp <= currentPosition }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
            lyrics.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lyrics,
                        contentDescription = "No lyrics",
                        tint = Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No lyrics available",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(lyrics) { index, line ->
                        val isCurrent = index == currentLineIndex
                        LyricLineItem(
                            line = line,
                            isCurrent = isCurrent,
                            highlightColor = highlightColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LyricLineItem(
    line: LyricLine,
    isCurrent: Boolean,
    highlightColor: Color
) {
    Text(
        text = if (line.text.isBlank()) "♪" else line.text,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
            fontSize = if (isCurrent) 20.sp else 16.sp
        ),
        color = if (isCurrent) highlightColor else Color.White.copy(alpha = 0.5f),
        textAlign = TextAlign.Start,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .animateContentSize()
    )
}

@Composable
fun PlayerControls(
    isPlaying: Boolean,
    isBuffering: Boolean,
    currentPosition: Long,
    totalDuration: Long,
    onPlayPauseClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffleClick: () -> Unit,
    onRepeatClick: () -> Unit,
    shuffleMode: Boolean,
    repeatMode: Int,
    accentColor: Color
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PlayerProgressBar(
            currentPosition = currentPosition,
            totalDuration = totalDuration,
            onSeek = onSeek,
            progressColor = Color.White,
            trackColor = Color.White.copy(alpha = 0.28f)
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onShuffleClick) {
                Icon(
                    imageVector = Icons.Filled.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (shuffleMode) accentColor else Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(24.dp)
                )
            }

            IconButton(onClick = onPreviousClick) {
                Icon(
                    imageVector = Icons.Filled.SkipPrevious,
                    contentDescription = "Previous",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable { onPlayPauseClick() },
                contentAlignment = Alignment.Center
            ) {
                if (isBuffering) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            IconButton(onClick = onNextClick) {
                Icon(
                    imageVector = Icons.Filled.SkipNext,
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp)
                )
            }

            IconButton(onClick = onRepeatClick) {
                Icon(
                    imageVector = if (repeatMode == 1) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    contentDescription = "Repeat",
                    tint = if (repeatMode != 0) accentColor else Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerProgressBar(
    currentPosition: Long,
    totalDuration: Long,
    onSeek: (Long) -> Unit,
    progressColor: Color,
    trackColor: Color
) {
    val progress = if (totalDuration > 0) {
        (currentPosition.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f
    var sliderPosition by remember { mutableFloatStateOf(progress) }
    var isDragging by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            modifier = Modifier.fillMaxWidth(),
            value = if (isDragging) sliderPosition else progress,
            onValueChange = { value ->
                sliderPosition = value
                isDragging = true
            },
            onValueChangeFinished = {
                val seekPosition = (sliderPosition * totalDuration).toLong()
                onSeek(seekPosition)
                isDragging = false
            },
            enabled = totalDuration > 0,
            colors = SliderDefaults.colors(
                thumbColor = progressColor,
                activeTrackColor = progressColor,
                inactiveTrackColor = trackColor
            ),
            thumb = {
                Canvas(modifier = Modifier.size(14.dp)) {
                    drawCircle(
                        color = progressColor,
                        radius = 7.dp.toPx(),
                        center = Offset(size.width / 2f, size.height / 2f)
                    )
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTime(if (isDragging) (sliderPosition * totalDuration).toLong() else currentPosition),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f)
            )
            Text(
                text = formatTime(totalDuration),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerVolumeControl(
    volume: Float,
    onVolumeChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.VolumeDown,
            contentDescription = "Volume down",
            tint = Color.White.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp)
        )

        Slider(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
            value = volume,
            onValueChange = onVolumeChange,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
            ),
            thumb = {
                Canvas(modifier = Modifier.size(12.dp)) {
                    drawCircle(
                        color = Color.White,
                        radius = 6.dp.toPx(),
                        center = Offset(size.width / 2f, size.height / 2f)
                    )
                }
            }
        )

        Icon(
            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
            contentDescription = "Volume up",
            tint = Color.White.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp)
        )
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
    val palette = Palette.from(bitmap).generate()
    return DominantColors(
        vibrant = palette.vibrantSwatch?.rgb?.let { Color(it) },
        darkVibrant = palette.darkVibrantSwatch?.rgb?.let { Color(it) },
        lightVibrant = palette.lightVibrantSwatch?.rgb?.let { Color(it) },
        muted = palette.mutedSwatch?.rgb?.let { Color(it) },
        darkMuted = palette.darkMutedSwatch?.rgb?.let { Color(it) },
        lightMuted = palette.lightMutedSwatch?.rgb?.let { Color(it) }
    )
}

private fun formatTime(millis: Long): String {
    if (millis <= 0) return "0:00"
    val seconds = (millis / 1000).toInt()
    val minutes = seconds / 60
    val secs = seconds % 60
    return String.format(java.util.Locale.US, "%d:%02d", minutes, secs)
}
