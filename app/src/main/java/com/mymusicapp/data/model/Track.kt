package com.mymusicapp.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import kotlinx.serialization.Serializable
import java.io.Serializable

@Serializable
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val duration: Long,
    val streamUrl: String? = null,
    val downloadUrl: String? = null,
    val source: TrackSource = TrackSource.UNKNOWN,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val genre: String? = null,
    val releaseDate: String? = null,
    val lyrics: String? = null,
    val isExplicit: Boolean = false
) : Serializable

@Serializable
enum class TrackSource {
    ITUNES,
    PIPED,
    INVIDIOUS,
    JIOSAAVN,
    LOCAL,
    UNKNOWN
}

@Entity(tableName = "tracks")
@TypeConverters(TypeConverters::class)
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val duration: Long,
    val streamUrl: String?,
    val downloadUrl: String?,
    val source: String,
    val trackNumber: Int,
    val discNumber: Int,
    val genre: String?,
    val releaseDate: String?,
    val lyrics: String?,
    val isExplicit: Boolean,
    val isDownloaded: Boolean = false,
    val localFilePath: String? = null,
    val dateAdded: Long = System.currentTimeMillis()
) : Serializable {
    companion object {
        fun fromTrack(track: Track, isDownloaded: Boolean = false, localFilePath: String? = null): TrackEntity {
            return TrackEntity(
                id = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                artworkUrl = track.artworkUrl,
                duration = track.duration,
                streamUrl = track.streamUrl,
                downloadUrl = track.downloadUrl,
                source = track.source.name,
                trackNumber = track.trackNumber,
                discNumber = track.discNumber,
                genre = track.genre,
                releaseDate = track.releaseDate,
                lyrics = track.lyrics,
                isExplicit = track.isExplicit,
                isDownloaded = isDownloaded,
                localFilePath = localFilePath
            )
        }

        fun toTrack(entity: TrackEntity): Track {
            return Track(
                id = entity.id,
                title = entity.title,
                artist = entity.artist,
                album = entity.album,
                artworkUrl = entity.artworkUrl,
                duration = entity.duration,
                streamUrl = entity.streamUrl,
                downloadUrl = entity.downloadUrl,
                source = TrackSource.valueOf(entity.source),
                trackNumber = entity.trackNumber,
                discNumber = entity.discNumber,
                genre = entity.genre,
                releaseDate = entity.releaseDate,
                lyrics = entity.lyrics,
                isExplicit = entity.isExplicit
            )
        }
    }
}

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val artworkUrl: String = "",
    val trackIds: String = "", // Comma-separated track IDs
    val dateCreated: Long = System.currentTimeMillis(),
    val dateModified: Long = System.currentTimeMillis()
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val trackId: String,
    val dateAdded: Long = System.currentTimeMillis()
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val trackId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String,
    val downloadUrl: String,
    val localFilePath: String? = null,
    val progress: Int = 0,
    val status: String = DownloadStatus.PENDING.name,
    val totalBytes: Long = 0,
    val downloadedBytes: Long = 0,
    val dateStarted: Long = System.currentTimeMillis(),
    val dateCompleted: Long = 0
)

enum class DownloadStatus {
    PENDING,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

class TypeConverters {
    @androidx.room.TypeConverter
    fun fromTrackSource(source: TrackSource): String = source.name

    @androidx.room.TypeConverter
    fun toTrackSource(source: String): TrackSource = TrackSource.valueOf(source)

    @androidx.room.TypeConverter
    fun fromDownloadStatus(status: DownloadStatus): String = status.name

    @androidx.room.TypeConverter
    fun toDownloadStatus(status: String): DownloadStatus = DownloadStatus.valueOf(status)
}