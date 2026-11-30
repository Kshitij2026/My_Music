package com.mymusicapp.data.api

import com.google.gson.annotations.SerializedName
import kotlinx.serialization.Serializable

// iTunes Search API Models
@Serializable
data class ITunesSearchResponse(
    val resultCount: Int = 0,
    val results: List<ITunesTrack> = emptyList()
)

@Serializable
data class ITunesTrack(
    val trackId: Long,
    val trackName: String,
    val artistName: String,
    val collectionName: String? = null,
    val artworkUrl100: String? = null,
    val artworkUrl600: String? = null,
    val trackTimeMillis: Long? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val primaryGenreName: String? = null,
    val releaseDate: String? = null,
    val trackExplicitness: String? = null,
    val previewUrl: String? = null,
    val collectionId: Long? = null,
    val artistId: Long? = null
)

// Deezer Public API Models
@Serializable
data class DeezerSearchResponse(
    val data: List<DeezerTrack>? = null
)

@Serializable
data class DeezerTrack(
    val id: Long,
    val title: String,
    val duration: Int = 0,
    val preview: String? = null,
    @SerializedName("explicit_lyrics")
    val explicitLyrics: Boolean = false,
    val artist: DeezerArtist? = null,
    val album: DeezerAlbum? = null
)

@Serializable
data class DeezerArtist(
    val id: Long? = null,
    val name: String = ""
)

@Serializable
data class DeezerAlbum(
    val id: Long? = null,
    val title: String? = null,
    @SerializedName("cover_medium")
    val coverMedium: String? = null,
    @SerializedName("cover_big")
    val coverBig: String? = null,
    @SerializedName("cover_xl")
    val coverXl: String? = null
)

// Piped API Models
@Serializable
data class PipedSearchResponse(
    val items: List<PipedVideo> = emptyList(),
    val nextpage: String? = null
)

@Serializable
data class PipedVideo(
    val url: String = "",
    val title: String = "",
    val uploaderName: String? = null,
    val channelName: String? = null,
    val channelUrl: String? = null,
    val duration: Long = 0,
    val thumbnail: String? = null,
    val views: Long? = null,
    val uploadedDate: String? = null,
    val uploaderUrl: String? = null,
    val shortDescription: String? = null,
    val isShort: Boolean? = false
)

@Serializable
data class PipedStreamResponse(
    val audioStreams: List<PipedAudioStream>? = null,
    val videoStreams: List<PipedVideoStream>? = null,
    val adaptiveFormats: List<PipedAdaptiveFormat>? = null
)

@Serializable
data class PipedAudioStream(
    val url: String? = null,
    val mimeType: String? = null,
    val bitrate: Int = 0,
    val quality: String? = null,
    val codec: String? = null,
    val audioOnly: Boolean? = true
)

@Serializable
data class PipedVideoStream(
    val url: String? = null,
    val mimeType: String? = null,
    val quality: String? = null,
    val bitrate: Int = 0,
    val codec: String? = null,
    val fps: Int? = null,
    val width: Int? = null,
    val height: Int? = null
)

@Serializable
data class PipedAdaptiveFormat(
    val url: String? = null,
    val mimeType: String? = null,
    val bitrate: Int = 0,
    val quality: String? = null,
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
data class InvidiousVideo(
    val videoId: String = "",
    val title: String = "",
    val author: String? = null,
    val authorId: String? = null,
    val authorUrl: String? = null,
    val lengthSeconds: Int = 0,
    val viewCount: Long? = null,
    val published: Long? = null,
    val publishedText: String? = null,
    val description: String? = null,
    val videoThumbnails: List<InvidiousThumbnail>? = null,
    val thumbnails: List<InvidiousThumbnail>? = null,
    val liveNow: Boolean? = false
)

@Serializable
data class InvidiousThumbnail(
    val url: String = "",
    val width: Int = 0,
    val height: Int = 0
)

@Serializable
data class InvidiousStreamResponse(
    val adaptiveFormats: List<InvidiousAdaptiveFormat>? = null,
    val formatStreams: List<InvidiousFormatStream>? = null
)

@Serializable
data class InvidiousAdaptiveFormat(
    val url: String? = null,
    val type: String? = null,
    val mimeType: String? = null,
    val bitrate: String? = null,
    val quality: String? = null
)

@Serializable
data class InvidiousFormatStream(
    val url: String? = null,
    val type: String? = null,
    val mimeType: String? = null,
    val quality: String? = null,
    val bitrate: String? = null
)

// LRCLib Lyrics API Models
@Serializable
data class LyricsResponse(
    val id: Long? = null,
    val trackName: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean? = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null
)

// JioSaavn API Models
@Serializable
data class JioSaavnSearchResponse(
    val success: Boolean? = null,
    val data: JioSaavnSongs? = null,
    val results: JioSaavnResults? = null
)

@Serializable
data class JioSaavnResults(
    val songs: JioSaavnSongs? = null
)

@Serializable
data class JioSaavnSongs(
    val results: List<JioSaavnSong>? = null,
    val data: List<JioSaavnSong>? = null
)

@Serializable
data class JioSaavnSong(
    val id: String = "",
    val name: String? = null,
    val title: String? = null,
    val primaryArtists: String? = null,
    val artists: JioSaavnArtists? = null,
    val album: JioSaavnAlbum? = null,
    val duration: Int? = null,
    val image: List<JioSaavnImage>? = null,
    val downloadUrl: List<JioSaavnDownloadUrl>? = null,
    val mediaUrl: String? = null,
    val explicitContent: Int? = 0
)

@Serializable
data class JioSaavnArtists(
    val primary: List<JioSaavnArtistItem>? = null
)

@Serializable
data class JioSaavnArtistItem(
    val id: String? = null,
    val name: String? = null
)

@Serializable
data class JioSaavnAlbum(
    val id: String? = null,
    val name: String? = null,
    val url: String? = null
)

@Serializable
data class JioSaavnImage(
    val quality: String? = null,
    val url: String? = null,
    val link: String? = null
)

@Serializable
data class JioSaavnDownloadUrl(
    val quality: String? = null,
    val url: String? = null,
    val link: String? = null
)
