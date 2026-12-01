package com.mymusicapp.data.api

import com.google.gson.JsonParser
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.model.TrackSource
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object SpotifyEmbedHelper {

    const val PLAYLIST_GLOBAL_TOP_50 = "37i9dQZEVXbMDoHDwVN2tF"
    const val PLAYLIST_VIRAL_50 = "37i9dQZEVXbLiRSasKsNU9"
    const val PLAYLIST_TODAYS_TOP_HITS = "37i9dQZF1DXcBWIGoYBM5M"
    const val PLAYLIST_INDIA_TOP_50 = "37i9dQZEVXbLZ52XmnySJg"

    private val NEXT_DATA_REGEX = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""")
    private val SPOTIFY_URL_REGEX = Regex("""open\.spotify\.com/(track|album|playlist)/([A-Za-z0-9]+)""")

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    fun isSpotifyUrl(input: String): Boolean = SPOTIFY_URL_REGEX.containsMatchIn(input)

    fun fetchTracksFromSpotifyUrl(urlOrQuery: String): List<Track> {
        val match = SPOTIFY_URL_REGEX.find(urlOrQuery) ?: return emptyList()
        val type = match.groupValues[1]
        val id = match.groupValues[2]
        return fetchEmbedEntity(type, id)
    }

    fun fetchPlaylist(playlistId: String): List<Track> = fetchEmbedEntity("playlist", playlistId)

    private fun fetchEmbedEntity(type: String, id: String): List<Track> {
        return try {
            val url = "https://open.spotify.com/embed/$type/$id"
            val request = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                )
                .build()

            val html = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                response.body?.string() ?: return emptyList()
            }

            parseNextDataHtml(html)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parseNextDataHtml(html: String): List<Track> {
        val match = NEXT_DATA_REGEX.find(html) ?: return emptyList()
        val jsonText = match.groupValues[1]
        return parseEmbedJson(jsonText)
    }

    fun parseEmbedJson(jsonText: String): List<Track> {
        return try {
            val root = JsonParser.parseString(jsonText).asJsonObject
            val entity = root
                .getAsJsonObject("props")
                ?.getAsJsonObject("pageProps")
                ?.getAsJsonObject("state")
                ?.getAsJsonObject("data")
                ?.getAsJsonObject("entity")
                ?: return emptyList()

            val coverImages = entity.getAsJsonObject("visualIdentity")
                ?.getAsJsonArray("image")
                ?.mapNotNull { it.asJsonObject.get("url")?.asString }
                ?: entity.getAsJsonObject("coverArt")
                    ?.getAsJsonArray("sources")
                    ?.mapNotNull { it.asJsonObject.get("url")?.asString }
                ?: emptyList()
            val collectionArt = coverImages.maxByOrNull { it.length }.orEmpty()
            val collectionName = entity.get("title")?.asString.orEmpty()

            val trackList = entity.getAsJsonArray("trackList")
            if (trackList != null && trackList.size() > 0) {
                trackList.mapNotNull { el ->
                    val obj = el.asJsonObject
                    val uri = obj.get("uri")?.asString.orEmpty()
                    val trackId = uri.substringAfterLast(":").ifBlank { obj.get("uid")?.asString.orEmpty() }
                    val title = obj.get("title")?.asString ?: return@mapNotNull null
                    val artist = obj.get("subtitle")?.asString.orEmpty().ifBlank { "Spotify" }
                    val duration = obj.get("duration")?.asLong ?: 0L
                    val isExplicit = obj.get("isExplicit")?.asBoolean ?: false
                    val previewUrl = obj.getAsJsonObject("audioPreview")?.get("url")?.asString

                    Track(
                        id = "spotify_$trackId",
                        title = title,
                        artist = artist,
                        album = collectionName,
                        artworkUrl = collectionArt,
                        duration = duration,
                        streamUrl = previewUrl,
                        downloadUrl = previewUrl,
                        source = TrackSource.SPOTIFY,
                        isExplicit = isExplicit,
                        streamQualityLabel = "Spotify • Full via Audio Engine"
                    )
                }
            } else {
                // Single track embed
                val uri = entity.get("uri")?.asString.orEmpty()
                val trackId = entity.get("id")?.asString ?: uri.substringAfterLast(":")
                val title = entity.get("title")?.asString ?: return emptyList()
                val artists = entity.getAsJsonArray("artists")
                    ?.mapNotNull { it.asJsonObject.get("name")?.asString }
                    ?.joinToString(", ")
                    ?.takeIf { it.isNotBlank() }
                    ?: entity.get("subtitle")?.asString.orEmpty()
                val duration = entity.get("duration")?.asLong ?: 0L
                val isExplicit = entity.get("isExplicit")?.asBoolean ?: false
                val previewUrl = entity.getAsJsonObject("audioPreview")?.get("url")?.asString

                listOf(
                    Track(
                        id = "spotify_$trackId",
                        title = title,
                        artist = artists.ifBlank { "Spotify" },
                        album = "Spotify",
                        artworkUrl = collectionArt,
                        duration = duration,
                        streamUrl = previewUrl,
                        downloadUrl = previewUrl,
                        source = TrackSource.SPOTIFY,
                        isExplicit = isExplicit,
                        streamQualityLabel = "Spotify • Full via Audio Engine"
                    )
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
