package com.mymusicapp.data.repository

import android.content.Context
import android.os.Environment
import com.mymusicapp.data.Constants
import com.mymusicapp.data.api.ApiModule
import com.mymusicapp.data.api.DeezerTrack
import com.mymusicapp.data.api.ITunesTrack
import com.mymusicapp.data.api.InvidiousVideo
import com.mymusicapp.data.api.JioSaavnSong
import com.mymusicapp.data.api.PipedVideo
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
import java.util.concurrent.atomic.AtomicInteger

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
    suspend fun getTrackById(id: String, source: TrackSource): Result<Track?>

    // Streaming
    suspend fun resolveStreamUrl(track: Track): Result<String>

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

    override suspend fun searchTracks(query: String, limit: Int): Result<List<Track>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        try {
            coroutineScope {
                val iTunesDeferred = async { searchITunes(trimmed, limit) }
                val deezerDeferred = async { searchDeezer(trimmed, limit) }
                val pipedDeferred = async { searchPiped(trimmed) }
                val invidiousDeferred = async { searchInvidious(trimmed) }
                val jioSaavnDeferred = async { searchJioSaavn(trimmed, limit) }

                val combined = mutableListOf<Track>()
                combined.addAll(iTunesDeferred.await())
                combined.addAll(deezerDeferred.await())
                combined.addAll(jioSaavnDeferred.await())
                combined.addAll(pipedDeferred.await())
                combined.addAll(invidiousDeferred.await())

                val uniqueTracks = combined
                    .filter { it.title.isNotBlank() }
                    .distinctBy { "${it.title.trim().lowercase()}|${it.artist.trim().lowercase()}" }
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

            // Fallback to searching top hits across sources
            searchTracks("top hits", limit)
        } catch (e: Exception) {
            Result.failure(e)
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

    private suspend fun searchJioSaavn(query: String, limit: Int): List<Track> {
        return try {
            val res = ApiModule.jioSaavnApi.search(query, limit = limit)
            if (res.isSuccessful) {
                val body = res.body()
                val songs = body?.data?.results
                    ?: body?.data?.data
                    ?: body?.results?.songs?.results
                    ?: body?.results?.songs?.data
                    ?: emptyList()
                songs.map { mapJioSaavnSong(it) }
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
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
                TrackSource.JIOSAAVN -> {
                    val cleanId = id.removePrefix("jiosaavn_")
                    val result = ApiModule.jioSaavnApi.getSongDetails(cleanId)
                    val songs = if (result.isSuccessful) {
                        val body = result.body()
                        body?.data?.results ?: body?.data?.data ?: body?.results?.songs?.results ?: emptyList()
                    } else emptyList()
                    Result.success(songs.firstOrNull()?.let { mapJioSaavnSong(it) })
                }
                else -> Result.success(getTrackByIdLocal(id))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun resolveStreamUrl(track: Track): Result<String> = withContext(Dispatchers.IO) {
        // 1. Prefer downloaded local file when available
        val localTrack = trackDao.getTrackById(track.id)
        if (localTrack?.isDownloaded == true && !localTrack.localFilePath.isNullOrBlank()) {
            val localFile = File(localTrack.localFilePath)
            if (localFile.exists() && localFile.length() > 0) {
                return@withContext Result.success(localFile.toURI().toString())
            }
        }
        if (track.isDownloaded && !track.localFilePath.isNullOrBlank()) {
            val localFile = File(track.localFilePath)
            if (localFile.exists() && localFile.length() > 0) {
                return@withContext Result.success(localFile.toURI().toString())
            }
        }

        // 2. Resolve based on track source
        when (track.source) {
            TrackSource.PIPED -> {
                val videoId = track.id.removePrefix("piped_")
                val piped = resolvePipedStream(videoId)
                if (piped.isSuccess()) piped else resolveInvidiousStream(videoId)
            }
            TrackSource.INVIDIOUS -> {
                val videoId = track.id.removePrefix("invidious_")
                val invidious = resolveInvidiousStream(videoId)
                if (invidious.isSuccess()) invidious else resolvePipedStream(videoId)
            }
            TrackSource.JIOSAAVN -> {
                val url = track.streamUrl ?: track.downloadUrl
                if (!url.isNullOrBlank()) Result.success(url)
                else Result.failure(Exception("No stream URL available for track"))
            }
            TrackSource.ITUNES, TrackSource.DEEZER -> {
                // Metadata sources only have 30s previews — resolve full audio via JioSaavn/Piped/Invidious
                resolveFullAudioForMetadataTrack(track)
            }
            TrackSource.LOCAL -> {
                val url = track.localFilePath ?: track.streamUrl
                if (!url.isNullOrBlank()) Result.success(url)
                else Result.failure(Exception("Local file not found"))
            }
            TrackSource.UNKNOWN -> {
                val url = track.streamUrl ?: track.downloadUrl
                if (!url.isNullOrBlank()) Result.success(url)
                else resolveFullAudioForMetadataTrack(track)
            }
        }
    }

    private suspend fun resolveFullAudioForMetadataTrack(track: Track): Result<String> {
        val searchQuery = "${track.title} ${track.artist}".trim()

        // Try JioSaavn first (direct fast CDN stream)
        val saavnMatches = searchJioSaavn(searchQuery, 5)
        val saavnUrl = saavnMatches.firstOrNull { !it.downloadUrl.isNullOrBlank() }?.downloadUrl
        if (!saavnUrl.isNullOrBlank()) {
            return Result.success(saavnUrl)
        }

        // Try Piped (YouTube audio)
        val pipedMatches = searchPiped(searchQuery)
        for (candidate in pipedMatches.take(3)) {
            val videoId = candidate.id.removePrefix("piped_")
            val stream = resolvePipedStream(videoId)
            if (stream.isSuccess()) return stream
        }

        // Try Invidious (YouTube audio)
        val invidiousMatches = searchInvidious(searchQuery)
        for (candidate in invidiousMatches.take(3)) {
            val videoId = candidate.id.removePrefix("invidious_")
            val stream = resolveInvidiousStream(videoId)
            if (stream.isSuccess()) return stream
        }

        // Fall back to 30s preview URL if full source failed
        val preview = track.streamUrl ?: track.downloadUrl
        return if (!preview.isNullOrBlank()) {
            Result.success(preview)
        } else {
            Result.failure(Exception("Could not resolve audio stream for ${track.title}"))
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
            val cleanTitle = track.title.replace(Regex("\\s*\\(.*?\\)|\\s*\\[.*?\\]"), "").trim()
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

            // Ensure track is in tracks table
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

    private fun mapJioSaavnSong(song: JioSaavnSong): Track {
        val artworkUrl = song.image
            ?.firstOrNull { it.quality == "500x500" }?.let { it.url ?: it.link }
            ?: song.image?.lastOrNull()?.let { it.url ?: it.link }
            ?: ""

        val downloadUrl = song.downloadUrl
            ?.firstOrNull { it.quality == "320kbps" }?.let { it.url ?: it.link }
            ?: song.downloadUrl?.lastOrNull()?.let { it.url ?: it.link }
            ?: song.mediaUrl

        val artistName = song.primaryArtists?.takeIf { it.isNotBlank() }
            ?: song.artists?.primary?.mapNotNull { it.name }?.joinToString(", ")
            ?: ""

        return Track(
            id = "jiosaavn_${song.id}",
            title = song.name ?: song.title ?: "",
            artist = artistName,
            album = song.album?.name.orEmpty(),
            artworkUrl = artworkUrl,
            duration = (song.duration ?: 0).toLong() * 1000L,
            streamUrl = downloadUrl,
            downloadUrl = downloadUrl,
            source = TrackSource.JIOSAAVN,
            isExplicit = (song.explicitContent ?: 0) == 1
        )
    }

    private fun extractYouTubeId(url: String): String {
        if (url.contains("v=")) {
            return url.substringAfter("v=").substringBefore("&")
        }
        return url.substringAfterLast("/").substringBefore("?")
    }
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
