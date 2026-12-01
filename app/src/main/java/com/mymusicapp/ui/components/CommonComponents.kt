package com.mymusicapp.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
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
import com.mymusicapp.data.model.PlaylistEntity
import com.mymusicapp.data.model.Track
import com.mymusicapp.ui.main.MainViewModel
import com.mymusicapp.ui.player.PlayerViewModel
import com.mymusicapp.ui.theme.LocalDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class GlassBackdropState(val layer: GraphicsLayer) {
    var originInWindow by mutableStateOf(Offset.Zero)
}

val LocalGlassBackdrop = compositionLocalOf<GlassBackdropState?> { null }

@Composable
fun GlassSurface(
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    solidColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    blurRadius: Dp = 28.dp,
    content: @Composable () -> Unit
) {
    val isDark = LocalDarkTheme.current
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val backdrop = LocalGlassBackdrop.current
    val blurBackdrop = if (glassEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) backdrop else null
    val supportsRealBlur = blurBackdrop != null
    var surfaceOrigin by remember { mutableStateOf(Offset.Zero) }

    val border = remember(glassEnabled, isDark, outlineColor) {
        if (glassEnabled) {
            BorderStroke(
                width = 0.85.dp,
                brush = Brush.verticalGradient(
                    colors = if (isDark) {
                        listOf(
                            Color.White.copy(alpha = 0.26f),
                            Color.White.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.14f)
                        )
                    } else {
                        listOf(
                            Color.White.copy(alpha = 0.92f),
                            Color.Black.copy(alpha = 0.08f)
                        )
                    }
                )
            )
        } else {
            BorderStroke(0.5.dp, outlineColor.copy(alpha = 0.5f))
        }
    }

    val glassBrush = remember(glassEnabled, isDark, solidColor, supportsRealBlur) {
        if (glassEnabled) {
            if (isDark) {
                if (supportsRealBlur) {
                    // Telegram-style frosted charcoal tint layered over real RenderEffect backdrop blur
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x9E20242E),
                            Color(0xB5161922),
                            Color(0xC212151C)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xDE242731),
                            Color(0xEB181B22),
                            Color(0xF013151B)
                        )
                    )
                }
            } else {
                if (supportsRealBlur) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xB8FFFFFF),
                            Color(0xCCF1F3F9)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xEBFFFFFF),
                            Color(0xE0F2F2F7)
                        )
                    )
                }
            }
        } else {
            Brush.verticalGradient(listOf(solidColor, solidColor))
        }
    }

    Surface(
        modifier = modifier.then(
            if (supportsRealBlur) {
                Modifier.onGloballyPositioned { coords ->
                    surfaceOrigin = coords.positionInWindow()
                }
            } else Modifier
        ),
        shape = shape,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = border,
        shadowElevation = 0.dp
    ) {
        Box(modifier = Modifier.clip(shape)) {
            if (blurBackdrop != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .blur(blurRadius, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                        .drawBehind {
                            if (blurBackdrop.layer.size.width > 0 && blurBackdrop.layer.size.height > 0) {
                                translate(
                                    left = blurBackdrop.originInWindow.x - surfaceOrigin.x,
                                    top = blurBackdrop.originInWindow.y - surfaceOrigin.y
                                ) {
                                    drawLayer(blurBackdrop.layer)
                                }
                            }
                        }
                )
            }
            Box(modifier = Modifier.background(glassBrush)) {
                content()
            }
        }
    }
}

