package com.mymusicapp.data.api

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface ITunesApiService {
    @GET("search")
    suspend fun searchTracks(
        @Query("term") query: String,
        @Query("media") media: String = "music",
        @Query("entity") entity: String = "song",
        @Query("limit") limit: Int = 50,
        @Query("attribute") attribute: String = "songTerm"
    ): Response<ITunesSearchResponse>

    @GET("lookup")
    suspend fun lookupTrack(
        @Query("id") id: String,
        @Query("entity") entity: String = "song"
    ): Response<ITunesSearchResponse>
}

interface PipedApiService {
    @GET("search")
    suspend fun search(
        @Query("q") query: String,
        @Query("filter") filter: String = "music",
        @Query("page") page: Int = 1
    ): Response<PipedSearchResponse>

    @GET("streams/{videoId}")
    suspend fun getStreams(
        @Path("videoId") videoId: String,
        @Query("fields") fields: String = "audioStreams,adaptiveFormats"
    ): Response<PipedStreamResponse>

    @GET("nextpage")
    suspend fun getNextPage(
        @Query("nextpage") nextpage: String
    ): Response<PipedSearchResponse>
}

interface InvidiousApiService {
    @GET("api/v1/search")
    suspend fun search(
        @Query("q") query: String,
        @Query("type") type: String = "video",
        @Query("page") page: Int = 1
    ): Response<InvidiousSearchResponse>

    @GET("api/v1/streams/{videoId}")
    suspend fun getStreams(
        @Path("videoId") videoId: String,
        @Query("fields") fields: String = "adaptiveFormats,formatStreams"
    ): Response<InvidiousStreamResponse>
}

interface LRCLibApiService {
    @GET("api/get")
    suspend fun getLyrics(
        @Query("track_name") trackName: String,
        @Query("artist_name") artistName: String,
        @Query("album_name") albumName: String? = null,
        @Query("duration") duration: Double? = null
    ): Response<LyricsResponse>

    @GET("api/search")
    suspend fun searchLyrics(
        @Query("track_name") trackName: String,
        @Query("artist_name") artistName: String
    ): Response<List<LyricsResponse>>
}

interface JioSaavnApiService {
    @GET("search")
    suspend fun search(
        @Query("query") query: String,
        @Query("type") type: String = "song",
        @Query("limit") limit: Int = 50
    ): Response<JioSaavnSearchResponse>

    @GET("song")
    suspend fun getSongDetails(
        @Query("id") id: String,
        @Query("lyrics") lyrics: Boolean = false
    ): Response<JioSaavnSongDetailsResponse>
}

data class JioSaavnSongDetailsResponse(
    val id: String,
    val name: String,
    val primaryArtists: String,
    val album: JioSaavnAlbum? = null,
    val duration: Int? = null,
    val image: List<JioSaavnImage>? = null,
    val downloadUrl: List<JioSaavnDownloadUrl>? = null,
    val mediaUrl: String? = null,
    val explicitContent: Int? = 0,
    val lyrics: String? = null
)