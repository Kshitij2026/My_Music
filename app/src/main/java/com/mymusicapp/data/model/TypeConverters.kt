package com.mymusicapp.data.model

import androidx.room.TypeConverter

class TypeConverters {
    @TypeConverter
    fun fromTrackSource(source: TrackSource): String = source.name

    @TypeConverter
    fun toTrackSource(source: String): TrackSource = TrackSource.valueOf(source)

    @TypeConverter
    fun fromDownloadStatus(status: DownloadStatus): String = status.name

    @TypeConverter
    fun toDownloadStatus(status: String): DownloadStatus = DownloadStatus.valueOf(status)
}