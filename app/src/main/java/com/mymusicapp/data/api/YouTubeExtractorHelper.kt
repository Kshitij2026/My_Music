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
import java.util.concurrent.ConcurrentHashMap

class OkHttpNewPipeDownloader(
    private val client: OkHttpClient = ApiModule.sharedOkHttpClient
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
    private val relatedTracksCache = ConcurrentHashMap<String, List<Track>>()
    private val audioUrlCache = ConcurrentHashMap<String, String>()
    private val videoUrlCache = ConcurrentHashMap<String, String>()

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

    fun searchYouTubeVideos(query: String, limit: Int = 8): List<Track> {
        ensureInitialized()
        return try {
            runSearch(query, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), limit)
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
            .mapNotNull { mapStreamInfoItem(it) }
    }

    private fun mapStreamInfoItem(item: StreamInfoItem, category: String? = null): Track? {
        val videoId = extractVideoId(item.url)
        if (videoId.isBlank()) return null
        val thumbnail = item.thumbnails.maxByOrNull { it.width * it.height }?.url
            ?: "https://img.youtube.com/vi/$videoId/hqdefault.jpg"
        return Track(
            id = "youtube_$videoId",
            title = item.name.orEmpty(),
            artist = item.uploaderName.orEmpty().ifBlank { "YouTube Music" },
            album = "YouTube Music",
            artworkUrl = thumbnail,
            duration = (item.duration.coerceAtLeast(0L)) * 1000L,
            source = TrackSource.YOUTUBE,
            genre = category?.takeIf { it.isNotBlank() && !it.equals("Music", ignoreCase = true) },
            streamQualityLabel = "YouTube Audio"
        )
    }

    private fun extractRelatedFromStreamInfo(streamInfo: StreamInfo, limit: Int): List<Track> {
        val category = streamInfo.category?.trim()
        return streamInfo.relatedItems
            .orEmpty()
            .filterIsInstance<StreamInfoItem>()
            .filter { !it.isShortFormContent && it.duration in 60L..720L }
            .mapNotNull { mapStreamInfoItem(it, category) }
            .take(limit)
    }

    fun getRelatedTracks(videoIdOrUrl: String, limit: Int = 12): List<Track> {
        ensureInitialized()
        val videoId = if (videoIdOrUrl.startsWith("http")) extractVideoId(videoIdOrUrl) else videoIdOrUrl
        if (videoId.isBlank()) return emptyList()

        relatedTracksCache[videoId]?.let { cached ->
            if (cached.isNotEmpty()) return cached.take(limit)
        }

        val url = if (videoIdOrUrl.startsWith("http")) {
            videoIdOrUrl
        } else {
            "https://www.youtube.com/watch?v=$videoId"
        }
        return try {
            val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, url)
            val related = extractRelatedFromStreamInfo(streamInfo, 15)
            if (related.isNotEmpty()) {
                relatedTracksCache[videoId] = related
            }
            related.take(limit)
        } catch (_: Exception) {
            emptyList()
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

    fun invalidateCachedUrls(videoId: String) {
        if (videoId.isBlank()) return
        audioUrlCache.remove(videoId)
        videoUrlCache.remove(videoId)
    }

    fun extractYouTubeAudioUrl(videoIdOrUrl: String): String? {
        ensureInitialized()
        val videoId = if (videoIdOrUrl.startsWith("http")) extractVideoId(videoIdOrUrl) else videoIdOrUrl
        if (videoId.isNotBlank()) {
            audioUrlCache[videoId]?.let { return it }
        }
        val url = if (videoIdOrUrl.startsWith("http")) {
            videoIdOrUrl
        } else {
            "https://www.youtube.com/watch?v=$videoIdOrUrl"
        }
        return try {
            val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, url)
            cacheStreamAssets(videoId, streamInfo)
            extractBestAudioUrl(streamInfo)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts a muxed (video + audio) stream URL (preferring <= 720p MP4 for smooth ExoPlayer playback).
     */
    fun extractYouTubeVideoUrl(videoIdOrUrl: String): String? {
        ensureInitialized()
        val videoId = if (videoIdOrUrl.startsWith("http")) extractVideoId(videoIdOrUrl) else videoIdOrUrl
        if (videoId.isNotBlank()) {
            videoUrlCache[videoId]?.let { return it }
        }
        val url = if (videoIdOrUrl.startsWith("http")) {
            videoIdOrUrl
        } else {
            "https://www.youtube.com/watch?v=$videoIdOrUrl"
        }
        return try {
            val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, url)
            cacheStreamAssets(videoId, streamInfo)
            extractMuxedVideoUrl(streamInfo)
        } catch (_: Exception) {
            null
        }
    }

    private fun cacheStreamAssets(videoId: String, streamInfo: StreamInfo) {
        if (videoId.isBlank()) return
        val related = extractRelatedFromStreamInfo(streamInfo, 15)
        if (related.isNotEmpty()) {
            relatedTracksCache[videoId] = related
        }
        extractBestAudioUrl(streamInfo)?.let { audioUrlCache[videoId] = it }
        extractMuxedVideoUrl(streamInfo)?.let { videoUrlCache[videoId] = it }
    }

    private fun extractBestAudioUrl(streamInfo: StreamInfo): String? {
        val audioStreams = streamInfo.audioStreams
            .filter { it.isUrl && !it.content.isNullOrBlank() }
        val bestM4a = audioStreams
            .filter { it.format == MediaFormat.M4A }
            .maxByOrNull { it.averageBitrate }
        val bestAny = audioStreams.maxByOrNull { it.averageBitrate }
        return (bestM4a ?: bestAny)?.content
    }

    private fun extractMuxedVideoUrl(streamInfo: StreamInfo): String? {
        val muxed = streamInfo.videoStreams
            .orEmpty()
            .filter { it.isUrl && !it.isVideoOnly && !it.content.isNullOrBlank() }
        if (muxed.isEmpty()) return null

        val resolutionHeight: (org.schabi.newpipe.extractor.stream.VideoStream) -> Int = { vs ->
            vs.resolution.orEmpty().filter { it.isDigit() }.toIntOrNull() ?: 360
        }
        val mp4Muxed = muxed.filter { it.format == MediaFormat.MPEG_4 }
        val pool = mp4Muxed.ifEmpty { muxed }
        val capped720 = pool.filter { resolutionHeight(it) <= 720 }
        return (capped720.ifEmpty { pool }).maxByOrNull { resolutionHeight(it) }?.content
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