@Composable
fun NothingBrandHeader(
    title: String,
    subtitle: String? = null,
    glassEnabled: Boolean,
    onAppearanceClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFA243C))
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "NOTHING MUSIC",
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        GlassSurface(
            glassEnabled = glassEnabled,
            shape = CircleShape,
            modifier = Modifier.size(42.dp)
        ) {
            IconButton(onClick = onAppearanceClick) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = "Appearance settings",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsSheet(
    glassEffectEnabled: Boolean,
    ambientModeEnabled: Boolean,
    darkThemeEnabled: Boolean = true,
    videoModeEnabled: Boolean = false,
    onToggleGlassEffect: (Boolean) -> Unit,
    onToggleAmbientMode: (Boolean) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit = {},
    onToggleVideoMode: (Boolean) -> Unit = {},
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Nothing Music Look & Feel",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.BlurOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Glass Effect Mode",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Translucent frosted glass cards, mini player & tab bar",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = glassEffectEnabled,
                    onCheckedChange = onToggleGlassEffect,
                    colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = Color(0xFFFFD60A)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ambient Mode",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Dynamic artwork glow across the entire app",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = ambientModeEnabled,
                    onCheckedChange = onToggleAmbientMode,
                    colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.DarkMode,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Dark Theme",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "OLED obsidian Nothing aesthetic",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = darkThemeEnabled,
                    onCheckedChange = onToggleDarkTheme,
                    colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.OndemandVideo,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Music Video Mode",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Play music videos on Now Playing when available",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = videoModeEnabled,
                    onCheckedChange = onToggleVideoMode,
                    colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
fun TrackArtwork(
    artworkUrl: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    decodeSizePx: Int = 360
) {
    val context = LocalContext.current
    val placeholderColor = MaterialTheme.colorScheme.surfaceContainerHigh

    val request = remember(artworkUrl, decodeSizePx) {
        if (artworkUrl.isNullOrBlank()) null
        else ImageRequest.Builder(context)
            .data(artworkUrl)
            .size(decodeSizePx)
            .build()
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(placeholderColor),
        contentAlignment = Alignment.Center
    ) {
        if (request == null) {
            Icon(
                imageVector = Icons.Filled.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(28.dp)
            )
        } else {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    count: Int? = null,
    actionLabel: String = "See All",
    onSeeAllClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable(enabled = onSeeAllClick != null) { onSeeAllClick?.invoke() }
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (onSeeAllClick != null) {
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            count?.let {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "$it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (onSeeAllClick != null && actionLabel != "See All") {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { onSeeAllClick() }
            )
        }
    }
}

@Composable
fun HorizontalTrackList(
    tracks: List<Track>,
    playerViewModel: PlayerViewModel
) {
    val playlists by playerViewModel.playlists.collectAsStateWithLifecycle()
    var playlistPickerTrack by remember { mutableStateOf<Track?>(null) }

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp)
    ) {
        itemsIndexed(
            items = tracks,
            key = { index, track -> "${track.id}_$index" },
            contentType = { _, _ -> "track_card" }
        ) { index, track ->
            TrackCard(
                track = track,
                onClick = { playerViewModel.playTrack(track, tracks, index) },
                onLongClick = { playlistPickerTrack = track }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackCard(
    track: Track,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .width(152.dp)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        TrackArtwork(
            artworkUrl = track.artworkUrl,
            contentDescription = track.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = RoundedCornerShape(12.dp),
            decodeSizePx = 320
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun HorizontalPlaylistList(
    playlists: List<PlaylistEntity>,
    onClick: (PlaylistEntity) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp)
    ) {
        items(playlists, key = { it.id }) { playlist ->
            PlaylistCard(
                playlist = playlist,
                onClick = { onClick(playlist) }
            )
        }
    }
}

@Composable
fun PlaylistCard(
    playlist: PlaylistEntity,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(152.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        TrackArtwork(
            artworkUrl = playlist.artworkUrl,
            contentDescription = playlist.name,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = RoundedCornerShape(12.dp),
            decodeSizePx = 320
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = "${playlist.trackCount} songs",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun EmptyLibraryState(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            icon,
            contentDescription = title,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
    }
}

@Composable
fun CategoryCard(
    title: String,
    subtitle: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .height(92.dp)
            .clickable { onClick() },
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        shape = RoundedCornerShape(14.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            accentColor,
                            accentColor.copy(alpha = 0.65f)
                        )
                    )
                )
                .padding(14.dp)
        ) {
            Column(modifier = Modifier.align(Alignment.BottomStart)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

data class AlbumItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String,
    val query: String = title
)

@Composable
fun HorizontalAlbumList(
    albums: List<AlbumItem>,
    onClick: (AlbumItem) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp)
    ) {
        items(albums, key = { it.id }) { album ->
            AlbumCard(
                album = album,
                onClick = { onClick(album) }
            )
        }
    }
}

@Composable
fun AlbumCard(
    album: AlbumItem,
    onClick: () -> Unit
) {
    val paletteColors = listOf(
        Color(0xFFFA243C),
        Color(0xFF5E5CE6),
        Color(0xFF30D158),
        Color(0xFFFF9F0A)
    )
    val accent = paletteColors[(album.id.hashCode() and 0x7FFFFFFF) % paletteColors.size]

    Column(
        modifier = Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(accent, accent.copy(alpha = 0.5f))
                    )
                )
                .padding(16.dp)
        ) {
            Text(
                text = album.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.align(Alignment.BottomStart)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = album.title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = album.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun BrowseHeader(
    glassEnabled: Boolean = true,
    onAppearanceClick: () -> Unit = {}
) {
    NothingBrandHeader(
        title = "Browse",
        subtitle = "Charts, moods, and genres",
        glassEnabled = glassEnabled,
        onAppearanceClick = onAppearanceClick
    )
}

@Composable
fun BrowseCategorySection(
    category: MainViewModel.BrowseCategory,
    tracks: List<Track>,
    playerViewModel: PlayerViewModel,
    onCategoryClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            title = category.title,
            actionLabel = "Explore",
            onSeeAllClick = onCategoryClick
        )
        if (tracks.isNotEmpty()) {
            HorizontalTrackList(tracks = tracks, playerViewModel = playerViewModel)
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

fun extractDominantColors(bitmap: Bitmap): DominantColors {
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

/**
 * Shared 120Hz-friendly Apple-Music-style ambient artwork backdrop rendered behind
 * both the full Now Playing screen and the main app chrome when Ambient Mode is enabled.
 */
@Composable
fun AmbientArtworkBackground(
    artworkUrl: String?,
    ambientEnabled: Boolean,
    darkThemeEnabled: Boolean,
    glassEffectEnabled: Boolean,
    isFullPlayer: Boolean = false,
    onDominantColorsExtracted: ((DominantColors?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var dominantColors by remember { mutableStateOf<DominantColors?>(null) }

    LaunchedEffect(artworkUrl, ambientEnabled) {
        if (!ambientEnabled || artworkUrl.isNullOrBlank()) {
            dominantColors = null
            onDominantColorsExtracted?.invoke(null)
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .size(144, 144)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                if (result is SuccessResult) extractDominantColors(result.image.toBitmap()) else null
            } catch (_: Exception) {
                null
            }
        }
        dominantColors = extracted
        onDominantColorsExtracted?.invoke(extracted)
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        if (ambientEnabled && !artworkUrl.isNullOrBlank()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Crossfade(targetState = artworkUrl, animationSpec = tween(550), label = "ambientBlur") { url ->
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
                            .blur(if (isFullPlayer) 38.dp else 48.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                            .graphicsLayer {
                                scaleX = 1.25f
                                scaleY = 1.25f
                            }
                            .alpha(if (isFullPlayer) 0.85f else if (darkThemeEnabled) 0.78f else 0.50f)
                    )
                }
            }

            if (isFullPlayer || darkThemeEnabled) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    animatedMuted.copy(alpha = if (isFullPlayer) 0.55f else if (glassEffectEnabled) 0.36f else 0.46f),
                                    animatedDarkMuted.copy(alpha = if (isFullPlayer) 0.65f else if (glassEffectEnabled) 0.48f else 0.62f),
                                    Color(0xFF101319).copy(alpha = if (isFullPlayer) 0.85f else if (glassEffectEnabled) 0.64f else 0.80f)
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    animatedVibrant.copy(alpha = if (isFullPlayer) 0.28f else if (glassEffectEnabled) 0.24f else 0.18f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = if (isFullPlayer) {
                                    listOf(
                                        Color.Black.copy(alpha = 0.14f),
                                        Color.Black.copy(alpha = 0.18f),
                                        Color.Black.copy(alpha = 0.42f),
                                        Color.Black.copy(alpha = 0.62f)
                                    )
                                } else if (glassEffectEnabled) {
                                    listOf(
                                        Color.Black.copy(alpha = 0.18f),
                                        Color.Black.copy(alpha = 0.26f),
                                        Color.Black.copy(alpha = 0.42f)
                                    )
                                } else {
                                    listOf(
                                        Color.Black.copy(alpha = 0.34f),
                                        Color.Black.copy(alpha = 0.48f),
                                        Color.Black.copy(alpha = 0.62f)
                                    )
                                }
                            )
                        )
                )
            } else {
                // Light theme ambient tint: keep dark text razor sharp while carrying album colors
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    animatedMuted.copy(alpha = 0.18f),
                                    Color(0xFFF6F6FA).copy(alpha = 0.82f),
                                    Color(0xFFEDF1F7).copy(alpha = 0.90f)
                                )
                            )
                        )
                )
            }
        } else {
            val fallbackBrush = when {
                isFullPlayer -> Brush.verticalGradient(listOf(Color(0xFF17171B), Color(0xFF0B0B0D)))
                glassEffectEnabled && darkThemeEnabled -> Brush.verticalGradient(
                    colors = listOf(Color(0xFF1A0D14), Color(0xFF0A0A0E), Color(0xFF0F1219))
                )
                glassEffectEnabled && !darkThemeEnabled -> Brush.verticalGradient(
                    colors = listOf(Color(0xFFFFF2F4), Color(0xFFF6F6FA), Color(0xFFEDF1F7))
                )
                else -> Brush.verticalGradient(
                    colors = listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surface)
                )
            }
            Box(modifier = Modifier.fillMaxSize().background(fallbackBrush))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GenrePreferencesSheet(
    availableGenres: List<MainViewModel.GenreOption>,
    selectedGenreIds: List<String>,
    onToggleGenre: (String) -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Your Favorite Genres",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Pick genres you love to personalize Home recommendations",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                availableGenres.forEach { genre ->
                    val selected = selectedGenreIds.contains(genre.id)
                    FilterChip(
                        selected = selected,
                        onClick = { onToggleGenre(genre.id) },
                        label = { Text(genre.label) },
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White,
                            selectedLeadingIconColor = Color.White
                        )
                    )
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                )
            ) {
                Text("Done", fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    track: Track,
    playlists: List<PlaylistEntity>,
    onAddToPlaylist: (Long) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Add to Playlist",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TrackArtwork(
                    artworkUrl = track.artworkUrl,
                    contentDescription = track.title,
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(8.dp),
                    decodeSizePx = 128
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.labelLarge,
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
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("New custom playlist...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreateAndAdd(newName.trim())
                        }
                    },
                    enabled = newName.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Create")
                }
            }

            if (playlists.isNotEmpty()) {
                Text(
                    text = "Your Custom Playlists",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(playlists, key = { it.id }) { playlist ->
                        val alreadyAdded = playlist.trackIdList.contains(track.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { onAddToPlaylist(playlist.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (playlist.artworkUrl.isNotBlank()) {
                                TrackArtwork(
                                    artworkUrl = playlist.artworkUrl,
                                    contentDescription = playlist.name,
                                    modifier = Modifier.size(40.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    decodeSizePx = 120
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${playlist.trackCount} songs",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (alreadyAdded) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Already added",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
