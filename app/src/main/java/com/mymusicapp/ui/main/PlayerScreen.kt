package com.mymusicapp.ui.main

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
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
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    playerViewModel: PlayerViewModel,
    glassEffectEnabled: Boolean = true,
    ambientModeEnabled: Boolean = true,
    onToggleGlassEffect: (Boolean) -> Unit = {},
    onToggleAmbientMode: (Boolean) -> Unit = {},
    onCloseClick: () -> Unit = {}
) {
    val currentTrack by playerViewModel.currentTrack.collectAsStateWithLifecycle()
    val playbackState by playerViewModel.playbackState.collectAsStateWithLifecycle()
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
                    .size(160, 160)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                if (result is SuccessResult) {
                    extractDominantColors(result.image.toBitmap())
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    val animatedMuted by animateColorAsState(
        targetValue = dominantColors?.muted ?: Color(0xFF47545B),
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "ambientMuted"
    )
    val animatedDarkMuted by animateColorAsState(
        targetValue = dominantColors?.darkMuted ?: Color(0xFF283137),
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "ambientDarkMuted"
    )
    val animatedVibrant by animateColorAsState(
        targetValue = dominantColors?.vibrant ?: Color(0xFF8FA4AF),
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "ambientVibrant"
    )

    val ambientTransition = rememberInfiniteTransition(label = "ambientMesh")
    val ambientPulse by ambientTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambientPulse"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color(0xFF14171A))
    ) {
        if (ambientModeEnabled) {
            // GPU-friendly Apple-Music-style ambient background: tiny decoded art + static blur + gentle glow
            val artUrl = currentTrack?.artworkUrl
            if (!artUrl.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Crossfade(targetState = artUrl, animationSpec = tween(550), label = "ambientBlur") { url ->
                    val backdropRequest = remember(url) {
                        ImageRequest.Builder(context)
                            .data(url)
                            .size(144)
                            .build()
                    }
                    AsyncImage(
                        model = backdropRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(38.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                            .graphicsLayer {
                                scaleX = 1.25f
                                scaleY = 1.25f
                            }
                            .alpha(0.85f)
                    )
                }
            }

            // Soft multi-stop color wash so background matches the muted/warm/cool tones of artwork
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                animatedMuted.copy(alpha = 0.55f),
                                animatedDarkMuted.copy(alpha = 0.65f),
                                Color(0xFF1A2026).copy(alpha = 0.85f)
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = if (isPlaying) ambientPulse else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                animatedVibrant.copy(alpha = 0.30f),
                                Color.Transparent
                            )
                        )
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF17171B), Color(0xFF0B0B0D))
                        )
                    )
            )
        }

        // Subtle readability gradient only near bottom controls
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.14f),
                            Color.Black.copy(alpha = 0.18f),
                            Color.Black.copy(alpha = 0.42f),
                            Color.Black.copy(alpha = 0.62f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Minimal centered Apple Music drag handle at top
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCloseClick() }
                    .padding(top = 10.dp, bottom = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.44f))
                )
            }

            if (!showLyrics) {
                PlayerArtworkSection(
                    track = currentTrack,
                    isPlaying = isPlaying,
                    modifier = Modifier.weight(1f, fill = false)
                )
            } else {
                PlayerLyricsContainer(
                    playerViewModel = playerViewModel,
                    lyrics = lyrics,
                    isLoading = isLoadingLyrics,
                    dominantColors = dominantColors,
                    modifier = Modifier.weight(1f)
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                currentTrack?.let { track ->
                    PlayerTrackInfoRow(
                        track = track,
                        isFavorite = isFavorite,
                        glassEffectEnabled = glassEffectEnabled,
                        ambientModeEnabled = ambientModeEnabled,
                        onFavoriteClick = { playerViewModel.toggleFavorite(track) },
                        onDownloadClick = { playerViewModel.downloadTrack(track) },
                        onAddToQueueClick = { playerViewModel.addToQueue(track) },
                        onToggleGlassEffect = onToggleGlassEffect,
                        onToggleAmbientMode = onToggleAmbientMode
                    )
                }

                PlayerProgressSection(playerViewModel = playerViewModel)

                // Clean Apple Music transport controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { playerViewModel.playPrevious() },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FastRewind,
                            contentDescription = "Previous",
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(70.dp)
                            .clip(CircleShape)
                            .clickable { playerViewModel.playPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(32.dp),
                                strokeWidth = 3.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(52.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { playerViewModel.playNext() },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FastForward,
                            contentDescription = "Next",
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                AppleMusicVolumeBar(
                    volume = volume,
                    onVolumeChange = { playerViewModel.setVolume(it) }
                )

                // Bottom row matching screenshot: Lyrics icon | Frosted Shuffle/Repeat pill | Queue icon
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { showLyrics = !showLyrics }) {
                        Icon(
                            imageVector = Icons.Filled.FormatQuote,
                            contentDescription = "Lyrics",
                            tint = if (showLyrics) Color.White else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (glassEffectEnabled) {
                            Color.White.copy(alpha = 0.16f)
                        } else {
                            Color(0xFF28282E)
                        },
                        border = if (glassEffectEnabled) {
                            BorderStroke(0.6.dp, Color.White.copy(alpha = 0.24f))
                        } else null
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            IconButton(
                                onClick = { playerViewModel.toggleShuffle() },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shuffle,
                                    contentDescription = "Shuffle",
                                    tint = if (shuffleMode) Color.White else Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(18.dp)
                                    .background(Color.White.copy(alpha = 0.2f))
                            )
                            IconButton(
                                onClick = { playerViewModel.toggleRepeat() },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = if (repeatMode == 1) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                                    contentDescription = "Repeat",
                                    tint = if (repeatMode != 0) Color.White else Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    IconButton(onClick = { showQueueSheet = true }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Queue",
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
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
fun PlayerArtworkSection(
    track: Track?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val artworkScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.90f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "artworkScale"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        TrackArtwork(
            artworkUrl = track?.artworkUrl,
            contentDescription = track?.title ?: "Album artwork",
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    scaleX = artworkScale
                    scaleY = artworkScale
                    shadowElevation = if (isPlaying) 24f else 8f
                    shape = RoundedCornerShape(14.dp)
                    clip = true
                },
            shape = RoundedCornerShape(14.dp)
        )
    }
}

@Composable
fun PlayerTrackInfoRow(
    track: Track,
    isFavorite: Boolean,
    glassEffectEnabled: Boolean,
    ambientModeEnabled: Boolean,
    onFavoriteClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onAddToQueueClick: () -> Unit,
    onToggleGlassEffect: (Boolean) -> Unit,
    onToggleAmbientMode: (Boolean) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val sourcePill = track.streamQualityLabel ?: track.source.name

    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = CircleShape,
            color = if (track.isPreviewOnly) {
                Color(0xFFFF9F0A).copy(alpha = 0.25f)
            } else {
                Color.White.copy(alpha = 0.16f)
            }
        ) {
            Text(
                text = sourcePill,
                style = MaterialTheme.typography.labelSmall,
                color = if (track.isPreviewOnly) Color(0xFFFFD60A) else Color.White,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp),
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.16f),
                    modifier = Modifier.size(34.dp)
                ) {
                    IconButton(onClick = onFavoriteClick) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = "Favorite",
                            tint = if (isFavorite) Color(0xFFFFD60A) else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Box {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.size(34.dp)
                    ) {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreHoriz,
                                contentDescription = "More options",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Download Track") },
                            leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDownloadClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to Queue") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onAddToQueueClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Ambient Mode") },
                            leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                            trailingIcon = {
                                if (ambientModeEnabled) Icon(Icons.Filled.Check, contentDescription = null)
                            },
                            onClick = {
                                onToggleAmbientMode(!ambientModeEnabled)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Glass Effect Mode") },
                            leadingIcon = { Icon(Icons.Filled.BlurOn, contentDescription = null) },
                            trailingIcon = {
                                if (glassEffectEnabled) Icon(Icons.Filled.Check, contentDescription = null)
                            },
                            onClick = {
                                onToggleGlassEffect(!glassEffectEnabled)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerProgressSection(playerViewModel: PlayerViewModel) {
    val currentPosition by playerViewModel.currentPosition.collectAsStateWithLifecycle()
    val totalDuration by playerViewModel.totalDuration.collectAsStateWithLifecycle()
    AppleMusicProgressBar(
        currentPosition = currentPosition,
        totalDuration = totalDuration,
        onSeek = { playerViewModel.seekTo(it) }
    )
}

@Composable
private fun PlayerLyricsContainer(
    playerViewModel: PlayerViewModel,
    lyrics: List<LyricLine>,
    isLoading: Boolean,
    dominantColors: DominantColors?,
    modifier: Modifier = Modifier
) {
    val currentPosition by playerViewModel.currentPosition.collectAsStateWithLifecycle()
    PlayerLyricsSection(
        lyrics = lyrics,
        isLoading = isLoading,
        currentPosition = currentPosition,
        dominantColors = dominantColors,
        modifier = modifier
    )
}

@Composable
fun AppleMusicProgressBar(
    currentPosition: Long,
    totalDuration: Long,
    onSeek: (Long) -> Unit
) {
    val progress = if (totalDuration > 0) {
        (currentPosition.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    var draggingProgress by remember { mutableFloatStateOf(progress) }
    var isDragging by remember { mutableStateOf(false) }

    val activeFraction = if (isDragging) draggingProgress else progress
    val barHeight by animateDpAsState(
        targetValue = if (isDragging) 10.dp else 6.dp,
        label = "scrubberHeight"
    )
    val displayPos = if (isDragging) (draggingProgress * totalDuration).toLong() else currentPosition
    val remaining = (totalDuration - displayPos).coerceAtLeast(0L)

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .pointerInput(totalDuration) {
                    if (totalDuration <= 0L) return@pointerInput
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onSeek((frac * totalDuration).toLong())
                    }
                }
                .pointerInput(totalDuration) {
                    if (totalDuration <= 0L) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            draggingProgress = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            draggingProgress = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onSeek((draggingProgress * totalDuration).toLong())
                            isDragging = false
                        },
                        onDragCancel = { isDragging = false }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(activeFraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (isDragging) 0.95f else 0.78f))
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTime(displayPos),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.68f)
            )
            Text(
                text = if (totalDuration > 0) "-${formatTime(remaining)}" else "0:00",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.68f)
            )
        }
    }
}

@Composable
fun AppleMusicVolumeBar(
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
            tint = Color.White.copy(alpha = 0.65f),
            modifier = Modifier.size(18.dp)
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
                .height(22.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        onVolumeChange((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        onVolumeChange((change.position.x / size.width.toFloat()).coerceIn(0f, 1f))
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(volume.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.78f))
                )
            }
        }

        Icon(
            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
            contentDescription = "Volume up",
            tint = Color.White.copy(alpha = 0.65f),
            modifier = Modifier.size(18.dp)
        )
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
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(lyrics) { index, line ->
                        LyricLineItem(
                            line = line,
                            isCurrent = index == currentLineIndex,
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
            fontSize = if (isCurrent) 22.sp else 17.sp,
            lineHeight = 28.sp
        ),
        color = if (isCurrent) highlightColor else Color.White.copy(alpha = 0.45f),
        textAlign = TextAlign.Start,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .animateContentSize()
    )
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
    return String.format(Locale.US, "%d:%02d", minutes, secs)
}
