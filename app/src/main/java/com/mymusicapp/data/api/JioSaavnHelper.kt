package com.mymusicapp.data.api

import android.text.Html
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.model.TrackSource
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

object JioSaavnHelper {

    private const val DES_KEY = "38346591"

    private val client: OkHttpClient
        get() = ApiModule.sharedOkHttpClient

    fun searchSongs(query: String, limit: Int = 20): List<Track> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://www.jiosaavn.com/api.php?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&q=$encoded&n=$limit"
            val body = fetchJson(url) ?: return emptyList()
            val root = JsonParser.parseString(body).asJsonObject
            val results = root.getAsJsonArray("results") ?: return emptyList()
            results.mapNotNull { parseSongElement(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Fetches JioSaavn's song radio recommendations using JioSaavn's native entity station
     * (`webradio.createEntityStation` + `webradio.getSong` with `ctx=android`), falling back to
     * `reco.getreco` if needed. Returns songs matching era, language, genre, and vibe.
     */
    fun getRecommendations(songId: String, language: String? = null, limit: Int = 15): List<Track> {
        val rawId = songId.removePrefix("jiosaavn_").trim()
        if (rawId.isBlank()) return emptyList()

        // 1. Primary: JioSaavn Android WebRadio station (accurate era/language/genre song radio)
        val radioTracks = getWebRadioRecommendations(rawId, limit)
        if (radioTracks.isNotEmpty()) return radioTracks

        // 2. Fallback: reco.getreco endpoint
        return try {
            val encodedId = URLEncoder.encode(rawId, "UTF-8")
            val langParam = language?.trim()?.takeIf { it.isNotBlank() }?.let {
                "&language=${URLEncoder.encode(it.lowercase(), "UTF-8")}"
            }.orEmpty()
            val url = "https://www.jiosaavn.com/api.php?__call=reco.getreco&_format=json&_marker=0&api_version=4&ctx=web6dot0&pid=$encodedId$langParam"
            val body = fetchJson(url) ?: return emptyList()
            val parsed = JsonParser.parseString(body)
            val elements = when {
                parsed.isJsonArray -> parsed.asJsonArray
                parsed.isJsonObject -> parsed.asJsonObject.getAsJsonArray("results")
                else -> null
            } ?: return emptyList()
            elements.mapNotNull { parseSongElement(it) }.take(limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun getWebRadioRecommendations(rawSongId: String, limit: Int): List<Track> {
        return try {
            val entityJson = URLEncoder.encode("[\"$rawSongId\"]", "UTF-8")
            val stationUrl = "https://www.jiosaavn.com/api.php?__call=webradio.createEntityStation&_format=json&_marker=0&api_version=4&ctx=android&entity_id=$entityJson&entity_type=queue"
            val stationBody = fetchJson(stationUrl) ?: return emptyList()
            val stationObj = JsonParser.parseString(stationBody).asJsonObject
            val stationId = stationObj.get("stationid")?.asString?.takeIf { it.isNotBlank() } ?: return emptyList()

            val encodedStation = URLEncoder.encode(stationId, "UTF-8")
            val songsUrl = "https://www.jiosaavn.com/api.php?__call=webradio.getSong&_format=json&_marker=0&api_version=4&ctx=android&stationid=$encodedStation&k=$limit&next=1"
            val songsBody = fetchJson(songsUrl) ?: return emptyList()
            val root = JsonParser.parseString(songsBody).asJsonObject

            val tracks = mutableListOf<Track>()
            for ((key, value) in root.entrySet()) {
                if (key.all { it.isDigit() } && value.isJsonObject) {
                    val songObj = value.asJsonObject.getAsJsonObject("song") ?: continue
                    parseSongElement(songObj)?.let(tracks::add)
                }
            }
            tracks.take(limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchJson(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else response.body?.string()
        }
    }

    private fun parseSongElement(element: JsonElement): Track? {
        if (!element.isJsonObject) return null
        val obj: JsonObject = element.asJsonObject
        val id = obj.get("id")?.asString ?: return null
        val rawTitle = obj.get("title")?.asString
            ?: obj.get("song")?.asString
            ?: return null
        val title = decodeHtmlEntities(rawTitle)

        val moreInfo = obj.getAsJsonObject("more_info")
        val encryptedUrl = moreInfo?.get("encrypted_media_url")?.asString
            ?: obj.get("encrypted_media_url")?.asString
        val is320 = (moreInfo?.get("320kbps")?.asString ?: obj.get("320kbps")?.asString) == "true"
        val decryptedUrl = encryptedUrl?.let { decryptMediaUrl(it, prefer320 = is320) }

        val artistMap = moreInfo?.getAsJsonObject("artistMap")
        val primaryArtists = artistMap?.getAsJsonArray("primary_artists")
            ?.mapNotNull { it.asJsonObject.get("name")?.asString }
            ?.joinToString(", ")
            ?.takeIf { it.isNotBlank() }
            ?: decodeHtmlEntities(obj.get("subtitle")?.asString.orEmpty().substringBefore(" - "))

        val album = decodeHtmlEntities(moreInfo?.get("album")?.asString.orEmpty())
        val durationSec = (moreInfo?.get("duration")?.asString ?: obj.get("duration")?.asString)?.toLongOrNull() ?: 0L
        val rawImage = obj.get("image")?.asString.orEmpty()
        val highResImage = rawImage
            .replace("150x150", "500x500")
            .replace("50x50", "500x500")

        val explicit = obj.get("explicit_content")?.asString == "1"
        val language = (obj.get("language")?.asString ?: moreInfo?.get("language")?.asString)
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotBlank() }
        val genre = (obj.get("genre")?.asString ?: moreInfo?.get("genre")?.asString)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
        val year = (moreInfo?.get("year")?.asString ?: obj.get("year")?.asString)?.takeIf { it.isNotBlank() }

        return Track(
            id = "jiosaavn_$id",
            title = title,
            artist = primaryArtists.ifBlank { "JioSaavn" },
            album = album,
            artworkUrl = highResImage,
            duration = durationSec * 1000L,
            streamUrl = decryptedUrl,
            downloadUrl = decryptedUrl,
            source = TrackSource.JIOSAAVN,
            genre = genre,
            releaseDate = year,
            isExplicit = explicit,
            isPreviewOnly = false,
            streamQualityLabel = if (is320) "320kbps AAC" else "160kbps AAC",
            language = language
        )
    }

    fun decryptMediaUrl(encryptedUrl: String, prefer320: Boolean = true): String? {
        return try {
            val keyBytes = DES_KEY.toByteArray(StandardCharsets.UTF_8)
            val keySpec = SecretKeySpec(keyBytes, "DES")
            val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec)
            val decodedBytes = Base64.getDecoder().decode(encryptedUrl.trim())
            val decrypted = String(cipher.doFinal(decodedBytes), StandardCharsets.UTF_8)
            val highQuality = if (prefer320) {
                decrypted.replace("_96.mp4", "_320.mp4")
            } else {
                decrypted.replace("_96.mp4", "_160.mp4")
            }
            highQuality.replace("http://", "https://")
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeHtmlEntities(input: String): String {
        return if (input.contains("&")) {
            Html.fromHtml(input, Html.FROM_HTML_MODE_LEGACY).toString()
        } else {
            input
        }
    }
}
