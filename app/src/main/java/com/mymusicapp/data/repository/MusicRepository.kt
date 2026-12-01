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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class ResolvedStream(
    val url: String,
    val isPreviewOnly: Boolean,
    val qualityLabel: String,
    val hasVideo: Boolean = false,
    val pairedAudioUrl: String? = null,
    val userAgent: String? = null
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
    suspend fun getRelatedTracks(
        track: Track,
        limit: Int = 12,
        searchContext: String? = null,
        excludeTitleKeys: Set<String> = emptySet()
    ): List<Track>
    suspend fun getTrackById(id: String, source: TrackSource): Result<Track?>

    // Streaming
    suspend fun resolveStream(track: Track): Result<ResolvedStream>
    suspend fun resolveVideoStream(track: Track): Result<ResolvedStream>
    suspend fun resolveFallbackStream(track: Track): Result<ResolvedStream>
    suspend fun invalidateStreamCache(track: Track)
    suspend fun resolveStreamUrl(track: Track): Result<String>
    fun prefetchTracks(tracks: List<Track>)

    // Lyrics
    suspend fun getLyrics(track: Track): Result<List<LyricLine>>

    // Local Database
    fun getDownloadedTracks(): Flow<List<Track>>
    fun getRecentlyPlayedTracks(limit: Int = 50): Flow<List<Track>>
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
    fun getPlaylistTracks(playlistId: Long): Flow<List<Track>>
    suspend fun createPlaylist(name: String, description: String, artworkUrl: String): Result<Long>
    suspend fun updatePlaylist(playlist: PlaylistEntity)
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun addTrackToPlaylist(playlistId: Long, trackId: String)
    suspend fun addTrackToPlaylist(playlistId: Long, track: Track)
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
    private val videoCache = ConcurrentHashMap<String, CachedStream>()
    private val inFlightPrefetches = ConcurrentHashMap.newKeySet<String>()
    private val streamCacheTtlMs = 30 * 60 * 1000L // 30 minutes (avoids stale signed CDN URLs)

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

    override suspend fun getRelatedTracks(
        track: Track,
        limit: Int,
        searchContext: String?,
        excludeTitleKeys: Set<String>
    ): List<Track> = withContext(Dispatchers.IO) {
        try {
            val cleanTitle = cleanTrackTitle(track.title)
            val primaryArtist = extractPrimaryArtist(track.artist)

            var seedSaavnId: String? = if (track.source == TrackSource.JIOSAAVN) {
                track.id.removePrefix("jiosaavn_").takeIf { it.isNotBlank() }
            } else {
                null
            }
            var seedLanguage = inferTrackLanguage(track, searchContext)
            var seedGenre = track.genre?.trim()?.takeIf { it.isNotBlank() }

            // Enrich metadata from JioSaavn when track lacks a JioSaavn ID or explicit language
            if (seedSaavnId == null || seedLanguage == null) {
                val lookupQuery = listOf(cleanTitle, primaryArtist)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                if (lookupQuery.isNotBlank()) {
                    val saavnMatches = JioSaavnHelper.searchSongs(lookupQuery, 5)
                    val matched = findBestTrackMatch(track.title, track.artist, saavnMatches)
                    if (matched != null) {
                        seedSaavnId = seedSaavnId ?: matched.id.removePrefix("jiosaavn_").takeIf { it.isNotBlank() }
                        seedLanguage = seedLanguage ?: matched.language
                        seedGenre = seedGenre ?: matched.genre
                    }
                }
            }

            val ytVideoId = when (track.source) {
                TrackSource.YOUTUBE -> track.id.removePrefix("youtube_")
                TrackSource.PIPED -> track.id.removePrefix("piped_")
                TrackSource.INVIDIOUS -> track.id.removePrefix("invidious_")
                else -> null
            }?.takeIf { it.isNotBlank() }

            val cleanSearch = searchContext?.trim()?.takeIf {
                it.isNotBlank() &&
                    !SpotifyEmbedHelper.isSpotifyUrl(it) &&
                    !isTitleMatchQuery(it, track.title)
            }

            // Build targeted queries tailored to search intent + language + genre + artist + fresh discovery
            val contextualQueries = buildList {
                if (cleanSearch != null) {
                    val langAlreadyInSearch = seedLanguage != null &&
                        cleanSearch.contains(seedLanguage, ignoreCase = true)
                    add(if (seedLanguage != null && !langAlreadyInSearch) "$cleanSearch $seedLanguage" else cleanSearch)
                }
                if (primaryArtist.isNotBlank() &&
                    !primaryArtist.equals("YouTube Music", ignoreCase = true) &&
                    !primaryArtist.equals("Spotify", ignoreCase = true) &&
                    !primaryArtist.equals("SoundCloud", ignoreCase = true) &&
                    !primaryArtist.equals("Various Artists", ignoreCase = true)
                ) {
                    val artistQuery = if (seedLanguage != null && !primaryArtist.contains(seedLanguage, ignoreCase = true)) {
                        "$primaryArtist $seedLanguage songs"
                    } else {
                        "$primaryArtist songs"
                    }
                    add(artistQuery)
                }
                when {
                    seedLanguage != null && seedGenre != null -> {
                        add("$seedLanguage $seedGenre songs")
                        add("$seedLanguage latest hits")
                    }
                    seedLanguage != null -> {
                        add("$seedLanguage top hits")
                        add("$seedLanguage trending songs")
                    }
                    seedGenre != null -> {
                        add("$seedGenre top hits")
                        add("$seedGenre new songs")
                    }
                }
                if (isEmpty()) {
                    add("$cleanTitle similar songs")
                }
            }.distinct().take(4)

            val scoredInputs = mutableListOf<Pair<Track, Boolean>>()
            coroutineScope {
                val saavnRecoJob = async {
                    if (seedSaavnId != null) {
                        JioSaavnHelper.getRecommendations(seedSaavnId, seedLanguage, 18)
                            .map { it to true }
                    } else {
                        emptyList()
                    }
                }
                val ytRelatedJob = async {
                    val resolvedYtId = ytVideoId ?: run {
                        val lookupQuery = listOf(cleanTitle, primaryArtist)
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                        if (lookupQuery.isNotBlank()) {
                            val ytLookup = YouTubeExtractorHelper.searchYouTubeMusic(lookupQuery, 3)
                            (findBestTrackMatch(track.title, track.artist, ytLookup) ?: ytLookup.firstOrNull())
                                ?.id?.removePrefix("youtube_")
                        } else null
                    }
                    if (!resolvedYtId.isNullOrBlank()) {
                        YouTubeExtractorHelper.getRelatedTracks(resolvedYtId, 16)
                            .map { it to true }
                    } else {
                        emptyList()
                    }
                }
                val saavnSearchJobs = contextualQueries.map { q ->
                    async { JioSaavnHelper.searchSongs(q, 12).map { it to false } }
                }
                val deezerJob = async {
                    val dzQuery = cleanSearch ?: primaryArtist.takeIf { it.isNotBlank() } ?: seedGenre
                    if (!dzQuery.isNullOrBlank()) searchDeezer(dzQuery, 10).map { it to false } else emptyList()
                }

                scoredInputs.addAll(saavnRecoJob.await())
                scoredInputs.addAll(ytRelatedJob.await())
                saavnSearchJobs.forEach { scoredInputs.addAll(it.await()) }
                scoredInputs.addAll(deezerJob.await())
            }

            if (scoredInputs.isEmpty()) {
                val ytQuery = contextualQueries.firstOrNull() ?: "$primaryArtist $seedLanguage songs".trim()
                scoredInputs.addAll(
                    YouTubeExtractorHelper.searchYouTubeMusic(ytQuery.ifBlank { "top songs" }, 12).map { it to false }
                )
            }

            var ranked = rankRelatedCandidates(
                seedTrack = track,
                seedLanguage = seedLanguage,
                seedGenre = seedGenre,
                searchContext = cleanSearch,
                scoredInputs = scoredInputs,
                limit = limit,
                excludeTitleKeys = excludeTitleKeys
            )

            // If heavy session exclusions exhausted direct matches, pull fresh same-language / discovery tracks
            if (ranked.size < limit / 2) {
                val discoveryQuery = when {
                    seedLanguage != null && seedGenre != null -> "$seedLanguage $seedGenre mix"
                    seedLanguage != null -> "$seedLanguage superhit songs"
                    seedGenre != null -> "$seedGenre popular songs"
                    else -> "top viral songs"
                }
                val extra = (JioSaavnHelper.searchSongs(discoveryQuery, 18) +
                    YouTubeExtractorHelper.searchYouTubeMusic(discoveryQuery, 10))
                    .map { it to false }
                ranked = rankRelatedCandidates(
                    seedTrack = track,
                    seedLanguage = seedLanguage,
                    seedGenre = seedGenre,
                    searchContext = cleanSearch,
                    scoredInputs = scoredInputs + extra,
                    limit = limit,
                    excludeTitleKeys = excludeTitleKeys
                )
            }

            // Pre-cache JioSaavn URLs we already fetched so next songs play instantly
            ranked.forEach { related ->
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

            ranked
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

    override suspend fun resolveVideoStream(track: Track): Result<ResolvedStream> = withContext(Dispatchers.IO) {
        val cached = videoCache[track.id]
        if (cached != null && (System.currentTimeMillis() - cached.cachedAtMs) < streamCacheTtlMs) {
            return@withContext Result.success(cached.stream)
        }

        val directVideoId = when (track.source) {
            TrackSource.YOUTUBE -> track.id.removePrefix("youtube_")
            TrackSource.PIPED -> track.id.removePrefix("piped_")
            TrackSource.INVIDIOUS -> track.id.removePrefix("invidious_")
            else -> null
        }?.takeIf { it.isNotBlank() }

        if (directVideoId != null) {
            val videoRes = YouTubeExtractorHelper.extractYouTubeVideoResult(directVideoId)
            if (videoRes != null) {
                val resolved = ResolvedStream(
                    url = videoRes.videoUrl,
                    isPreviewOnly = false,
                    qualityLabel = "YouTube Video",
                    hasVideo = true,
                    pairedAudioUrl = videoRes.pairedAudioUrl,
                    userAgent = videoRes.userAgent
                )
                videoCache[track.id] = CachedStream(resolved, System.currentTimeMillis())
                return@withContext Result.success(resolved)
            }
        }

        val cleanTitle = cleanTrackTitle(track.title)
        val cleanArtist = extractPrimaryArtist(track.artist)
        val videoQuery = "$cleanTitle $cleanArtist official video".trim()
        val candidates = YouTubeExtractorHelper.searchYouTubeVideos(videoQuery, 5)
            .ifEmpty { YouTubeExtractorHelper.searchYouTubeMusic("$cleanTitle $cleanArtist".trim(), 5) }

        val ordered = buildList {
            findBestTrackMatch(track.title, track.artist, candidates)?.let { add(it) }
            addAll(candidates)
        }.distinctBy { it.id }

        for (candidate in ordered.take(3)) {
            val vid = candidate.id.removePrefix("youtube_")
            val videoRes = YouTubeExtractorHelper.extractYouTubeVideoResult(vid)
            if (videoRes != null) {
                val resolved = ResolvedStream(
                    url = videoRes.videoUrl,
                    isPreviewOnly = false,
                    qualityLabel = "YouTube Video",
                    hasVideo = true,
                    pairedAudioUrl = videoRes.pairedAudioUrl,
                    userAgent = videoRes.userAgent
                )
                videoCache[track.id] = CachedStream(resolved, System.currentTimeMillis())
                return@withContext Result.success(resolved)
            }
        }

        Result.failure(Exception("Music video unavailable for ${track.title}"))
    }

    override suspend fun invalidateStreamCache(track: Track) {
        streamCache.remove(track.id)
        videoCache.remove(track.id)
        when (track.source) {
            TrackSource.YOUTUBE -> YouTubeExtractorHelper.invalidateCachedUrls(track.id.removePrefix("youtube_"))
            TrackSource.PIPED -> YouTubeExtractorHelper.invalidateCachedUrls(track.id.removePrefix("piped_"))
            TrackSource.INVIDIOUS -> YouTubeExtractorHelper.invalidateCachedUrls(track.id.removePrefix("invidious_"))
            else -> Unit
        }
    }

    override suspend fun resolveFallbackStream(track: Track): Result<ResolvedStream> = withContext(Dispatchers.IO) {
        invalidateStreamCache(track)
        val fallback = resolveFullAudioForMetadataTrack(track)
        if (fallback is Result.Success && !fallback.value.isPreviewOnly) {
            streamCache[track.id] = CachedStream(fallback.value, System.currentTimeMillis())
        }
        fallback
    }

    private suspend fun resolveYouTubeByVideoId(videoId: String, track: Track): Result<ResolvedStream> {
        // 1. Direct extraction (ANDROID / IOS InnerTube -> NewPipeExtractor fallback)
        val directRes = YouTubeExtractorHelper.extractYouTubeAudioResult(videoId)
        if (directRes != null) {
            return Result.success(
                ResolvedStream(
                    url = directRes.audioUrl,
                    isPreviewOnly = false,
                    qualityLabel = "YouTube Audio",
                    userAgent = directRes.userAgent
                )
            )
        }

        // 2. Timeboxed fallback to Piped / Invidious so dead proxy instances don't stall playback
        val piped = withTimeoutOrNull(2500L) { resolvePipedStream(videoId) }
        if (piped is Result.Success) {
            return Result.success(ResolvedStream(piped.value, isPreviewOnly = false, qualityLabel = "YouTube • Piped"))
        }
        val invidious = withTimeoutOrNull(2500L) { resolveInvidiousStream(videoId) }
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
            val directRes = YouTubeExtractorHelper.extractYouTubeAudioResult(videoId)
            if (directRes != null) {
                return Result.success(
                    ResolvedStream(
                        url = directRes.audioUrl,
                        isPreviewOnly = false,
                        qualityLabel = "YouTube Audio",
                        userAgent = directRes.userAgent
                    )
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

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getPlaylistTracks(playlistId: Long): Flow<List<Track>> {
        return playlistDao.getPlaylistByIdFlow(playlistId).flatMapLatest { playlist ->
            val orderedIds = playlist?.trackIdList.orEmpty()
            if (orderedIds.isEmpty()) {
                flowOf(emptyList())
            } else {
                trackDao.getTracksByIdsFlow(orderedIds).map { entities ->
                    val byId = entities.associateBy { it.id }
                    orderedIds.mapNotNull { id -> byId[id]?.let { TrackEntity.toTrack(it) } }
                }
            }
        }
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
            val trackIds = it.trackIdList.toMutableList()
            if (!trackIds.contains(trackId)) {
                trackIds.add(trackId)
                playlistDao.updatePlaylistTracks(playlistId, trackIds.joinToString(","), System.currentTimeMillis())
            }
        }
    }

    override suspend fun addTrackToPlaylist(playlistId: Long, track: Track) {
        if (trackDao.getTrackById(track.id) == null) {
            trackDao.insertTrack(TrackEntity.fromTrack(track))
        }
        val playlist = playlistDao.getPlaylistById(playlistId) ?: return
        val trackIds = playlist.trackIdList.toMutableList()
        if (!trackIds.contains(track.id)) {
            trackIds.add(track.id)
            playlistDao.updatePlaylistTracks(playlistId, trackIds.joinToString(","), System.currentTimeMillis())
        }
        if (playlist.artworkUrl.isBlank() && track.artworkUrl.isNotBlank()) {
            playlistDao.updatePlaylistInfo(
                playlistId = playlistId,
                name = playlist.name,
                description = playlist.description,
                artworkUrl = track.artworkUrl,
                dateModified = System.currentTimeMillis()
            )
        }
    }

    override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        val playlist = playlistDao.getPlaylistById(playlistId)
        playlist?.let {
            val trackIds = it.trackIdList.toMutableList()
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
private val HYP_TAG_REGEX = Regex("""\s+[-|]\s+.*$""")
private val PART_TAG_REGEX = Regex(""",\s*(pt\.?|part)\s*\d+.*$""", RegexOption.IGNORE_CASE)
private val NON_ALNUM_REGEX = Regex("""[^a-z0-9\s]""")

fun cleanTrackTitle(title: String): String {
    return title
        .replace(BRACKET_TAG_REGEX, "")
        .replace(PART_TAG_REGEX, "")
        .replace(HYP_TAG_REGEX, "")
        .trim()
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

private val LANGUAGE_KEYWORDS = mapOf(
    "hindi" to "hindi",
    "bollywood" to "hindi",
    "punjabi" to "punjabi",
    "pollywood" to "punjabi",
    "tamil" to "tamil",
    "kollywood" to "tamil",
    "telugu" to "telugu",
    "tollywood" to "telugu",
    "malayalam" to "malayalam",
    "mollywood" to "malayalam",
    "kannada" to "kannada",
    "sandalwood" to "kannada",
    "marathi" to "marathi",
    "bengali" to "bengali",
    "bangla" to "bengali",
    "gujarati" to "gujarati",
    "bhojpuri" to "bhojpuri",
    "haryanvi" to "haryanvi",
    "rajasthani" to "rajasthani",
    "urdu" to "urdu",
    "english" to "english",
    "kpop" to "korean",
    "k-pop" to "korean",
    "korean" to "korean",
    "jpop" to "japanese",
    "j-pop" to "japanese",
    "japanese" to "japanese",
    "spanish" to "spanish",
    "latin" to "spanish"
)

private val VARIANT_SUFFIX_WORDS = setOf(
    "remix", "lofi", "lo", "fi", "slowed", "reverb", "unplugged", "acoustic",
    "cover", "instrumental", "karaoke", "live", "version", "edit", "mashup",
    "duet", "with", "beats", "beat", "jhankar", "pt", "part", "1", "2", "3",
    "sad", "happy", "female", "male", "reprise", "revival", "from", "original", "mix"
)

fun extractPrimaryArtist(artist: String): String {
    return artist
        .substringBefore(",")
        .substringBefore("&")
        .substringBefore(" feat")
        .substringBefore(" ft.")
        .substringBefore(" x ")
        .trim()
}

fun isTitleMatchQuery(query: String, songTitle: String): Boolean {
    val qNorm = normalizeForMatch(query)
    val tNorm = normalizeForMatch(songTitle)
    if (qNorm.isBlank() || tNorm.isBlank()) return false
    if (qNorm == tNorm || tNorm.startsWith("$qNorm ") || qNorm.startsWith("$tNorm ")) return true
    val qTokens = qNorm.split(" ").filter { it.length > 1 }.toSet()
    val tTokens = tNorm.split(" ").filter { it.length > 1 }.toSet()
    if (qTokens.isEmpty() || tTokens.isEmpty()) return false
    val qInT = qTokens.count { it in tTokens }.toDouble() / qTokens.size
    val tInQ = tTokens.count { it in qTokens }.toDouble() / tTokens.size
    return (qInT >= 0.7 && tInQ >= 0.6) || (qTokens.size >= 2 && qInT >= 0.75)
}

private fun isSameSongOrVariant(seedTitle: String, candidateTitle: String): Boolean {
    val seedNorm = normalizeForMatch(seedTitle)
    val candNorm = normalizeForMatch(candidateTitle)
    if (seedNorm.isBlank() || candNorm.isBlank()) return false
    if (seedNorm == candNorm) return true
    if (candNorm.startsWith("$seedNorm ")) {
        val remainder = candNorm.removePrefix(seedNorm).trim().split(" ").filter { it.isNotBlank() }
        if (remainder.isNotEmpty() && remainder.all { it in VARIANT_SUFFIX_WORDS }) {
            return true
        }
    }
    if (seedNorm.startsWith("$candNorm ")) {
        val remainder = seedNorm.removePrefix(candNorm).trim().split(" ").filter { it.isNotBlank() }
        if (remainder.isNotEmpty() && remainder.all { it in VARIANT_SUFFIX_WORDS }) {
            return true
        }
    }
    val seedWords = seedNorm.split(" ").filter { it.length > 1 }
    val candWords = candNorm.split(" ").filter { it.length > 1 }
    // Catch split lyric titles / alternate cuts sharing the exact 3-word opening hook
    if (seedWords.size >= 3 && candWords.size >= 3 && seedWords.take(3) == candWords.take(3)) {
        return true
    }
    return false
}

fun inferTrackLanguage(track: Track, searchContext: String? = null): String? {
    track.language?.trim()?.lowercase()?.takeIf { it.isNotBlank() }?.let { return it }

    val textCorpus = listOfNotNull(
        track.genre,
        track.album,
        track.title,
        searchContext
    ).joinToString(" ")

    for (ch in textCorpus) {
        when (ch) {
            in '\u0900'..'\u097F' -> return "hindi"
            in '\u0A00'..'\u0A7F' -> return "punjabi"
            in '\u0B80'..'\u0BFF' -> return "tamil"
            in '\u0C00'..'\u0C7F' -> return "telugu"
            in '\u0D00'..'\u0D7F' -> return "malayalam"
            in '\u0C80'..'\u0CFF' -> return "kannada"
            in '\u0980'..'\u09FF' -> return "bengali"
            in '\uAC00'..'\uD7AF' -> return "korean"
            in '\u3040'..'\u30FF' -> return "japanese"
        }
    }

    val tokens = textCorpus.lowercase()
        .replace(NON_ALNUM_REGEX, " ")
        .split(" ")
        .filter { it.isNotBlank() }
    for (token in tokens) {
        LANGUAGE_KEYWORDS[token]?.let { return it }
    }
    return null
}

/**
 * Builds the Up Next queue when a user taps a search result:
 * - Single-song title searches keep at most 2 strong same-artist/same-language matches from the
 *   search results so MediaPlaybackService immediately pulls native same-language/genre recommendations.
 * - Broad / artist / genre / language searches keep matching search results in playback order while
 *   filtering out duplicates and conflicting languages.
 */
fun buildSearchPlaybackQueue(
    clickedTrack: Track,
    clickedIndex: Int,
    searchResults: List<Track>,
    searchQuery: String
): List<Track> {
    if (searchResults.isEmpty()) return listOf(clickedTrack)

    val seedLang = inferTrackLanguage(clickedTrack, searchQuery)
    val seedArtist = normalizeForMatch(extractPrimaryArtist(clickedTrack.artist))
    val afterAndBefore = if (clickedIndex in searchResults.indices) {
        searchResults.drop(clickedIndex + 1) + searchResults.take(clickedIndex)
    } else {
        searchResults
    }

    val seenTitles = mutableSetOf(normalizeForMatch(clickedTrack.title))
    val candidates = afterAndBefore.filter { cand ->
        val normTitle = normalizeForMatch(cand.title)
        if (normTitle.isBlank() || normTitle in seenTitles || isSameSongOrVariant(clickedTrack.title, cand.title)) {
            false
        } else {
            seenTitles.add(normTitle)
            true
        }
    }

    val languageAligned = if (seedLang != null) {
        val nonConflicting = candidates.filter { cand ->
            val candLang = inferTrackLanguage(cand)
            candLang == null || candLang.equals(seedLang, ignoreCase = true)
        }
        nonConflicting.ifEmpty { candidates }
    } else {
        candidates
    }

    val isSingleSong = isTitleMatchQuery(searchQuery, clickedTrack.title)
    if (isSingleSong) {
        // For specific song searches, let MediaPlaybackService immediately fill Up Next
        // via song-radio recommendations instead of queuing remixes/alternate versions.
        return listOf(clickedTrack)
    }

    val prioritized = languageAligned.sortedByDescending { cand ->
        var boost = 0
        val candLang = inferTrackLanguage(cand)
        if (seedLang != null && candLang?.equals(seedLang, ignoreCase = true) == true) boost += 30
        val candArtist = normalizeForMatch(extractPrimaryArtist(cand.artist))
        if (seedArtist.isNotBlank() && candArtist.isNotBlank() && candArtist == seedArtist) boost += 25
        if (!clickedTrack.genre.isNullOrBlank() && cand.genre?.equals(clickedTrack.genre, ignoreCase = true) == true) boost += 20
        boost
    }

    return listOf(clickedTrack) + prioritized.take(10)
}

fun rankRelatedCandidates(
    seedTrack: Track,
    seedLanguage: String?,
    seedGenre: String?,
    searchContext: String?,
    scoredInputs: List<Pair<Track, Boolean>>,
    limit: Int,
    excludeTitleKeys: Set<String> = emptySet()
): List<Track> {
    val seedNormArtist = normalizeForMatch(extractPrimaryArtist(seedTrack.artist))
    val seedGenreLower = seedGenre?.trim()?.lowercase().orEmpty()
    val contextTokens = searchContext
        ?.let { normalizeForMatch(it).split(" ").filter { tok -> tok.length > 2 }.toSet() }
        .orEmpty()

    val evaluated = scoredInputs
        .filter { (cand, _) ->
            val normCand = normalizeForMatch(cand.title)
            cand.title.isNotBlank() &&
                cand.id != seedTrack.id &&
                normCand.isNotBlank() &&
                normCand !in excludeTitleKeys &&
                !isSameSongOrVariant(seedTrack.title, cand.title)
        }
        .map { (cand, isNativeReco) ->
            var score = if (isNativeReco) 50 else 0
            val candLang = inferTrackLanguage(cand)

            val langConflict = seedLanguage != null &&
                candLang != null &&
                !candLang.equals(seedLanguage, ignoreCase = true)

            if (seedLanguage != null && candLang != null) {
                score += if (langConflict) -80 else 35
            }

            val candGenreLower = cand.genre?.trim()?.lowercase().orEmpty()
            if (seedGenreLower.isNotBlank() && candGenreLower.isNotBlank()) {
                if (candGenreLower.contains(seedGenreLower) || seedGenreLower.contains(candGenreLower)) {
                    score += 25
                }
            }

            val candArtist = normalizeForMatch(extractPrimaryArtist(cand.artist))
            if (seedNormArtist.isNotBlank() && candArtist.isNotBlank() &&
                (candArtist == seedNormArtist || candArtist.contains(seedNormArtist) || seedNormArtist.contains(candArtist))
            ) {
                score += 20
            }

            if (contextTokens.isNotEmpty()) {
                val candBlob = normalizeForMatch("${cand.title} ${cand.artist} ${cand.album} ${cand.genre.orEmpty()} ${cand.language.orEmpty()}")
                val matches = contextTokens.count { candBlob.contains(it) }
                score += (matches.coerceAtMost(3) * 10)
            }

            Triple(cand, score, langConflict)
        }

    val compatible = evaluated.filter { !it.third }
    val pool = compatible.ifEmpty { evaluated }

    return pool
        .sortedByDescending { it.second }
        .map { it.first }
        .distinctBy { normalizeForMatch(it.title) }
        .take(limit)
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
