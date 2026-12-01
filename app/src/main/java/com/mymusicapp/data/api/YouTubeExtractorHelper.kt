package com.mymusicapp.data.api

import com.mymusicapp.data.model.Track
import com.mymusicapp.data.model.TrackSource
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.util.concurrent.TimeUnit

class OkHttpNewPipeDownloader(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) : Downloader() {

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val httpMethod = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val requestBuilder = okhttp3.Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            )

        for ((headerName, headerValues) in headers) {
            if (headerValues.size > 1) {
                requestBuilder.removeHeader(headerName)
                for (value in headerValues) {
                    requestBuilder.addHeader(headerName, value)
                }
            } else if (headerValues.size == 1) {
                requestBuilder.header(headerName, headerValues[0])
            }
        }

        val body = dataToSend?.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
        when (httpMethod.uppercase()) {
            "GET" -> requestBuilder.get()
            "HEAD" -> requestBuilder.head()
            "POST" -> requestBuilder.post(body ?: ByteArray(0).toRequestBody(null))
            else -> requestBuilder.method(httpMethod, body)
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            if (response.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", url)
            }
            val responseBody = response.body?.string().orEmpty()
            val latestUrl = response.request.url.toString()
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                responseBody,
                latestUrl
            )
        }
    }
}

object YouTubeExtractorHelper {

    @Volatile
    private var initialized = false

    fun ensureInitialized() {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    NewPipe.init(OkHttpNewPipeDownloader(), Localization.DEFAULT)
                    initialized = true
                }
            }
        }
    }

    fun searchYouTubeMusic(query: String, limit: Int = 20): List<Track> {
        ensureInitialized()
        return try {
            val musicTracks = runSearch(query, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS), limit)
            if (musicTracks.isNotEmpty()) {
                musicTracks
            } else {
                runSearch(query, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), limit)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun runSearch(query: String, filters: List<String>, limit: Int): List<Track> {
        val extractor = ServiceList.YouTube.getSearchExtractor(query, filters, "")
        val searchInfo = SearchInfo.getInfo(extractor)
        return searchInfo.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .filter { !it.isShortFormContent && it.duration > 35 }
            .take(limit)
            .mapNotNull { item ->
                val videoId = extractVideoId(item.url)
                if (videoId.isBlank()) return@mapNotNull null
                val thumbnail = item.thumbnails.maxByOrNull { it.width * it.height }?.url
                    ?: "https://img.youtube.com/vi/$videoId/hqdefault.jpg"
                Track(
                    id = "youtube_$videoId",
                    title = item.name.orEmpty(),
                    artist = item.uploaderName.orEmpty().ifBlank { "YouTube Music" },
                    album = "YouTube Music",
                    artworkUrl = thumbnail,
                    duration = (item.duration.coerceAtLeast(0L)) * 1000L,
                    source = TrackSource.YOUTUBE,
                    streamQualityLabel = "YouTube Audio"
                )
            }
    }

    fun searchSoundCloud(query: String, limit: Int = 10): List<Track> {
        ensureInitialized()
        return try {
            val extractor = ServiceList.SoundCloud.getSearchExtractor(query)
            val searchInfo = SearchInfo.getInfo(extractor)
            searchInfo.relatedItems
                .filterIsInstance<StreamInfoItem>()
                .filter { it.duration > 35 }
                .take(limit)
                .map { item ->
                    val thumbnail = item.thumbnails.maxByOrNull { it.width * it.height }?.url.orEmpty()
                    Track(
                        id = "soundcloud_${item.url.hashCode().toUInt()}",
                        title = item.name.orEmpty(),
                        artist = item.uploaderName.orEmpty().ifBlank { "SoundCloud" },
                        album = "SoundCloud",
                        artworkUrl = thumbnail,
                        duration = (item.duration.coerceAtLeast(0L)) * 1000L,
                        streamUrl = null,
                        downloadUrl = item.url,
                        source = TrackSource.SOUNDCLOUD,
                        streamQualityLabel = "SoundCloud"
                    )
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun extractYouTubeAudioUrl(videoIdOrUrl: String): String? {
        ensureInitialized()
        val url = if (videoIdOrUrl.startsWith("http")) {
            videoIdOrUrl
        } else {
            "https://www.youtube.com/watch?v=$videoIdOrUrl"
        }
        return try {
            val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, url)
            val audioStreams = streamInfo.audioStreams
                .filter { it.isUrl && !it.content.isNullOrBlank() }

            // Prefer M4A/AAC for best ExoPlayer compatibility, then Opus/WebM, highest bitrate
            val bestM4a = audioStreams
                .filter { it.format == MediaFormat.M4A }
                .maxByOrNull { it.averageBitrate }
            val bestAny = audioStreams.maxByOrNull { it.averageBitrate }
            (bestM4a ?: bestAny)?.content
        } catch (_: Exception) {
            null
        }
    }

    fun extractSoundCloudAudioUrl(trackUrl: String): String? {
        ensureInitialized()
        return try {
            val streamInfo = StreamInfo.getInfo(ServiceList.SoundCloud, trackUrl)
            streamInfo.audioStreams
                .filter { it.isUrl && !it.content.isNullOrBlank() }
                .maxByOrNull { it.averageBitrate }
                ?.content
        } catch (_: Exception) {
            null
        }
    }

    fun extractVideoId(url: String): String {
        if (url.contains("v=")) {
            return url.substringAfter("v=").substringBefore("&")
        }
        if (url.contains("youtu.be/")) {
            return url.substringAfter("youtu.be/").substringBefore("?")
        }
        return url.substringAfterLast("/").substringBefore("?")
    }
}
