package com.mymusicapp.data.api

import kotlinx.serialization.Serializable

// iTunes Search API Models
@Serializable
data class ITunesSearchResponse(
    val resultCount: Int,
    val results: List<ITunesTrack>
)

@Serializable
data class ITunesTrack(
    val trackId: Long,
    val trackName: String,
    val artistName: String,
    val collectionName: String,
    val artworkUrl100: String,
    val artworkUrl600: String? = null,
    val trackTimeMillis: Long,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val primaryGenreName: String? = null,
    val releaseDate: String? = null,
    val trackExplicitness: String? = null,
    val previewUrl: String? = null,
    val collectionId: Long? = null,
    val artistId: Long? = null
)

// Piped API Models
@Serializable
data class PipedSearchResponse(
    val items: List<PipedVideo>,
    val nextpage: String? = null
)

@Serializable
data class PipedVideo(
    val url: String,
    val title: String,
    val channelName: String,
    val channelUrl: String,
    val duration: Int,
    val thumbnail: List<PipedThumbnail>? = null,
    val viewCount: Long? = null,
    val uploaded: String? = null,
    val uploader: String? = null,
    val uploaderUrl: String? = null,
    val description: String? = null,
    val live: Boolean? = false
)

@Serializable
data class PipedThumbnail(
    val url: String,
    val width: Int,
    val height: Int
)

@Serializable
data class PipedStreamResponse(
    val audioStreams: List<PipedAudioStream>? = null,
    val videoStreams: List<PipedVideoStream>? = null,
    val adaptiveFormats: List<PipedAdaptiveFormat>? = null
)

@Serializable
data class PipedAudioStream(
    val url: String,
    val mimeType: String,
    val bitrate: Int,
    val quality: String,
    val codec: String? = null
)

@Serializable
data class PipedVideoStream(
    val url: String,
    val mimeType: String,
    val quality: String,
    val bitrate: Int,
    val codec: String? = null,
    val fps: Int? = null,
    val width: Int? = null,
    val height: Int? = null
)

@Serializable
data class PipedAdaptiveFormat(
    val url: String,
    val mimeType: String,
    val bitrate: Int,
    val quality: String,
    val codec: String? = null,
    val initRange: PipedInitRange? = null,
    val indexRange: PipedIndexRange? = null
)

@Serializable
data class PipedInitRange(val start: String, val end: String)
@Serializable
data class PipedIndexRange(val start: String, val end: String)

// Invidious API Models
@Serializable
data class InvidiousSearchResponse(
    val results: List<InvidiousVideo>
)

@Serializable
data class InvidiousVideo(
    val videoId: String,
    val title: String,
    val author: String,
    val authorId: String,
    val authorUrl: String,
    val lengthSeconds: Int,
    val viewCount: Long? = null,
    val published: Int? = null,
    val publishedText: String? = null,
    val description: String? = null,
    val thumbnails: List<InvidiousThumbnail>? = null,
    val isLive: Boolean? = false
)

@Serializable
data class InvidiousThumbnail(
    val url: String,
    val width: Int,
    val height: Int
)

@Serializable
data class InvidiousStreamResponse(
    val adaptiveFormats: List<InvidiousAdaptiveFormat>? = null,
    val formatStreams: List<InvidiousFormatStream>? = null
)

@Serializable
data class InvidiousAdaptiveFormat(
    val url: String,
    val mimeType: String,
    val bitrate: Int,
    val quality: String,
    val codec: String? = null,
    val initRange: InvidiousInitRange? = null,
    val indexRange: InvidiousIndexRange? = null
)

@Serializable
data class InvidiousFormatStream(
    val url: String,
    val mimeType: String,
    val quality: String,
    val bitrate: Int? = null
)

@Serializable
data class InvidiousInitRange(val start: String, val end: String)
@Serializable
data class InvidiousIndexRange(val start: String, val end: String)

// LRCLib Lyrics API Models
@Serializable
data class LyricsResponse(
    val id: String,
    val trackName: String,
    val artistName: String,
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean? = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null
)

// JioSaavn API Models (simplified)
@Serializable
data class JioSaavnSearchResponse(
    val results: JioSaavnResults? = null
)

@Serializable
data class JioSaavnResults(
    val songs: JioSaavnSongs? = null
)

@Serializable
data class JioSaavnSongs(
    val data: List<JioSaavnSong>? = null
)

@Serializable
data class JioSaavnSong(
    val id: String,
    val name: String,
    val primaryArtists: String,
    val album: JioSaavnAlbum? = null,
    val duration: Int? = null,
    val image: List<JioSaavnImage>? = null,
    val downloadUrl: List<JioSaavnDownloadUrl>? = null,
    val mediaUrl: String? = null,
    val explicitContent: Int? = 0
)

@Serializable
data class JioSaavnAlbum(
    val id: String,
    val name: String,
    val url: String? = null
)

@Serializable
data class JioSaavnImage(
    val quality: String,
    val url: String
)

@Serializable
data class JioSaavnDownloadUrl(
    val quality: String,
    val url: String
)