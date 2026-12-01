package com.mymusicapp.data.database

import androidx.room.*
import com.mymusicapp.data.model.DownloadEntity
import com.mymusicapp.data.model.DownloadStatus
import com.mymusicapp.data.model.FavoriteEntity
import com.mymusicapp.data.model.PlaylistEntity
import com.mymusicapp.data.model.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrack(track: TrackEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTracks(tracks: List<TrackEntity>): List<Long>

    @Update
    suspend fun updateTrack(track: TrackEntity): Int

    @Delete
    suspend fun deleteTrack(track: TrackEntity): Int

    @Query("DELETE FROM tracks WHERE id = :trackId")
    suspend fun deleteTrackById(trackId: String): Int

    @Query("SELECT * FROM tracks WHERE id = :trackId")
    suspend fun getTrackById(trackId: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE id = :trackId")
    fun getTrackByIdFlow(trackId: String): Flow<TrackEntity?>

    @Query("SELECT * FROM tracks WHERE isDownloaded = 1 ORDER BY dateAdded DESC")
    fun getDownloadedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE source = :source ORDER BY dateAdded DESC")
    fun getTracksBySource(source: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks ORDER BY dateAdded DESC")
    fun getAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE title LIKE :query OR artist LIKE :query OR album LIKE :query ORDER BY dateAdded DESC")
    fun searchLocalTracks(query: String): Flow<List<TrackEntity>>

    @Query("SELECT COUNT(*) FROM tracks WHERE isDownloaded = 1")
    suspend fun getDownloadedCount(): Int

    @Query("UPDATE tracks SET isDownloaded = :isDownloaded, localFilePath = :localFilePath WHERE id = :trackId")
    suspend fun updateDownloadStatus(trackId: String, isDownloaded: Boolean, localFilePath: String?): Int

    @Query("SELECT * FROM tracks WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun getRecentlyPlayedTracks(limit: Int = 50): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    fun getTracksByIdsFlow(ids: List<String>): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    suspend fun getTracksByIds(ids: List<String>): List<TrackEntity>

    @Query("UPDATE tracks SET lastPlayedAt = :timestamp WHERE id = :trackId")
    suspend fun updateLastPlayedAt(trackId: String, timestamp: Long): Int
}

@Dao
interface DownloadDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownload(download: DownloadEntity): Long

    @Update
    suspend fun updateDownload(download: DownloadEntity): Int

    @Delete
    suspend fun deleteDownload(download: DownloadEntity): Int

    @Query("DELETE FROM downloads WHERE trackId = :trackId")
    suspend fun deleteDownloadByTrackId(trackId: String): Int

    @Query("SELECT * FROM downloads WHERE trackId = :trackId")
    suspend fun getDownloadByTrackId(trackId: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE trackId = :trackId")
    fun getDownloadByTrackIdFlow(trackId: String): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads WHERE status IN (:statuses) ORDER BY dateStarted DESC")
    fun getDownloadsByStatus(statuses: List<String>): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads ORDER BY dateStarted DESC")
    fun getAllDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status = :status ORDER BY dateStarted DESC")
    fun getDownloadsByStatus(status: String): Flow<List<DownloadEntity>>

    @Query("UPDATE downloads SET progress = :progress, downloadedBytes = :downloadedBytes, status = :status WHERE trackId = :trackId")
    suspend fun updateProgress(trackId: String, progress: Int, downloadedBytes: Long, status: String): Int

    @Query("UPDATE downloads SET status = :status, localFilePath = :localFilePath, dateCompleted = :dateCompleted WHERE trackId = :trackId")
    suspend fun markCompleted(trackId: String, status: String, localFilePath: String, dateCompleted: Long): Int

    @Query("UPDATE downloads SET status = :status WHERE trackId = :trackId")
    suspend fun updateStatus(trackId: String, status: String): Int
}

@Dao
interface FavoriteDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavorite(favorite: FavoriteEntity): Long

    @Delete
    suspend fun removeFavorite(favorite: FavoriteEntity): Int

    @Query("DELETE FROM favorites WHERE trackId = :trackId")
    suspend fun removeFavoriteByTrackId(trackId: String): Int

    @Query("SELECT CASE WHEN EXISTS(SELECT 1 FROM favorites WHERE trackId = :trackId) THEN 1 ELSE 0 END")
    suspend fun isFavorite(trackId: String): Int

    @Query("SELECT CASE WHEN EXISTS(SELECT 1 FROM favorites WHERE trackId = :trackId) THEN 1 ELSE 0 END")
    fun isFavoriteFlow(trackId: String): Flow<Int>

    @Query("SELECT * FROM favorites ORDER BY dateAdded DESC")
    fun getAllFavorites(): Flow<List<FavoriteEntity>>

    @Query("SELECT t.* FROM favorites f INNER JOIN tracks t ON f.trackId = t.id ORDER BY f.dateAdded DESC")
    fun getFavoriteTracks(): Flow<List<TrackEntity>>
}

@Dao
interface PlaylistDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity): Int

    @Delete
    suspend fun deletePlaylist(playlist: PlaylistEntity): Int

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistById(playlistId: Long): Int

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    suspend fun getPlaylistById(playlistId: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun getPlaylistByIdFlow(playlistId: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists ORDER BY dateModified DESC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE name LIKE :query ORDER BY dateModified DESC")
    fun searchPlaylists(query: String): Flow<List<PlaylistEntity>>

    @Query("UPDATE playlists SET trackIds = :trackIds, dateModified = :dateModified WHERE id = :playlistId")
    suspend fun updatePlaylistTracks(playlistId: Long, trackIds: String, dateModified: Long): Int

    @Query("UPDATE playlists SET name = :name, description = :description, artworkUrl = :artworkUrl, dateModified = :dateModified WHERE id = :playlistId")
    suspend fun updatePlaylistInfo(playlistId: Long, name: String, description: String, artworkUrl: String, dateModified: Long): Int
}