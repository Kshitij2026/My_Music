package com.mymusicapp.data.api

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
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
import java.util.concurrent.TimeUnit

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

data class YouTubeVideoStreamResult(
    val videoUrl: String,
    val pairedAudioUrl: String?,
    val userAgent: String
)

data class YouTubeAudioStreamResult(
    val audioUrl: String,
    val userAgent: String
)

object YouTubeExtractorHelper {

    const val ANDROID_PLAYER_UA = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"
    const val IOS_PLAYER_UA = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_1 like Mac OS X)"
    private const val WEB_REMIX_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private const val YTM_SEARCH_PARAMS_SONGS = "EgWKAQIIAWoMEAMQBBAJEAoQBRAV"
    private const val YTM_SEARCH_PARAMS_VIDEOS = "EgWKAQIQAWoMEAMQBBAJEAoQBRAV"

    @Volatile
    private var initialized = false
    private val relatedTracksCache = ConcurrentHashMap<String, List<Track>>()
    private val audioUrlCache = ConcurrentHashMap<String, YouTubeAudioStreamResult>()
    private val videoUrlCache = ConcurrentHashMap<String, YouTubeVideoStreamResult>()

    private val innerTubeClient: OkHttpClient by lazy {
        ApiModule.sharedOkHttpClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .build()
    }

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
        val ytmSongs = searchYtmInnerTube(query, YTM_SEARCH_PARAMS_SONGS, limit)
            .ifEmpty { searchYtmInnerTube(query, null, limit) }
        if (ytmSongs.isNotEmpty()) return ytmSongs

        ensureInitialized()
        return try {
            val musicTracks = runSearch(query, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS), limit)
            if (musicTracks.isNotEmpty()) musicTracks
            else runSearch(query, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun searchYouTubeVideos(query: String, limit: Int = 8): List<Track> {
        val ytmVideos = searchYtmInnerTube(query, YTM_SEARCH_PARAMS_VIDEOS, limit)
            .ifEmpty { searchYtmInnerTube(query, null, limit) }
        if (ytmVideos.isNotEmpty()) return ytmVideos

        ensureInitialized()
        return try {
            runSearch(query, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun searchYtmInnerTube(query: String, params: String?, limit: Int): List<Track> {
        return try {
            val paramsField = params?.let { ",\"params\":\"$it\"" }.orEmpty()
            val payload = """{"context":{"client":{"clientName":"WEB_REMIX","clientVersion":"1.20250312.01.00","hl":"en","gl":"IN"}},"query":${jsonEscape(query)}$paramsField}"""
            val json = postJson(
                url = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
                jsonBody = payload,
                origin = "https://music.youtube.com",
                userAgent = WEB_REMIX_UA
            ) ?: return emptyList()

            val root = JsonParser.parseString(json).asJsonObject
            val tabs = root.getAsJsonObject("contents")
                ?.getAsJsonObject("tabbedSearchResultsRenderer")
                ?.getAsJsonArray("tabs")
                ?: return emptyList()

            val tracks = mutableListOf<Track>()
            for (tab in tabs) {
                val sections = tab.asJsonObject
                    .getAsJsonObject("tabRenderer")
                    ?.getAsJsonObject("content")
                    ?.getAsJsonObject("sectionListRenderer")
                    ?.getAsJsonArray("contents") ?: continue
                for (section in sections) {
                    val shelf = section.asJsonObject.getAsJsonObject("musicShelfRenderer") ?: continue
                    val items = shelf.getAsJsonArray("contents") ?: continue
                    for (item in items) {
                        val renderer = item.asJsonObject.getAsJsonObject("musicResponsiveListItemRenderer") ?: continue
                        parseYtmSearchItem(renderer)?.let(tracks::add)
                        if (tracks.size >= limit) return tracks
                    }
                }
            }
            tracks
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseYtmSearchItem(renderer: JsonObject): Track? {
        val videoId = renderer.getAsJsonObject("playlistItemData")?.get("videoId")?.asString
            ?.takeIf { it.isNotBlank() } ?: return null
        val cols = renderer.getAsJsonArray("flexColumns") ?: return null
        if (cols.size() == 0) return null

        val title = readRunsText(
            cols.get(0).asJsonObject
                .getAsJsonObject("musicResponsiveListItemFlexColumnRenderer")
                ?.getAsJsonObject("text")
        ).ifBlank { return null }

        var artist = ""
        var album = "YouTube Music"
        var durationMs = 0L

        if (cols.size() > 1) {
            val subtitleText = readRunsText(
                cols.get(1).asJsonObject
                    .getAsJsonObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.getAsJsonObject("text")
            )
            val parts = subtitleText.split("•").map { it.trim() }.filter { it.isNotBlank() }
                .dropWhile { it.equals("Song", true) || it.equals("Video", true) }
            if (parts.isNotEmpty()) {
                artist = parts[0]
            }
            val last = parts.lastOrNull().orEmpty()
            val parsedDur = parseDurationTextMs(last)
            if (parsedDur > 0L) {
                durationMs = parsedDur
                if (parts.size >= 3) album = parts[1]
            } else if (parts.size >= 2) {
                album = parts[1]
            }
        }

        if (durationMs in 1L..35_000L) return null

        val rawThumb = renderer.getAsJsonObject("thumbnail")
            ?.getAsJsonObject("musicThumbnailRenderer")
            ?.getAsJsonObject("thumbnail")
            ?.getAsJsonArray("thumbnails")
            ?.let { pickBestThumbnail(it) }
        val artwork = upgradeYtmThumb(rawThumb) ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        return Track(
            id = "youtube_$videoId",
            title = title,
            artist = artist.ifBlank { "YouTube Music" },
            album = album,
            artworkUrl = artwork,
            duration = durationMs,
            source = TrackSource.YOUTUBE,
            streamQualityLabel = "YouTube Audio"
        )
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

    fun getRelatedTracks(videoIdOrUrl: String, limit: Int = 15): List<Track> {
        val videoId = if (videoIdOrUrl.startsWith("http")) extractVideoId(videoIdOrUrl) else videoIdOrUrl
        if (videoId.isBlank()) return emptyList()

        relatedTracksCache[videoId]?.let { cached ->
            if (cached.isNotEmpty()) return cached.take(limit)
        }

        // Primary: YouTube Music Watch-Next Radio (RDAMVM<videoId>) returns 25-50 real song recommendations
        val ytmRelated = fetchYtmNextRecommendations(videoId, limit)
        if (ytmRelated.isNotEmpty()) {
            relatedTracksCache[videoId] = ytmRelated
            return ytmRelated.take(limit)
        }

        // Fallback: NewPipe StreamInfo.relatedItems
        ensureInitialized()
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

    private fun fetchYtmNextRecommendations(videoId: String, limit: Int): List<Track> {
        return try {
            val payload = """{"context":{"client":{"clientName":"WEB_REMIX","clientVersion":"1.20250312.01.00","hl":"en","gl":"IN"}},"videoId":${jsonEscape(videoId)},"playlistId":${jsonEscape("RDAMVM$videoId")},"enablePersistentPlaylistPanel":true,"isAudioOnly":true}"""
            val json = postJson(
                url = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false",
                jsonBody = payload,
                origin = "https://music.youtube.com",
                userAgent = WEB_REMIX_UA
            ) ?: return emptyList()

            val root = JsonParser.parseString(json).asJsonObject
            val tabs = root.getAsJsonObject("contents")
                ?.getAsJsonObject("singleColumnMusicWatchNextResultsRenderer")
                ?.getAsJsonObject("tabbedRenderer")
                ?.getAsJsonObject("watchNextTabbedResultsRenderer")
                ?.getAsJsonArray("tabs") ?: return emptyList()

            if (tabs.size() == 0) return emptyList()
            val contents = tabs.get(0).asJsonObject
                .getAsJsonObject("tabRenderer")
                ?.getAsJsonObject("content")
                ?.getAsJsonObject("musicQueueRenderer")
                ?.getAsJsonObject("content")
                ?.getAsJsonObject("playlistPanelRenderer")
                ?.getAsJsonArray("contents") ?: return emptyList()

            val tracks = mutableListOf<Track>()
            for (el in contents) {
                val panel = el.asJsonObject.getAsJsonObject("playlistPanelVideoRenderer") ?: continue
                val id = panel.get("videoId")?.asString?.takeIf { it.isNotBlank() && it != videoId } ?: continue
                val title = readRunsText(panel.getAsJsonObject("title")).takeIf { it.isNotBlank() } ?: continue
                val artist = panel.getAsJsonObject("longBylineText")
                    ?.getAsJsonArray("runs")
                    ?.firstOrNull()
                    ?.asJsonObject
                    ?.get("text")?.asString
                    .orEmpty()
                val durationMs = parseDurationTextMs(
                    panel.getAsJsonObject("lengthText")?.get("simpleText")?.asString.orEmpty()
                )
                val rawThumb = panel.getAsJsonObject("thumbnail")
                    ?.getAsJsonArray("thumbnails")
                    ?.let { pickBestThumbnail(it) }
                val artwork = upgradeYtmThumb(rawThumb) ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"

                tracks.add(
                    Track(
                        id = "youtube_$id",
                        title = title,
                        artist = artist.ifBlank { "YouTube Music" },
                        album = "YouTube Music",
                        artworkUrl = artwork,
                        duration = durationMs,
                        source = TrackSource.YOUTUBE,
                        streamQualityLabel = "YouTube Audio"
                    )
                )
                if (tracks.size >= limit) break
            }
            tracks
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

    fun extractYouTubeAudioResult(videoIdOrUrl: String): YouTubeAudioStreamResult? {
        val videoId = if (videoIdOrUrl.startsWith("http")) extractVideoId(videoIdOrUrl) else videoIdOrUrl
        if (videoId.isNotBlank()) {
            audioUrlCache[videoId]?.let { return it }
        }

        // 1. Primary: Direct Android InnerTube client (verified HTTP 206, zero JS signature deciphering)
        if (videoId.isNotBlank()) {
            val androidRes = extractViaInnerTubePlayer(
                videoId = videoId,
                clientName = "ANDROID",
                clientVersion = "20.10.38",
                extraClientFields = ",\"androidSdkVersion\":34",
                userAgent = ANDROID_PLAYER_UA
            )
            if (androidRes != null) return androidRes

            // 2. Secondary: Direct iOS InnerTube client
            val iosRes = extractViaInnerTubePlayer(
                videoId = videoId,
                clientName = "IOS",
                clientVersion = "20.10.4",
                extraClientFields = ",\"deviceMake\":\"Apple\",\"deviceModel\":\"iPhone16,2\"",
                userAgent = IOS_PLAYER_UA
            )
            if (iosRes != null) return iosRes
        }

        // 3. Tertiary: NewPipeExtractor v0.27.1 fallback
        ensureInitialized()
        val url = if (videoIdOrUrl.startsWith("http")) {
            videoIdOrUrl
        } else {
            "https://www.youtube.com/watch?v=$videoIdOrUrl"
        }
        return try {
            val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, url)
            cacheStreamAssets(videoId, streamInfo)
            extractBestAudioUrl(streamInfo)?.let {
                YouTubeAudioStreamResult(audioUrl = it, userAgent = WEB_REMIX_UA)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun extractYouTubeAudioUrl(videoIdOrUrl: String): String? {
        return extractYouTubeAudioResult(videoIdOrUrl)?.audioUrl
    }

    /**
     * Extracts either a muxed MP4 stream or a paired 720p/480p H.264 adaptive video + M4A audio
     * for smooth ExoPlayer playback inside Music Video Mode.
     */
    fun extractYouTubeVideoResult(videoIdOrUrl: String): YouTubeVideoStreamResult? {
        val videoId = if (videoIdOrUrl.startsWith("http")) extractVideoId(videoIdOrUrl) else videoIdOrUrl
        if (videoId.isNotBlank()) {
            videoUrlCache[videoId]?.let { return it }
        }

        // 1. Direct Android InnerTube client populates videoUrlCache (including 720p H.264 + paired M4A audio)
        if (videoId.isNotBlank()) {
            extractViaInnerTubePlayer(
                videoId = videoId,
                clientName = "ANDROID",
                clientVersion = "20.10.38",
                extraClientFields = ",\"androidSdkVersion\":34",
                userAgent = ANDROID_PLAYER_UA
            )
            videoUrlCache[videoId]?.let { return it }

            extractViaInnerTubePlayer(
                videoId = videoId,
                clientName = "IOS",
                clientVersion = "20.10.4",
                extraClientFields = ",\"deviceMake\":\"Apple\",\"deviceModel\":\"iPhone16,2\"",
                userAgent = IOS_PLAYER_UA
            )
            videoUrlCache[videoId]?.let { return it }
        }

        // 2. Fallback: NewPipeExtractor
        ensureInitialized()
        val url = if (videoIdOrUrl.startsWith("http")) {
            videoIdOrUrl
        } else {
            "https://www.youtube.com/watch?v=$videoIdOrUrl"
        }
        return try {
            val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, url)
            cacheStreamAssets(videoId, streamInfo)
            videoUrlCache[videoId]
        } catch (_: Exception) {
            null
        }
    }

    fun extractYouTubeVideoUrl(videoIdOrUrl: String): String? {
        return extractYouTubeVideoResult(videoIdOrUrl)?.videoUrl
    }

    private fun extractViaInnerTubePlayer(
        videoId: String,
        clientName: String,
        clientVersion: String,
        extraClientFields: String,
        userAgent: String
    ): YouTubeAudioStreamResult? {
        return try {
            val payload = """{"videoId":${jsonEscape(videoId)},"context":{"client":{"clientName":${jsonEscape(clientName)},"clientVersion":${jsonEscape(clientVersion)}$extraClientFields,"hl":"en","gl":"IN"}}}"""
            val json = postJson(
                url = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                jsonBody = payload,
                origin = "https://www.youtube.com",
                userAgent = userAgent
            ) ?: return null

            val root = JsonParser.parseString(json).asJsonObject
            val status = root.getAsJsonObject("playabilityStatus")?.get("status")?.asString
            if (status != "OK") return null

            val streamingData = root.getAsJsonObject("streamingData") ?: return null
            val adaptive = streamingData.getAsJsonArray("adaptiveFormats") ?: JsonArray()
            val formats = streamingData.getAsJsonArray("formats") ?: JsonArray()

            // Pick best direct audio URL (preferring M4A AAC for ExoPlayer hardware decode)
            val audioCandidates = adaptive.mapNotNull { el ->
                val obj = el.asJsonObject
                val mime = obj.get("mimeType")?.asString.orEmpty()
                val directUrl = obj.get("url")?.asString?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                if (!mime.startsWith("audio/")) return@mapNotNull null
                val bitrate = obj.get("bitrate")?.asInt ?: 0
                Triple(directUrl, mime.startsWith("audio/mp4"), bitrate)
            }
            val bestAudio = audioCandidates
                .filter { it.second }
                .maxByOrNull { it.third }
                ?: audioCandidates.maxByOrNull { it.third }

            // Pick best video stream: muxed MP4 if present, otherwise <= 720p H.264 video paired with audio
            val muxedVideoUrl = formats.mapNotNull { el ->
                val obj = el.asJsonObject
                val mime = obj.get("mimeType")?.asString.orEmpty()
                val directUrl = obj.get("url")?.asString?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                if (!mime.startsWith("video/")) return@mapNotNull null
                val h = obj.get("height")?.asInt ?: 360
                directUrl to h
            }.filter { it.second <= 720 }.maxByOrNull { it.second }?.first

            if (muxedVideoUrl != null) {
                videoUrlCache[videoId] = YouTubeVideoStreamResult(
                    videoUrl = muxedVideoUrl,
                    pairedAudioUrl = null,
                    userAgent = userAgent
                )
            } else if (bestAudio != null) {
                val adaptiveVideos = adaptive.mapNotNull { el ->
                    val obj = el.asJsonObject
                    val mime = obj.get("mimeType")?.asString.orEmpty()
                    val directUrl = obj.get("url")?.asString?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    if (!mime.startsWith("video/mp4")) return@mapNotNull null
                    val isAvc = mime.contains("avc1", ignoreCase = true)
                    val h = obj.get("height")?.asInt ?: 360
                    Triple(directUrl, isAvc, h)
                }.filter { it.third <= 720 }

                val bestVideoUrl = adaptiveVideos
                    .filter { it.second }
                    .maxByOrNull { it.third }?.first
                    ?: adaptiveVideos.maxByOrNull { it.third }?.first

                if (bestVideoUrl != null) {
                    videoUrlCache[videoId] = YouTubeVideoStreamResult(
                        videoUrl = bestVideoUrl,
                        pairedAudioUrl = bestAudio.first,
                        userAgent = userAgent
                    )
                }
            }

            bestAudio?.let {
                val res = YouTubeAudioStreamResult(audioUrl = it.first, userAgent = userAgent)
                audioUrlCache[videoId] = res
                res
            }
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
        val bestAudio = extractBestAudioUrl(streamInfo)
        if (bestAudio != null) {
            audioUrlCache[videoId] = YouTubeAudioStreamResult(audioUrl = bestAudio, userAgent = WEB_REMIX_UA)
        }
        extractMuxedVideoUrl(streamInfo)?.let { muxed ->
            videoUrlCache[videoId] = YouTubeVideoStreamResult(
                videoUrl = muxed,
                pairedAudioUrl = null,
                userAgent = WEB_REMIX_UA
            )
        }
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

    private fun postJson(url: String, jsonBody: String, origin: String, userAgent: String): String? {
        val body = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
        val req = okhttp3.Request.Builder()
            .url(url)
            .post(body)
            .header("User-Agent", userAgent)
            .header("Origin", origin)
            .header("Content-Type", "application/json; charset=utf-8")
            .build()
        return innerTubeClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) null else res.body?.string()
        }
    }

    private fun readRunsText(obj: JsonObject?): String {
        val runs = obj?.getAsJsonArray("runs") ?: return obj?.get("simpleText")?.asString.orEmpty()
        val sb = StringBuilder()
        for (r in runs) {
            sb.append(r.asJsonObject.get("text")?.asString.orEmpty())
        }
        return sb.toString().trim()
    }

    private fun pickBestThumbnail(arr: JsonArray): String? {
        var bestUrl: String? = null
        var bestArea = -1
        for (el in arr) {
            val obj = el.asJsonObject
            val w = obj.get("width")?.asInt ?: 0
            val h = obj.get("height")?.asInt ?: 0
            val u = obj.get("url")?.asString ?: continue
            if (w * h > bestArea) {
                bestArea = w * h
                bestUrl = u
            }
        }
        return bestUrl
    }

    private fun upgradeYtmThumb(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return url
            .replace(Regex("""=w\d+-h\d+[^=]*"""), "=w544-h544-l90-rj")
            .replace(Regex("""=s\d+[^=]*"""), "=s544-c-k-c0x00ffffff-no-rj")
    }

    private fun parseDurationTextMs(text: String): Long {
        val parts = text.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000L
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
            else -> 0L
        }
    }

    private fun jsonEscape(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", " ")
            .replace("\r", " ")
        return "\"$escaped\""
    }
}
