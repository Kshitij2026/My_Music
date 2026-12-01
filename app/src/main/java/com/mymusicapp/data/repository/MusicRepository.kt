package com.mymusicapp.data.repository

import android.content.Context
import android.os.Environment
import com.mymusicapp.data.Constants
import com.mymusicapp.data.api.ApiModule
import com.mymusicapp.data.api.DeezerTrack
import com.mymusicapp.data.api.ITunesTrack
import com.mymusicapp.data.api.InvidiousVideo
import com.mymusicapp.data.api.JioSaavnHelper
import com.mymusicapp.data.api.PipedVideo
import com.mymusicapp.data.api.SpotifyEmbedHelper
import com.mymusicapp.data.api.YouTubeExtractorHelper
import com.mymusicapp.data.database.AppDatabase
import com.mymusicapp.data.model.DownloadEntity
import com.mymusicapp.data.model.DownloadStatus
import com.mymusicapp.data.model.FavoriteEntity
import com.mymusicapp.data.model.LyricLine
import com.mymusicapp.data.model.PlaylistEntity
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.model.TrackEntity
import com.mymusicapp.data.model.TrackSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class ResolvedStream(
    val url: String,
    val isPreviewOnly: Boolean,
    val qualityLabel: String
)

// Custom Result sealed class to avoid KSP issues with kotlin.Result
sealed class Result<out T> {
    data class Success<out T>(val value: T) : Result<T>()
    data class Failure(val exception: Exception) : Result<Nothing>()

    companion object {
        fun <T> success(value: T): Result<T> = Success(value)
        fun <T> failure(exception: Exception): Result<T> = Failure(exception)
    }

    val data: T
        get() = getOrThrow()

    fun isSuccess(): Boolean = this is Success
    fun isFailure(): Boolean = this is Failure
    fun getOrThrow(): T = when (this) {
        is Success -> value
        is Failure -> throw exception
    }

    fun getOrNull(): T? = when (this) {
        is Success -> value
        is Failure -> null
    }

    fun onSuccess(action: (T) -> Unit): Result<T> {
        if (this is Success) action(value)
        return this
    }

    fun onFailure(action: (Exception) -> Unit): Result<T> {
        if (this is Failure) action(exception)
        return this
    }

    fun <R> map(transform: (T) -> R): Result<R> = when (this) {
        is Success -> Success(transform(value))
        is Failure -> this
    }

    fun <R> flatMap(transform: (T) -> Result<R>): Result<R> = when (this) {
        is Success -> transform(value)
        is Failure -> this
    }
}

interface MusicRepository {
    // Search & Discovery
    suspend fun searchTracks(query: String, limit: Int = Constants.DEFAULT_SEARCH_LIMIT): Result<List<Track>>
    suspend fun getTrendingTracks(limit: Int = 25): Result<List<Track>>
    suspend fun getSpotifyTopCharts(limit: Int = 25): Result<List<Track>>
    suspend fun getYouTubeTrending(limit: Int = 15): Result<List<Track>>
    suspend fun getRelatedTracks(track: Track, limit: Int = 12): List<Track>
    suspend fun getTrackById(id: String, source: TrackSource): Result<Track?>

    // Streaming
    suspend fun resolveStream(track: Track): Result<ResolvedStream>
    suspend fun resolveStreamUrl(track: Track): Result<String>
    fun prefetchTracks(tracks: List<Track>)

    // Lyrics
    suspend fun getLyrics(track: Track): Result<List<LyricLine>>

    // Local Database
    fun getDownloadedTracks(): Flow<List<Track>>
    fun getRecentlyPlayedTracks(limit: Int = 20): Flow<List<Track>>
    suspend fun recordTrackPlayed(track: Track)
    suspend fun getTrackByIdLocal(trackId: String): Track?
    suspend fun insertTrack(track: Track, isDownloaded: Boolean, localFilePath: String?)
    suspend fun updateTrackDownloadStatus(trackId: String, isDownloaded: Boolean, localFilePath: String?)
    suspend fun deleteLocalTrack(trackId: String)

    // Downloads
    fun getActiveDownloads(): Flow<List<DownloadEntity>>
    fun getDownloadProgress(trackId: String): Flow<DownloadEntity?>
    suspend fun startDownload(track: Track): Result<String>
    suspend fun pauseDownload(trackId: String)
    suspend fun resumeDownload(trackId: String)
    suspend fun cancelDownload(trackId: String)
    suspend fun deleteDownload(trackId: String)

    // Favorites
    fun getFavoriteTracks(): Flow<List<Track>>
    fun isFavorite(trackId: String): Flow<Boolean>
    suspend fun toggleFavorite(track: Track)

    // Playlists
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>
    suspend fun createPlaylist(name: String, description: String, artworkUrl: String): Result<Long>
    suspend fun updatePlaylist(playlist: PlaylistEntity)
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun addTrackToPlaylist(playlistId: Long, trackId: String)
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String)
}

