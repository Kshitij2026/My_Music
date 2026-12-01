package com.mymusicapp.data.api

import com.mymusicapp.data.Constants
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiModule {

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.NONE
    }

    val sharedOkHttpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(loggingInterceptor)
        .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    // Resilient OkHttp client for ExoPlayer media streaming (tolerates screen-off / Doze stalls)
    val streamingOkHttpClient: OkHttpClient = sharedOkHttpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private fun createRetrofit(baseUrl: String): Retrofit {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(sharedOkHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    // iTunes API
    val iTunesApi: ITunesApiService = createRetrofit(Constants.ITUNES_BASE_URL)
        .create(ITunesApiService::class.java)

    // Deezer API
    val deezerApi: DeezerApiService = createRetrofit(Constants.DEEZER_BASE_URL)
        .create(DeezerApiService::class.java)

    // LRCLib API
    val lrclibApi: LRCLibApiService = createRetrofit(Constants.LRCLIB_BASE_URL)
        .create(LRCLibApiService::class.java)

    // JioSaavn API
    val jioSaavnApi: JioSaavnApiService = createRetrofit(Constants.JIOSAAVN_BASE_URL)
        .create(JioSaavnApiService::class.java)

    // Piped API - with instance rotation
    private var pipedInstanceIndex = 0

    fun getPipedApi(): PipedApiService {
        val baseUrl = Constants.PIPED_INSTANCES[pipedInstanceIndex]
        return createRetrofit(baseUrl).create(PipedApiService::class.java)
    }

    fun rotatePipedInstance(): PipedApiService {
        pipedInstanceIndex = (pipedInstanceIndex + 1) % Constants.PIPED_INSTANCES.size
        return getPipedApi()
    }

    fun getCurrentPipedInstanceIndex(): Int = pipedInstanceIndex

    fun setPipedInstanceIndex(index: Int) {
        pipedInstanceIndex = index % Constants.PIPED_INSTANCES.size
    }

    // Invidious API - with instance rotation
    private var invidiousInstanceIndex = 0

    fun getInvidiousApi(): InvidiousApiService {
        val baseUrl = Constants.INVIDIOUS_INSTANCES[invidiousInstanceIndex]
        return createRetrofit(baseUrl).create(InvidiousApiService::class.java)
    }

    fun rotateInvidiousInstance(): InvidiousApiService {
        invidiousInstanceIndex = (invidiousInstanceIndex + 1) % Constants.INVIDIOUS_INSTANCES.size
        return getInvidiousApi()
    }

    fun getCurrentInvidiousInstanceIndex(): Int = invidiousInstanceIndex

    fun setInvidiousInstanceIndex(index: Int) {
        invidiousInstanceIndex = index % Constants.INVIDIOUS_INSTANCES.size
    }
}