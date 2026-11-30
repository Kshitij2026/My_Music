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
        @Query("limit") limit: Int = 50
    ): Response<ITunesSearchResponse>

    @GET("lookup")
    suspend fun lookupTrack(
        @Query("id") id: String,
        @Query("entity") entity: String = "song"
    ): Response<ITunesSearchResponse>
}

interface DeezerApiService {
    @GET("search")
    suspend fun searchTracks(
        @Query("q") query: String,
        @Query("limit") limit: Int = 30
    ): Response<DeezerSearchResponse>

    @GET("chart/0/tracks")
    suspend fun getChartTracks(
        @Query("limit") limit: Int = 25
    ): Response<DeezerSearchResponse>
}

interface PipedApiService {
    @GET("search")
    suspend fun search(
        @Query("q") query: String,
        @Query("filter") filter: String = "music_songs"
    ): Response<PipedSearchResponse>

    @GET("streams/{videoId}")
    suspend fun getStreams(
        @Path("videoId") videoId: String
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
    ): Response<List<InvidiousVideo>>

    @GET("api/v1/videos/{videoId}")
    suspend fun getStreams(
        @Path("videoId") videoId: String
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
    @GET("search/songs")
    suspend fun search(
        @Query("query") query: String,
        @Query("limit") limit: Int = 30
    ): Response<JioSaavnSearchResponse>

    @GET("songs/{id}")
    suspend fun getSongDetails(
        @Path("id") id: String
    ): Response<JioSaavnSearchResponse>
}
