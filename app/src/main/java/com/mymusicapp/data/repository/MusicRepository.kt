package com.mymusicapp.data.repository

import com.mymusicapp.data.Constants
import com.mymusicapp.data.api.ApiModule
import com.mymusicapp.data.api.ITunesApiService
import com.mymusicapp.data.api.LRCLibApiService
import com.mymusicapp.data.api.PipedApiService
import com.mymusicapp.data.api.InvidiousApiService
import com.mymusicapp.data.api.JioSaavnApiService
import com.mymusicapp.data.api.PipedStreamResponse
import com.mymusicapp.data.api.PipedAudioStream
import com.mymusicapp.data.api.PipedAdaptiveFormat
import com.mymusicapp.data.api.InvidiousStreamResponse
import com.mymusicapp.data.api.InvidiousAdaptiveFormat
import com.mymusicapp.data.api.InvidiousFormatStream
import com.mymusicapp.data.api.JioSaavnSong
import com.mymusicapp.data.api.JioSaavnSongDetailsResponse
import com.mymusicapp.data.api.InvidiousVideo
import com.mymusicapp.data.api.PipedVideo
import com.mymusicapp.data.api.ITunesTrack
import com.mymusicapp.data.api.LyricsResponse
import com.mymusicapp.data.database.AppDatabase
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.model.TrackEntity
import com.mymusicapp.data.model.TrackSource
import com.mymusicapp.data.model.DownloadEntity
import com.mymusicapp.data.model.DownloadStatus
import com.mymusicapp.data.model.FavoriteEntity
import com.mymusicapp.data.model.PlaylistEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Response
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

    fun isSuccess(): Boolean = this is Success
    fun isFailure(): Boolean = this is Failure
    fun getOrThrow(): T = when (this) {
        is Success -> value
        is Failure -> throw exception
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
    // Search
    suspend fun searchTracks(query: String, limit: Int = Constants.DEFAULT_SEARCH_LIMIT): Result<List<Track>>
    suspend fun getTrackById(id: String, source: TrackSource): Result<Track?>

    // Streaming
    suspend fun resolveStreamUrl(track: Track): Result<String>

    // Lyrics
    suspend fun getLyrics(track: Track): Result<String?>

    // Local Database
    fun getDownloadedTracks(): Flow<List<Track>>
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
    private val context: android.content.Context,
    private val database: AppDatabase,
    private val scope: CoroutineScope
) : MusicRepository {

    private val trackDao = database.trackDao()
    private val downloadDao = database.downloadDao()
    private val favoriteDao = database.favoriteDao()
    private val playlistDao = database.playlistDao()

    private val activeDownloads = MutableStateFlow<Map<String, DownloadEntity>>(emptyMap())
    private val downloadProgress = MutableStateFlow<Map<String, DownloadEntity>>(emptyMap())

    private val atomicDownloadCount = AtomicInteger(0)

    override suspend fun searchTracks(query: String, limit: Int): Result<List<Track>> {
        return try {
            val tracks = mutableListOf<Track>()

            // Search iTunes
            val iTunesResult = ApiModule.iTunesApi.searchTracks(query, limit = limit)
            if (iTunesResult.isSuccessful) {
                val body = iTunesResult.body()
                if (body != null) {
                    val iTunesTracks = body.results.map { mapITunesTrack(it) }
                    tracks.addAll(iTunesTracks)
                }
            }

            // Search Piped
            try {
                val pipedResult = ApiModule.getPipedApi().search(query, page = 1)
                if (pipedResult.isSuccessful) {
                    val body = pipedResult.body()
                    if (body != null) {
                        val pipedTracks = body.items.map { mapPipedVideo(it) }
                        tracks.addAll(pipedTracks)
                    }
                }
            } catch (e: Exception) {
                // Try next Piped instance
                ApiModule.rotatePipedInstance()
            }

            // Search Invidious
            try {
                val invidiousResult = ApiModule.getInvidiousApi().search(query)
                if (invidiousResult.isSuccessful) {
                    val body = invidiousResult.body()
                    if (body != null) {
                        val invidiousTracks = body.results.map { mapInvidiousVideo(it) }
                        tracks.addAll(invidiousTracks)
                    }
                }
            } catch (e: Exception) {
                ApiModule.rotateInvidiousInstance()
            }

            // Search JioSaavn
            try {
                val jioSaavnResult = ApiModule.jioSaavnApi.search(query, limit = limit)
                if (jioSaavnResult.isSuccessful) {
                    val body = jioSaavnResult.body()
                    if (body != null) {
                        val songs = body.results?.songs?.data
                        if (songs != null) {
                            val jioSaavnTracks = songs.map { mapJioSaavnSong(it) }
                            tracks.addAll(jioSaavnTracks)
                        }
                    }
                }
            } catch (e: Exception) {
                // JioSaavn might not be available
            }

            // Remove duplicates based on title+artist
            val uniqueTracks = tracks.distinctBy { it.title.lowercase() + it.artist.lowercase() }
            val resultList = uniqueTracks.take(limit)
            Result.success(resultList)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getTrackById(id: String, source: TrackSource): Result<Track?> {
        return try {
            when (source) {
                TrackSource.ITUNES -> {
                    val result = ApiModule.iTunesApi.lookupTrack(id)
                    if (result.isSuccessful) {
                        val body = result.body()
                        if (body != null && body.results.isNotEmpty()) {
                            val track = mapITunesTrack(body.results[0])
                            Result.success(track)
                        } else {
                            Result.success(null)
                        }
                    } else {
                        Result.success(null)
                    }
                }
                TrackSource.PIPED -> {
                    // Piped doesn't have direct ID lookup easily, would need search
                    Result.success(null)
                }
                TrackSource.INVIDIOUS -> {
                    Result.success(null)
                }
                TrackSource.JIOSAAVN -> {
                    val result = ApiModule.jioSaavnApi.getSongDetails(id)
                    if (result.isSuccessful) {
                        val body = result.body()
                        if (body != null) {
                            // Convert JioSaavnSongDetailsResponse to JioSaavnSong
                            val song = JioSaavnSong(
                                id = body.id,
                                name = body.name,
                                primaryArtists = body.primaryArtists,
                                album = body.album,
                                duration = body.duration,
                                image = body.image,
                                downloadUrl = body.downloadUrl,
                                mediaUrl = body.mediaUrl,
                                explicitContent = body.explicitContent
                            )
                            val track = mapJioSaavnSong(song)
                            Result.success(track)
                        } else {
                            Result.success(null)
                        }
                    } else {
                        Result.success(null)
                    }
                }
                else -> Result.success(null)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun resolveStreamUrl(track: Track): Result<String> {
        // If track already has a stream URL, return it
        val streamUrl = track.streamUrl
        if (streamUrl != null) return Result.success(streamUrl)

        return when (track.source) {
            TrackSource.PIPED -> resolvePipedStream(track.id)
            TrackSource.INVIDIOUS -> resolveInvidiousStream(track.id)
            TrackSource.JIOSAAVN -> {
                val url = track.downloadUrl
                if (url != null) Result.success(url) else Result.failure(Exception("No stream URL for JioSaavn track"))
            }
            TrackSource.ITUNES -> {
                val url = track.downloadUrl
                if (url != null) Result.success(url) else Result.failure(Exception("iTunes preview only - 30 seconds"))
            }
            else -> Result.failure(Exception("Unknown track source"))
        }
    }

    private suspend fun resolvePipedStream(videoId: String): Result<String> {
        var attempts = 0
        while (attempts < Constants.PIPED_INSTANCES.size) {
            try {
                val result = ApiModule.getPipedApi().getStreams(videoId)
                if (result.isSuccessful) {
                    val body = result.body()
                    if (body != null) {
                        // Check audioStreams first
                        val audioStreams = body.audioStreams ?: emptyList()
                        val bestAudioStream = audioStreams
                            .filter { it.mimeType.startsWith("audio/") }
                            .maxByOrNull { it.bitrate }
                        if (bestAudioStream != null) {
                            return Result.success(bestAudioStream.url)
                        }

                        // Fall back to adaptiveFormats
                        val adaptiveFormats = body.adaptiveFormats ?: emptyList()
                        val bestAdaptiveStream = adaptiveFormats
                            .filter { it.mimeType.startsWith("audio/") }
                            .maxByOrNull { it.bitrate }
                        if (bestAdaptiveStream != null) {
                            return Result.success(bestAdaptiveStream.url)
                        }
                    }
                }
            } catch (e: Exception) {
                // Try next instance
            }
            ApiModule.rotatePipedInstance()
            attempts++
        }
        return Result.failure(Exception("Failed to resolve Piped stream"))
    }

    private suspend fun resolveInvidiousStream(videoId: String): Result<String> {
        var attempts = 0
        while (attempts < Constants.INVIDIOUS_INSTANCES.size) {
            try {
                val result = ApiModule.getInvidiousApi().getStreams(videoId)
                if (result.isSuccessful) {
                    val body = result.body()
                    if (body != null) {
                        // Check adaptiveFormats first
                        val adaptiveFormats = body.adaptiveFormats ?: emptyList()
                        val bestAdaptive = adaptiveFormats
                            .filter { it.mimeType.startsWith("audio/") }
                            .maxByOrNull { it.bitrate }
                        if (bestAdaptive != null) {
                            return Result.success(bestAdaptive.url)
                        }

                        // Fall back to formatStreams
                        val formatStreams = body.formatStreams ?: emptyList()
                        val bestFormat = formatStreams
                            .filter { it.mimeType.startsWith("audio/") }
                            .maxByOrNull { it.bitrate ?: 0 }
                        if (bestFormat != null) {
                            return Result.success(bestFormat.url)
                        }
                    }
                }
            } catch (e: Exception) {
                // Try next instance
            }
            ApiModule.rotateInvidiousInstance()
            attempts++
        }
        return Result.failure(Exception("Failed to resolve Invidious stream"))
    }

    override suspend fun getLyrics(track: Track): Result<String?> {
        return try {
            val result = ApiModule.lrclibApi.getLyrics(
                trackName = track.title,
                artistName = track.artist,
                albumName = track.album,
                duration = track.duration.toDouble() / 1000
            )
            if (result.isSuccessful) {
                val body = result.body()
                if (body != null) {
                    val lyrics = body.syncedLyrics ?: body.plainLyrics
                    Result.success(lyrics)
                } else {
                    Result.success(null)
                }
            } else {
                Result.success(null)
            }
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

    override suspend fun getTrackByIdLocal(trackId: String): Track? {
        val entity = trackDao.getTrackById(trackId)
        return entity?.let { TrackEntity.toTrack(it) }
    }

    override suspend fun insertTrack(track: Track, isDownloaded: Boolean, localFilePath: String?) {
        val entity = TrackEntity.fromTrack(track, isDownloaded, localFilePath)
        trackDao.insertTrack(entity)
    }

    override suspend fun updateTrackDownloadStatus(trackId: String, isDownloaded: Boolean, localFilePath: String?) {
        trackDao.updateDownloadStatus(trackId, isDownloaded, localFilePath)
    }

    override suspend fun deleteLocalTrack(trackId: String) {
        trackDao.deleteTrackById(trackId)
        // Also delete the local file if exists
        val entity = trackDao.getTrackById(trackId)
        entity?.localFilePath?.let { path ->
            File(path).delete()
        }
    }

    // Downloads
    override fun getActiveDownloads(): Flow<List<DownloadEntity>> {
        return downloadDao.getDownloadsByStatus(listOf(
            DownloadStatus.PENDING.name,
            DownloadStatus.DOWNLOADING.name,
            DownloadStatus.PAUSED.name
        ))
    }

    override fun getDownloadProgress(trackId: String): Flow<DownloadEntity?> {
        return downloadDao.getDownloadByTrackIdFlow(trackId)
    }

    override suspend fun startDownload(track: Track): Result<String> {
        return withContext(Dispatchers.IO) {
            try {
                // Check if already downloading
                val existing = downloadDao.getDownloadByTrackId(track.id)
                if (existing != null && existing.status != DownloadStatus.COMPLETED.name && existing.status != DownloadStatus.FAILED.name) {
                    Result.failure(Exception("Already downloading"))
                } else {
                    // Check concurrent download limit
                    if (atomicDownloadCount.get() >= Constants.MAX_CONCURRENT_DOWNLOADS) {
                        Result.failure(Exception("Max concurrent downloads reached"))
                    } else {
                        // Resolve stream URL if needed
                        val streamUrlResult = resolveStreamUrl(track)
                        if (streamUrlResult is Result.Failure) {
                            streamUrlResult
                        } else {
                            val streamUrl = streamUrlResult.getOrThrow()

                            // Create download directory
                            val musicDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC)
                            if (musicDir == null) {
                                Result.failure(Exception("Cannot access storage"))
                            } else {
                                val downloadDir = File(musicDir, "MyMusicApp")
                                if (!downloadDir.exists()) {
                                    downloadDir.mkdirs()
                                }

                                val fileName = "${track.id}_${track.title.replace("[^a-zA-Z0-9]", "_")}.m4a"
                                val localFile = File(downloadDir, fileName)

                                // Create download entity
                                val downloadEntity = DownloadEntity(
                                    trackId = track.id,
                                    title = track.title,
                                    artist = track.artist,
                                    artworkUrl = track.artworkUrl,
                                    downloadUrl = streamUrl,
                                    status = DownloadStatus.PENDING.name
                                )

                                downloadDao.insertDownload(downloadEntity)
                                atomicDownloadCount.incrementAndGet()

                                // Start actual download in background
                                scope.launch(Dispatchers.IO) {
                                    downloadFile(track, streamUrl, localFile, downloadEntity)
                                }

                                Result.success(localFile.absolutePath)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private suspend fun downloadFile(
        track: Track,
        url: String,
        file: File,
        downloadEntity: DownloadEntity
    ) {
        var retryCount = 0
        while (retryCount < Constants.DOWNLOAD_RETRY_COUNT) {
            try {
                downloadDao.updateStatus(track.id, DownloadStatus.DOWNLOADING.name)

                val connection = URL(url).openConnection()
                connection.connectTimeout = Constants.DOWNLOAD_TIMEOUT_SECONDS * 1000
                connection.readTimeout = Constants.DOWNLOAD_TIMEOUT_SECONDS * 1000

                val contentLength = connection.contentLengthLong
                if (contentLength > 0) {
                    downloadDao.updateProgress(track.id, 0, 0, DownloadStatus.DOWNLOADING.name)
                    // Note: Room doesn't support updating totalBytes directly in this DAO, would need to add
                }

                val inputStream = connection.getInputStream()
                val outputStream = FileOutputStream(file)

                val buffer = ByteArray(Constants.DOWNLOAD_CHUNK_SIZE)
                var totalDownloaded = 0L
                var len: Int

                while (inputStream.read(buffer).also { len = it } != -1) {
                    outputStream.write(buffer, 0, len)
                    totalDownloaded += len

                    val progress = if (contentLength > 0) (totalDownloaded * 100 / contentLength).toInt() else 0
                    downloadDao.updateProgress(track.id, progress, totalDownloaded, DownloadStatus.DOWNLOADING.name)
                }

                outputStream.close()
                inputStream.close()

                // Mark as completed
                downloadDao.markCompleted(
                    track.id,
                    DownloadStatus.COMPLETED.name,
                    file.absolutePath,
                    System.currentTimeMillis()
                )

                // Update track entity
                trackDao.updateDownloadStatus(track.id, true, file.absolutePath)

                atomicDownloadCount.decrementAndGet()
                return

            } catch (e: Exception) {
                retryCount++
                if (retryCount >= Constants.DOWNLOAD_RETRY_COUNT) {
                    downloadDao.updateStatus(track.id, DownloadStatus.FAILED.name)
                    atomicDownloadCount.decrementAndGet()
                    return
                }
                Thread.sleep(Constants.DOWNLOAD_RETRY_DELAY_MS.toLong())
            }
        }
    }

    override suspend fun pauseDownload(trackId: String) {
        downloadDao.updateStatus(trackId, DownloadStatus.PAUSED.name)
    }

    override suspend fun resumeDownload(trackId: String) {
        val download = downloadDao.getDownloadByTrackId(trackId)
        if (download != null && download.status == DownloadStatus.PAUSED.name) {
            // Resume logic would go here
            downloadDao.updateStatus(trackId, DownloadStatus.PENDING.name)
            // Re-start download
        }
    }

    override suspend fun cancelDownload(trackId: String) {
        downloadDao.updateStatus(trackId, DownloadStatus.CANCELLED.name)
        // Delete partial file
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
        val isFav = favoriteDao.isFavorite(track.id) == 1
        if (isFav) {
            favoriteDao.removeFavoriteByTrackId(track.id)
        } else {
            val entity = FavoriteEntity(trackId = track.id)
            favoriteDao.addFavorite(entity)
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
            val trackIds = it.trackIds.split(",").filter { it.isNotBlank() }.toMutableSet()
            trackIds.add(trackId)
            playlistDao.updatePlaylistTracks(playlistId, trackIds.joinToString(","), System.currentTimeMillis())
        }
    }

    override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        val playlist = playlistDao.getPlaylistById(playlistId)
        playlist?.let {
            val trackIds = it.trackIds.split(",").filter { it.isNotBlank() }.toMutableSet()
            trackIds.remove(trackId)
            playlistDao.updatePlaylistTracks(playlistId, trackIds.joinToString(","), System.currentTimeMillis())
        }
    }

    // Mapping functions
    private fun mapITunesTrack(track: ITunesTrack): Track {
        val artworkUrl = track.artworkUrl600
            ?: track.artworkUrl100.replace("100x100", "600x600")
            ?: track.artworkUrl100

        return Track(
            id = "itunes_${track.trackId}",
            title = track.trackName,
            artist = track.artistName,
            album = track.collectionName,
            artworkUrl = artworkUrl,
            duration = track.trackTimeMillis,
            streamUrl = track.previewUrl, // Only 30-second preview
            downloadUrl = track.previewUrl,
            source = TrackSource.ITUNES,
            trackNumber = track.trackNumber ?: 0,
            discNumber = track.discNumber ?: 0,
            genre = track.primaryGenreName,
            releaseDate = track.releaseDate,
            isExplicit = track.trackExplicitness == "explicit"
        )
    }

    private fun mapPipedVideo(video: PipedVideo): Track {
        val videoId = video.url.substringAfterLast("v=")
        val thumbnail = video.thumbnail?.maxByOrNull { it.width * it.height }?.url
            ?: "https://img.youtube.com/vi/${videoId}/maxresdefault.jpg"

        return Track(
            id = "piped_${videoId}",
            title = video.title,
            artist = video.channelName,
            album = video.uploader ?: "",
            artworkUrl = thumbnail,
            duration = video.duration.toLong() * 1000,
            source = TrackSource.PIPED
        )
    }

    private fun mapInvidiousVideo(video: InvidiousVideo): Track {
        val videoId = video.videoId
        val thumbnail = video.thumbnails?.maxByOrNull { it.width * it.height }?.url
            ?: "https://img.youtube.com/vi/${videoId}/maxresdefault.jpg"

        return Track(
            id = "invidious_${videoId}",
            title = video.title,
            artist = video.author,
            album = "",
            artworkUrl = thumbnail,
            duration = video.lengthSeconds.toLong() * 1000,
            source = TrackSource.INVIDIOUS
        )
    }

    private fun mapJioSaavnSong(song: JioSaavnSong): Track {
        val artworkUrl = song.image?.firstOrNull { it.quality == "500x500" || it.quality == "150x150" }?.url
            ?: song.image?.firstOrNull()?.url
            ?: ""

        val downloadUrl = song.downloadUrl?.firstOrNull { it.quality == "320kbps" || it.quality == "160kbps" }?.url
            ?: song.downloadUrl?.firstOrNull()?.url
            ?: song.mediaUrl

        return Track(
            id = "jiosaavn_${song.id}",
            title = song.name,
            artist = song.primaryArtists,
            album = song.album?.name ?: "",
            artworkUrl = artworkUrl,
            duration = (song.duration ?: 0).toLong() * 1000,
            downloadUrl = downloadUrl,
            source = TrackSource.JIOSAAVN,
            isExplicit = (song.explicitContent ?: 0) == 1
        )
    }
}