class MusicRepositoryImpl(
    private val context: Context,
    database: AppDatabase,
    private val scope: CoroutineScope
) : MusicRepository {

    private val trackDao = database.trackDao()
    private val downloadDao = database.downloadDao()
    private val favoriteDao = database.favoriteDao()
    private val playlistDao = database.playlistDao()

    private val atomicDownloadCount = AtomicInteger(0)

    private data class CachedStream(
        val stream: ResolvedStream,
        val cachedAtMs: Long
    )

    private val streamCache = ConcurrentHashMap<String, CachedStream>()
    private val inFlightPrefetches = ConcurrentHashMap.newKeySet<String>()
    private val streamCacheTtlMs = 2 * 60 * 60 * 1000L // 2 hours

    override fun prefetchTracks(tracks: List<Track>) {
        tracks.take(4).forEach { track ->
            val cached = streamCache[track.id]
            val fresh = cached != null && (System.currentTimeMillis() - cached.cachedAtMs) < streamCacheTtlMs
            if (fresh || !inFlightPrefetches.add(track.id)) return@forEach

            scope.launch(Dispatchers.IO) {
                try {
                    resolveStream(track)
                } finally {
                    inFlightPrefetches.remove(track.id)
                }
            }
        }
    }

    override suspend fun searchTracks(query: String, limit: Int): Result<List<Track>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        try {
            // Direct Spotify track/album/playlist link import
            if (SpotifyEmbedHelper.isSpotifyUrl(trimmed)) {
                val spotifyTracks = SpotifyEmbedHelper.fetchTracksFromSpotifyUrl(trimmed)
                if (spotifyTracks.isNotEmpty()) {
                    return@withContext Result.success(spotifyTracks.take(limit))
                }
            }

            coroutineScope {
                val youtubeDeferred = async { YouTubeExtractorHelper.searchYouTubeMusic(trimmed, 15) }
                val jioSaavnDeferred = async { JioSaavnHelper.searchSongs(trimmed, 15) }
                val iTunesDeferred = async { searchITunes(trimmed, 15) }
                val deezerDeferred = async { searchDeezer(trimmed, 15) }
                val soundCloudDeferred = async { YouTubeExtractorHelper.searchSoundCloud(trimmed, 8) }

                val yt = youtubeDeferred.await()
                val saavn = jioSaavnDeferred.await()
                val itunes = iTunesDeferred.await()
                val deezer = deezerDeferred.await()
                val sc = soundCloudDeferred.await()

                // Interleave across sources so YouTube, JioSaavn, iTunes, Deezer, SoundCloud all appear cleanly
                val buckets = listOf(saavn, yt, itunes, deezer, sc)
                val interleaved = mutableListOf<Track>()
                val maxLen = buckets.maxOfOrNull { it.size } ?: 0
                for (i in 0 until maxLen) {
                    for (bucket in buckets) {
                        if (i < bucket.size) {
                            interleaved.add(bucket[i])
                        }
                    }
                }

                // Keep distinct by (source + normalized title) or unique stream identity so users can pick source
                val uniqueTracks = interleaved
                    .filter { it.title.isNotBlank() }
                    .distinctBy { "${it.source.name}|${normalizeForMatch(it.title)}|${normalizeForMatch(it.artist)}" }
                    .take(limit)

                Result.success(uniqueTracks)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getTrendingTracks(limit: Int): Result<List<Track>> = withContext(Dispatchers.IO) {
        try {
            val deezerCharts = try {
                val res = ApiModule.deezerApi.getChartTracks(limit)
                if (res.isSuccessful) {
                    res.body()?.data?.map { mapDeezerTrack(it) }.orEmpty()
                } else {
                    emptyList()
                }
            } catch (_: Exception) {
                emptyList()
            }

            if (deezerCharts.isNotEmpty()) {
                return@withContext Result.success(deezerCharts.take(limit))
            }

            val jioSaavn = JioSaavnHelper.searchSongs("top hits", limit)
            if (jioSaavn.isNotEmpty()) {
                return@withContext Result.success(jioSaavn.take(limit))
            }

            searchTracks("top hits", limit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getSpotifyTopCharts(limit: Int): Result<List<Track>> = withContext(Dispatchers.IO) {
        try {
            val raw = SpotifyEmbedHelper.fetchPlaylist(SpotifyEmbedHelper.PLAYLIST_GLOBAL_TOP_50)
                .ifEmpty { SpotifyEmbedHelper.fetchPlaylist(SpotifyEmbedHelper.PLAYLIST_TODAYS_TOP_HITS) }
                .take(limit)

            // Enrich visible top tracks with real album art & pre-cache stream URLs concurrently
            val enriched = coroutineScope {
                raw.mapIndexed { idx, track ->
                    if (idx < 10) {
                        async {
                            val match = runCatching {
                                val candidates = JioSaavnHelper.searchSongs(
                                    "${cleanTrackTitle(track.title)} ${track.artist.substringBefore(",")}",
                                    3
                                )
                                findBestTrackMatch(track.title, track.artist, candidates)
                            }.getOrNull()

                            if (match != null) {
                                if (!match.streamUrl.isNullOrBlank()) {
                                    streamCache[track.id] = CachedStream(
                                        ResolvedStream(
                                            url = match.streamUrl,
                                            isPreviewOnly = false,
                                            qualityLabel = match.streamQualityLabel ?: "320kbps AAC"
                                        ),
                                        System.currentTimeMillis()
                                    )
                                }
                                track.copy(
                                    artworkUrl = match.artworkUrl.ifBlank { track.artworkUrl },
                                    album = match.album.ifBlank { track.album }
                                )
                            } else {
                                track
                            }
                        }
                    } else {
                        async { track }
                    }
                }.map { it.await() }
            }
            Result.success(enriched)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getYouTubeTrending(limit: Int): Result<List<Track>> = withContext(Dispatchers.IO) {
        try {
            val yt = YouTubeExtractorHelper.searchYouTubeMusic("trending songs official audio", limit)
            if (yt.isNotEmpty()) {
                return@withContext Result.success(yt.take(limit))
            }
            val piped = searchPiped("trending music")
            Result.success(piped.take(limit))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getRelatedTracks(track: Track, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        try {
            val currentKey = "${normalizeForMatch(track.title)}|${normalizeForMatch(track.artist)}"
            val primaryArtist = track.artist.substringBefore(",").substringBefore("&").trim()
            val queries = buildList {
                if (primaryArtist.isNotBlank() && !primaryArtist.equals("YouTube Music", ignoreCase = true)) {
                    add("$primaryArtist hits")
                }
                if (!track.genre.isNullOrBlank()) {
                    add("${track.genre} hits")
                }
                add("top hits")
            }

            val candidates = mutableListOf<Track>()
            coroutineScope {
                val jobs = queries.take(2).map { q ->
                    async { JioSaavnHelper.searchSongs(q, 10) }
                }
                val deezerJob = async {
                    if (primaryArtist.isNotBlank()) searchDeezer(primaryArtist, 8) else emptyList()
                }
                jobs.forEach { candidates.addAll(it.await()) }
                candidates.addAll(deezerJob.await())
            }

            if (candidates.isEmpty()) {
                candidates.addAll(YouTubeExtractorHelper.searchYouTubeMusic(primaryArtist.ifBlank { "top songs" }, 10))
            }

            val filtered = candidates
                .filter { candidate ->
                    val key = "${normalizeForMatch(candidate.title)}|${normalizeForMatch(candidate.artist)}"
                    candidate.title.isNotBlank() &&
                        key != currentKey &&
                        normalizeForMatch(candidate.title) != normalizeForMatch(track.title)
                }
                .distinctBy { "${normalizeForMatch(it.title)}|${normalizeForMatch(it.artist)}" }
                .take(limit)

            // Pre-cache JioSaavn URLs we already fetched so next songs play instantly
            filtered.forEach { related ->
                if (related.source == TrackSource.JIOSAAVN && !related.streamUrl.isNullOrBlank()) {
                    streamCache[related.id] = CachedStream(
                        ResolvedStream(
                            url = related.streamUrl,
                            isPreviewOnly = false,
                            qualityLabel = related.streamQualityLabel ?: "320kbps AAC"
                        ),
                        System.currentTimeMillis()
                    )
                }
            }

            filtered
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun searchITunes(query: String, limit: Int): List<Track> {
        return try {
            val res = ApiModule.iTunesApi.searchTracks(query, limit = limit)
            if (res.isSuccessful) {
                res.body()?.results?.map { mapITunesTrack(it) }.orEmpty()
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun searchDeezer(query: String, limit: Int): List<Track> {
        return try {
            val res = ApiModule.deezerApi.searchTracks(query, limit = limit)
            if (res.isSuccessful) {
                res.body()?.data?.map { mapDeezerTrack(it) }.orEmpty()
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun searchPiped(query: String): List<Track> {
        repeat(Constants.PIPED_INSTANCES.size) {
            try {
                val res = ApiModule.getPipedApi().search(query)
                if (res.isSuccessful) {
                    val items = res.body()?.items.orEmpty()
                    if (items.isNotEmpty()) {
                        return items.mapNotNull { video ->
                            val videoId = extractYouTubeId(video.url)
                            if (videoId.isNotBlank()) mapPipedVideo(video, videoId) else null
                        }
                    }
                }
            } catch (_: Exception) {
                // Rotate to next instance
            }
            ApiModule.rotatePipedInstance()
        }
        return emptyList()
    }

    private suspend fun searchInvidious(query: String): List<Track> {
        repeat(Constants.INVIDIOUS_INSTANCES.size) {
            try {
                val res = ApiModule.getInvidiousApi().search(query)
                if (res.isSuccessful) {
                    val items = res.body().orEmpty()
                    if (items.isNotEmpty()) {
                        return items.filter { it.videoId.isNotBlank() }.map { mapInvidiousVideo(it) }
                    }
                }
            } catch (_: Exception) {
                // Rotate to next instance
            }
            ApiModule.rotateInvidiousInstance()
        }
        return emptyList()
    }

    override suspend fun getTrackById(id: String, source: TrackSource): Result<Track?> = withContext(Dispatchers.IO) {
        try {
            when (source) {
                TrackSource.ITUNES -> {
                    val cleanId = id.removePrefix("itunes_")
                    val result = ApiModule.iTunesApi.lookupTrack(cleanId)
                    val track = if (result.isSuccessful) {
                        result.body()?.results?.firstOrNull()?.let { mapITunesTrack(it) }
                    } else null
                    Result.success(track)
                }
                else -> Result.success(getTrackByIdLocal(id))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun resolveStreamUrl(track: Track): Result<String> {
        return resolveStream(track).map { it.url }
    }

    override suspend fun resolveStream(track: Track): Result<ResolvedStream> = withContext(Dispatchers.IO) {
        // 0. Instant cache hit
        val cached = streamCache[track.id]
        if (cached != null && (System.currentTimeMillis() - cached.cachedAtMs) < streamCacheTtlMs) {
            return@withContext Result.success(cached.stream)
        }

        // 1. Prefer downloaded local file when available
        val localTrack = trackDao.getTrackById(track.id)
        if (localTrack?.isDownloaded == true && !localTrack.localFilePath.isNullOrBlank()) {
            val localFile = File(localTrack.localFilePath)
            if (localFile.exists() && localFile.length() > 0) {
                return@withContext Result.success(
                    ResolvedStream(localFile.toURI().toString(), isPreviewOnly = false, qualityLabel = "Offline AAC")
                )
            }
        }
        if (track.isDownloaded && !track.localFilePath.isNullOrBlank()) {
            val localFile = File(track.localFilePath)
            if (localFile.exists() && localFile.length() > 0) {
                return@withContext Result.success(
                    ResolvedStream(localFile.toURI().toString(), isPreviewOnly = false, qualityLabel = "Offline AAC")
                )
            }
        }

        // 2. Resolve full stream by source
        val result = when (track.source) {
            TrackSource.YOUTUBE -> resolveYouTubeByVideoId(track.id.removePrefix("youtube_"), track)
            TrackSource.PIPED -> resolveYouTubeByVideoId(track.id.removePrefix("piped_"), track)
            TrackSource.INVIDIOUS -> resolveYouTubeByVideoId(track.id.removePrefix("invidious_"), track)
            TrackSource.JIOSAAVN -> {
                val url = track.streamUrl ?: track.downloadUrl
                if (!url.isNullOrBlank()) {
                    Result.success(
                        ResolvedStream(
                            url = url,
                            isPreviewOnly = false,
                            qualityLabel = track.streamQualityLabel ?: "320kbps AAC"
                        )
                    )
                } else {
                    resolveFullAudioForMetadataTrack(track)
                }
            }
            TrackSource.SOUNDCLOUD -> {
                val scUrl = track.downloadUrl
                val extracted = scUrl?.let { YouTubeExtractorHelper.extractSoundCloudAudioUrl(it) }
                if (!extracted.isNullOrBlank()) {
                    Result.success(ResolvedStream(extracted, isPreviewOnly = false, qualityLabel = "SoundCloud"))
                } else {
                    resolveFullAudioForMetadataTrack(track)
                }
            }
            TrackSource.ITUNES, TrackSource.DEEZER, TrackSource.SPOTIFY -> {
                resolveFullAudioForMetadataTrack(track)
            }
            TrackSource.LOCAL -> {
                val url = track.localFilePath ?: track.streamUrl
                if (!url.isNullOrBlank()) {
                    Result.success(ResolvedStream(url, isPreviewOnly = false, qualityLabel = "Local File"))
                } else {
                    Result.failure(Exception("Local file not found"))
                }
            }
            TrackSource.UNKNOWN -> {
                val url = track.streamUrl ?: track.downloadUrl
                if (!url.isNullOrBlank()) {
                    Result.success(ResolvedStream(url, isPreviewOnly = false, qualityLabel = "Audio Stream"))
                } else {
                    resolveFullAudioForMetadataTrack(track)
                }
            }
        }

        if (result is Result.Success && !result.value.isPreviewOnly) {
            streamCache[track.id] = CachedStream(result.value, System.currentTimeMillis())
        }
        result
    }

    private suspend fun resolveYouTubeByVideoId(videoId: String, track: Track): Result<ResolvedStream> {
        // 1. Direct on-device extraction via NewPipeExtractor
        val directUrl = YouTubeExtractorHelper.extractYouTubeAudioUrl(videoId)
        if (!directUrl.isNullOrBlank()) {
            return Result.success(ResolvedStream(directUrl, isPreviewOnly = false, qualityLabel = "YouTube Audio"))
        }

        // 2. Fallback to Piped / Invidious
        val piped = resolvePipedStream(videoId)
        if (piped is Result.Success) {
            return Result.success(ResolvedStream(piped.value, isPreviewOnly = false, qualityLabel = "YouTube • Piped"))
        }
        val invidious = resolveInvidiousStream(videoId)
        if (invidious is Result.Success) {
            return Result.success(ResolvedStream(invidious.value, isPreviewOnly = false, qualityLabel = "YouTube • Invidious"))
        }

        // 3. Fallback to JioSaavn match by song title/artist
        return resolveFullAudioForMetadataTrack(track)
    }

    private suspend fun resolveFullAudioForMetadataTrack(track: Track): Result<ResolvedStream> {
        val cleanTitle = cleanTrackTitle(track.title)
        val cleanArtist = track.artist.substringBefore(",").substringBefore("&").trim()
        val searchQuery = "$cleanTitle $cleanArtist".trim()

        // 1. Official JioSaavn API first (~250-500ms, returns directly without blocking on YouTube)
        val saavnCandidates = JioSaavnHelper.searchSongs(searchQuery, 6)
        val bestSaavn = findBestTrackMatch(track.title, track.artist, saavnCandidates)
            ?: saavnCandidates.firstOrNull { !it.streamUrl.isNullOrBlank() }
        val saavnUrl = bestSaavn?.streamUrl
        if (!saavnUrl.isNullOrBlank()) {
            return Result.success(
                ResolvedStream(
                    url = saavnUrl,
                    isPreviewOnly = false,
                    qualityLabel = bestSaavn.streamQualityLabel ?: "320kbps AAC"
                )
            )
        }

        // 2. YouTube Music on-device search + NewPipeExtractor stream extraction
        val ytCandidates = YouTubeExtractorHelper.searchYouTubeMusic(searchQuery, 5)
        val orderedYt = buildList {
            findBestTrackMatch(track.title, track.artist, ytCandidates)?.let { add(it) }
            addAll(ytCandidates)
        }.distinctBy { it.id }

        for (candidate in orderedYt.take(3)) {
            val videoId = candidate.id.removePrefix("youtube_")
            val directUrl = YouTubeExtractorHelper.extractYouTubeAudioUrl(videoId)
            if (!directUrl.isNullOrBlank()) {
                return Result.success(
                    ResolvedStream(directUrl, isPreviewOnly = false, qualityLabel = "YouTube Audio")
                )
            }
        }

        // 3. SoundCloud via NewPipeExtractor
        val scCandidates = YouTubeExtractorHelper.searchSoundCloud(searchQuery, 4)
        for (candidate in scCandidates.take(2)) {
            val scUrl = candidate.downloadUrl ?: continue
            val directUrl = YouTubeExtractorHelper.extractSoundCloudAudioUrl(scUrl)
            if (!directUrl.isNullOrBlank()) {
                return Result.success(
                    ResolvedStream(directUrl, isPreviewOnly = false, qualityLabel = "SoundCloud")
                )
            }
        }

        // 4. Piped fallback
        val pipedMatches = searchPiped(searchQuery)
        for (candidate in pipedMatches.take(2)) {
            val videoId = candidate.id.removePrefix("piped_")
            val stream = resolvePipedStream(videoId)
            if (stream is Result.Success) {
                return Result.success(
                    ResolvedStream(stream.value, isPreviewOnly = false, qualityLabel = "YouTube • Piped")
                )
            }
        }

        // 5. Last resort: 30s preview URL (marked explicitly as preview)
        val preview = track.streamUrl ?: track.downloadUrl
        return if (!preview.isNullOrBlank()) {
            Result.success(ResolvedStream(preview, isPreviewOnly = true, qualityLabel = "30s Preview"))
        } else {
            Result.failure(Exception("Could not find a playable stream for ${track.title}"))
        }
    }

    private suspend fun resolvePipedStream(videoId: String): Result<String> {
        repeat(Constants.PIPED_INSTANCES.size) {
            try {
                val result = ApiModule.getPipedApi().getStreams(videoId)
                if (result.isSuccessful) {
                    val body = result.body()
                    if (body != null) {
                        val bestAudio = body.audioStreams.orEmpty()
                            .filter { !it.url.isNullOrBlank() && (it.mimeType.orEmpty().startsWith("audio/") || it.audioOnly == true) }
                            .maxByOrNull { it.bitrate }
                        if (bestAudio?.url != null) {
                            return Result.success(bestAudio.url)
                        }

                        val bestAdaptive = body.adaptiveFormats.orEmpty()
                            .filter { !it.url.isNullOrBlank() && it.mimeType.orEmpty().startsWith("audio/") }
                            .maxByOrNull { it.bitrate }
                        if (bestAdaptive?.url != null) {
                            return Result.success(bestAdaptive.url)
                        }
                    }
                }
            } catch (_: Exception) {
                // Try next instance
            }
            ApiModule.rotatePipedInstance()
        }
        return Result.failure(Exception("Failed to resolve Piped stream"))
    }

    private suspend fun resolveInvidiousStream(videoId: String): Result<String> {
        repeat(Constants.INVIDIOUS_INSTANCES.size) {
            try {
                val result = ApiModule.getInvidiousApi().getStreams(videoId)
                if (result.isSuccessful) {
                    val body = result.body()
                    if (body != null) {
                        val bestAdaptive = body.adaptiveFormats.orEmpty()
                            .filter {
                                !it.url.isNullOrBlank() &&
                                    (it.type.orEmpty().startsWith("audio/") || it.mimeType.orEmpty().startsWith("audio/"))
                            }
                            .maxByOrNull { it.bitrate?.toIntOrNull() ?: 0 }
                        if (bestAdaptive?.url != null) {
                            return Result.success(bestAdaptive.url)
                        }

                        val bestFormat = body.formatStreams.orEmpty()
                            .filter { !it.url.isNullOrBlank() }
                            .maxByOrNull { it.bitrate?.toIntOrNull() ?: 0 }
                        if (bestFormat?.url != null) {
                            return Result.success(bestFormat.url)
                        }
                    }
                }
            } catch (_: Exception) {
                // Try next instance
            }
            ApiModule.rotateInvidiousInstance()
        }
        return Result.failure(Exception("Failed to resolve Invidious stream"))
    }

    override suspend fun getLyrics(track: Track): Result<List<LyricLine>> = withContext(Dispatchers.IO) {
        try {
            val cleanTitle = cleanTrackTitle(track.title)
            val result = ApiModule.lrclibApi.getLyrics(
                trackName = cleanTitle.ifEmpty { track.title },
                artistName = track.artist,
                albumName = track.album.takeIf { it.isNotBlank() },
                duration = (track.duration / 1000.0).takeIf { it > 0 }
            )
            if (result.isSuccessful) {
                val body = result.body()
                val parsed = parseLrcLyrics(body?.syncedLyrics, body?.plainLyrics)
                if (parsed.isNotEmpty()) {
                    return@withContext Result.success(parsed)
                }
            }

            // Fallback to LRCLib search endpoint
            val searchResult = ApiModule.lrclibApi.searchLyrics(
                trackName = cleanTitle.ifEmpty { track.title },
                artistName = track.artist
            )
            if (searchResult.isSuccessful) {
                val best = searchResult.body()?.firstOrNull {
                    !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank()
                }
                if (best != null) {
                    return@withContext Result.success(parseLrcLyrics(best.syncedLyrics, best.plainLyrics))
                }
            }

            Result.success(emptyList())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Local Database Operations
    override fun getDownloadedTracks(): Flow<List<Track>> {
        return trackDao.getDownloadedTracks().map { entities ->
            entities.map { TrackEntity.toTrack(it) }
        }
    }

    override fun getRecentlyPlayedTracks(limit: Int): Flow<List<Track>> {
        return trackDao.getRecentlyPlayedTracks(limit).map { entities ->
            entities.map { TrackEntity.toTrack(it) }
        }
    }

    override suspend fun recordTrackPlayed(track: Track) {
        withContext(Dispatchers.IO) {
            val existing = trackDao.getTrackById(track.id)
            val now = System.currentTimeMillis()
            if (existing == null) {
                trackDao.insertTrack(
                    TrackEntity.fromTrack(track).copy(lastPlayedAt = now)
                )
            } else {
                trackDao.updateLastPlayedAt(track.id, now)
            }
        }
    }

    override suspend fun getTrackByIdLocal(trackId: String): Track? {
        return trackDao.getTrackById(trackId)?.let { TrackEntity.toTrack(it) }
    }

    override suspend fun insertTrack(track: Track, isDownloaded: Boolean, localFilePath: String?) {
        val entity = TrackEntity.fromTrack(track, isDownloaded, localFilePath)
        trackDao.insertTrack(entity)
    }

    override suspend fun updateTrackDownloadStatus(trackId: String, isDownloaded: Boolean, localFilePath: String?) {
        trackDao.updateDownloadStatus(trackId, isDownloaded, localFilePath)
    }

    override suspend fun deleteLocalTrack(trackId: String) {
        val entity = trackDao.getTrackById(trackId)
        entity?.localFilePath?.let { path ->
            File(path).delete()
        }
        trackDao.deleteTrackById(trackId)
    }

    // Downloads
    override fun getActiveDownloads(): Flow<List<DownloadEntity>> {
        return downloadDao.getDownloadsByStatus(
            listOf(
                DownloadStatus.PENDING.name,
                DownloadStatus.DOWNLOADING.name,
                DownloadStatus.PAUSED.name
            )
        )
    }

    override fun getDownloadProgress(trackId: String): Flow<DownloadEntity?> {
        return downloadDao.getDownloadByTrackIdFlow(trackId)
    }

    override suspend fun startDownload(track: Track): Result<String> = withContext(Dispatchers.IO) {
        try {
            val existing = downloadDao.getDownloadByTrackId(track.id)
            if (existing != null &&
                existing.status != DownloadStatus.COMPLETED.name &&
                existing.status != DownloadStatus.FAILED.name &&
                existing.status != DownloadStatus.CANCELLED.name
            ) {
                return@withContext Result.failure(Exception("Already downloading"))
            }

            if (atomicDownloadCount.get() >= Constants.MAX_CONCURRENT_DOWNLOADS) {
                return@withContext Result.failure(Exception("Max concurrent downloads reached"))
            }

            val streamUrlResult = resolveStreamUrl(track)
            if (streamUrlResult is Result.Failure) {
                return@withContext streamUrlResult
            }
            val streamUrl = streamUrlResult.getOrThrow()

            val musicDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                ?: return@withContext Result.failure(Exception("Cannot access storage"))

            val downloadDir = File(musicDir, "MyMusicApp")
            if (!downloadDir.exists()) {
                downloadDir.mkdirs()
            }

            val safeTitle = track.title.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val fileName = "${track.id}_$safeTitle.m4a"
            val localFile = File(downloadDir, fileName)

            if (trackDao.getTrackById(track.id) == null) {
                trackDao.insertTrack(TrackEntity.fromTrack(track))
            }

            val downloadEntity = DownloadEntity(
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                artworkUrl = track.artworkUrl,
                downloadUrl = streamUrl,
                localFilePath = localFile.absolutePath,
                status = DownloadStatus.PENDING.name
            )

            downloadDao.insertDownload(downloadEntity)
            atomicDownloadCount.incrementAndGet()

            scope.launch(Dispatchers.IO) {
                downloadFile(track, streamUrl, localFile)
            }

            Result.success(localFile.absolutePath)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun downloadFile(
        track: Track,
        url: String,
        file: File
    ) {
        var retryCount = 0
        try {
            while (retryCount < Constants.DOWNLOAD_RETRY_COUNT) {
                try {
                    downloadDao.updateStatus(track.id, DownloadStatus.DOWNLOADING.name)

                    val connection = URL(url).openConnection()
                    connection.connectTimeout = Constants.DOWNLOAD_TIMEOUT_SECONDS * 1000
                    connection.readTimeout = Constants.DOWNLOAD_TIMEOUT_SECONDS * 1000

                    val contentLength = connection.contentLengthLong
                    if (contentLength > 0) {
                        downloadDao.updateProgress(track.id, 0, 0, DownloadStatus.DOWNLOADING.name)
                    }

                    connection.getInputStream().use { inputStream ->
                        FileOutputStream(file).use { outputStream ->
                            val buffer = ByteArray(Constants.DOWNLOAD_CHUNK_SIZE)
                            var totalDownloaded = 0L
                            var len: Int
                            while (inputStream.read(buffer).also { len = it } != -1) {
                                val current = downloadDao.getDownloadByTrackId(track.id)
                                if (current?.status == DownloadStatus.CANCELLED.name) {
                                    file.delete()
                                    return
                                }
                                outputStream.write(buffer, 0, len)
                                totalDownloaded += len
                                val progress = if (contentLength > 0) {
                                    ((totalDownloaded * 100) / contentLength).toInt().coerceIn(0, 100)
                                } else 0
                                downloadDao.updateProgress(
                                    track.id,
                                    progress,
                                    totalDownloaded,
                                    DownloadStatus.DOWNLOADING.name
                                )
                            }
                        }
                    }

                    downloadDao.markCompleted(
                        track.id,
                        DownloadStatus.COMPLETED.name,
                        file.absolutePath,
                        System.currentTimeMillis()
                    )
                    trackDao.updateDownloadStatus(track.id, true, file.absolutePath)
                    return
                } catch (_: Exception) {
                    retryCount++
                    if (retryCount >= Constants.DOWNLOAD_RETRY_COUNT) {
                        downloadDao.updateStatus(track.id, DownloadStatus.FAILED.name)
                        return
                    }
                    delay(Constants.DOWNLOAD_RETRY_DELAY_MS.toLong())
                }
            }
        } finally {
            atomicDownloadCount.decrementAndGet()
        }
    }

    override suspend fun pauseDownload(trackId: String) {
        downloadDao.updateStatus(trackId, DownloadStatus.PAUSED.name)
    }

    override suspend fun resumeDownload(trackId: String) {
        val download = downloadDao.getDownloadByTrackId(trackId)
        if (download != null && download.status == DownloadStatus.PAUSED.name) {
            downloadDao.updateStatus(trackId, DownloadStatus.PENDING.name)
        }
    }

    override suspend fun cancelDownload(trackId: String) {
        downloadDao.updateStatus(trackId, DownloadStatus.CANCELLED.name)
        val download = downloadDao.getDownloadByTrackId(trackId)
        download?.localFilePath?.let { File(it).delete() }
    }

    override suspend fun deleteDownload(trackId: String) {
        val download = downloadDao.getDownloadByTrackId(trackId)
        download?.localFilePath?.let { File(it).delete() }
        downloadDao.deleteDownloadByTrackId(trackId)
        trackDao.updateDownloadStatus(trackId, false, null)
    }

    // Favorites
    override fun getFavoriteTracks(): Flow<List<Track>> {
        return favoriteDao.getFavoriteTracks().map { entities ->
            entities.map { TrackEntity.toTrack(it) }
        }
    }

    override fun isFavorite(trackId: String): Flow<Boolean> {
        return favoriteDao.isFavoriteFlow(trackId).map { it == 1 }
    }

    override suspend fun toggleFavorite(track: Track) {
        if (trackDao.getTrackById(track.id) == null) {
            trackDao.insertTrack(TrackEntity.fromTrack(track))
        }
        val isFav = favoriteDao.isFavorite(track.id) == 1
        if (isFav) {
            favoriteDao.removeFavoriteByTrackId(track.id)
        } else {
            favoriteDao.addFavorite(FavoriteEntity(trackId = track.id))
        }
    }

    // Playlists
    override fun getAllPlaylists(): Flow<List<PlaylistEntity>> {
        return playlistDao.getAllPlaylists()
    }

    override suspend fun createPlaylist(name: String, description: String, artworkUrl: String): Result<Long> {
        return try {
            val playlist = PlaylistEntity(
                name = name,
                description = description,
                artworkUrl = artworkUrl
            )
            val id = playlistDao.insertPlaylist(playlist)
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updatePlaylist(playlist: PlaylistEntity) {
        playlistDao.updatePlaylist(playlist)
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        playlistDao.deletePlaylistById(playlistId)
    }

    override suspend fun addTrackToPlaylist(playlistId: Long, trackId: String) {
        val playlist = playlistDao.getPlaylistById(playlistId)
        playlist?.let {
            val trackIds = it.trackIds.split(",").filter { id -> id.isNotBlank() }.toMutableSet()
            trackIds.add(trackId)
            playlistDao.updatePlaylistTracks(playlistId, trackIds.joinToString(","), System.currentTimeMillis())
        }
    }

    override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        val playlist = playlistDao.getPlaylistById(playlistId)
        playlist?.let {
            val trackIds = it.trackIds.split(",").filter { id -> id.isNotBlank() }.toMutableSet()
            trackIds.remove(trackId)
            playlistDao.updatePlaylistTracks(playlistId, trackIds.joinToString(","), System.currentTimeMillis())
        }
    }

    // Mapping functions
    private fun mapITunesTrack(track: ITunesTrack): Track {
        val rawArt = track.artworkUrl600 ?: track.artworkUrl100.orEmpty()
        val artworkUrl = rawArt.replace("100x100", "600x600")

        return Track(
            id = "itunes_${track.trackId}",
            title = track.trackName,
            artist = track.artistName,
            album = track.collectionName.orEmpty(),
            artworkUrl = artworkUrl,
            duration = track.trackTimeMillis ?: 0L,
            streamUrl = track.previewUrl,
            downloadUrl = track.previewUrl,
            source = TrackSource.ITUNES,
            trackNumber = track.trackNumber ?: 0,
            discNumber = track.discNumber ?: 0,
            genre = track.primaryGenreName,
            releaseDate = track.releaseDate,
            isExplicit = track.trackExplicitness == "explicit"
        )
    }

    private fun mapDeezerTrack(track: DeezerTrack): Track {
        val artwork = track.album?.coverXl
            ?: track.album?.coverBig
            ?: track.album?.coverMedium
            ?: ""

        return Track(
            id = "deezer_${track.id}",
            title = track.title,
            artist = track.artist?.name.orEmpty(),
            album = track.album?.title.orEmpty(),
            artworkUrl = artwork,
            duration = track.duration.toLong() * 1000L,
            streamUrl = track.preview,
            downloadUrl = track.preview,
            source = TrackSource.DEEZER,
            isExplicit = track.explicitLyrics
        )
    }

    private fun mapPipedVideo(video: PipedVideo, videoId: String): Track {
        val thumbnail = video.thumbnail?.takeIf { it.isNotBlank() }
            ?: "https://img.youtube.com/vi/$videoId/hqdefault.jpg"
        val artist = video.uploaderName ?: video.channelName ?: "YouTube"

        return Track(
            id = "piped_$videoId",
            title = video.title,
            artist = artist,
            album = artist,
            artworkUrl = thumbnail,
            duration = video.duration * 1000L,
            source = TrackSource.PIPED
        )
    }

    private fun mapInvidiousVideo(video: InvidiousVideo): Track {
        val videoId = video.videoId
        val thumbnail = (video.videoThumbnails ?: video.thumbnails)
            ?.maxByOrNull { it.width * it.height }
            ?.url
            ?: "https://img.youtube.com/vi/$videoId/hqdefault.jpg"
        val artist = video.author.orEmpty().ifBlank { "YouTube" }

        return Track(
            id = "invidious_$videoId",
            title = video.title,
            artist = artist,
            album = artist,
            artworkUrl = thumbnail,
            duration = video.lengthSeconds.toLong() * 1000L,
            source = TrackSource.INVIDIOUS
        )
    }

    private fun extractYouTubeId(url: String): String {
        if (url.contains("v=")) {
            return url.substringAfter("v=").substringBefore("&")
        }
        return url.substringAfterLast("/").substringBefore("?")
    }
}

private val BRACKET_TAG_REGEX = Regex("""\s*\(.*?\)|\s*\[.*?]""")
private val NON_ALNUM_REGEX = Regex("""[^a-z0-9\s]""")

fun cleanTrackTitle(title: String): String {
    return title.replace(BRACKET_TAG_REGEX, "").trim()
}

fun normalizeForMatch(input: String): String {
    return cleanTrackTitle(input)
        .lowercase()
        .replace(NON_ALNUM_REGEX, " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
}

fun findBestTrackMatch(targetTitle: String, targetArtist: String, candidates: List<Track>): Track? {
    if (candidates.isEmpty()) return null
    val titleTokens = normalizeForMatch(targetTitle).split(" ").filter { it.length > 1 }.toSet()
    val artistTokens = normalizeForMatch(targetArtist).split(" ").filter { it.length > 1 }.toSet()
    if (titleTokens.isEmpty()) return candidates.firstOrNull()

    return candidates
        .map { candidate ->
            val candTitle = normalizeForMatch(candidate.title)
            val candArtist = normalizeForMatch(candidate.artist)
            val candTitleTokens = candTitle.split(" ").toSet()
            val candAllTokens = (candTitle + " " + candArtist).split(" ").toSet()

            val titleOverlap = titleTokens.count { it in candTitleTokens }.toDouble() / titleTokens.size
            val artistOverlap = if (artistTokens.isEmpty()) 0.5 else {
                artistTokens.count { it in candAllTokens }.toDouble() / artistTokens.size
            }
            val score = titleOverlap * 0.7 + artistOverlap * 0.3
            candidate to score
        }
        .filter { it.second >= 0.45 }
        .maxByOrNull { it.second }
        ?.first
}

private val LRC_LINE_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]\s*(.*)""")

fun parseLrcLyrics(syncedLyrics: String?, plainLyrics: String?): List<LyricLine> {
    if (!syncedLyrics.isNullOrBlank()) {
        val parsed = syncedLyrics.lines().mapNotNull { rawLine ->
            val match = LRC_LINE_REGEX.find(rawLine.trim()) ?: return@mapNotNull null
            val minutes = match.groupValues[1].toLongOrNull() ?: 0L
            val seconds = match.groupValues[2].toLongOrNull() ?: 0L
            val fracStr = match.groupValues[3]
            val millis = when (fracStr.length) {
                0 -> 0L
                1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                else -> fracStr.take(3).toLongOrNull() ?: 0L
            }
            val timestamp = (minutes * 60L + seconds) * 1000L + millis
            LyricLine(timestamp = timestamp, text = match.groupValues[4].trim())
        }.sortedBy { it.timestamp }

        if (parsed.isNotEmpty()) return parsed
    }

    if (!plainLyrics.isNullOrBlank()) {
        return plainLyrics.lines()
            .mapIndexed { index, line -> LyricLine(timestamp = index * 3000L, text = line.trim()) }
    }

    return emptyList()
}
