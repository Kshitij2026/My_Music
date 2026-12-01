package com.mymusicapp

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.mymusicapp.data.api.JioSaavnHelper
import com.mymusicapp.data.api.SpotifyEmbedHelper
import com.mymusicapp.data.api.YouTubeChunkedDataSource
import com.mymusicapp.data.api.YouTubeExtractorHelper
import com.mymusicapp.data.model.PlaylistEntity
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.model.TrackEntity
import com.mymusicapp.data.model.TrackSource
import com.mymusicapp.data.repository.Result
import com.mymusicapp.data.repository.buildSearchPlaybackQueue
import com.mymusicapp.data.repository.cleanTrackTitle
import com.mymusicapp.data.repository.findBestTrackMatch
import com.mymusicapp.data.repository.inferTrackLanguage
import com.mymusicapp.data.repository.parseLrcLyrics
import com.mymusicapp.data.repository.rankRelatedCandidates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito

class MusicAppUnitTest {

    @Test
    fun parseLrcLyrics_parsesSyncedTimestampsCorrectly() {
        val synced = """
            [00:12.50] First line
            [01:05.120] Second line
            [02:00] Third line
        """.trimIndent()

        val lines = parseLrcLyrics(syncedLyrics = synced, plainLyrics = null)
        assertEquals(3, lines.size)
        assertEquals(12_500L, lines[0].timestamp)
        assertEquals("First line", lines[0].text)
        assertEquals(65_120L, lines[1].timestamp)
        assertEquals("Second line", lines[1].text)
        assertEquals(120_000L, lines[2].timestamp)
        assertEquals("Third line", lines[2].text)
    }

    @Test
    fun parseLrcLyrics_fallsBackToPlainLyrics() {
        val lines = parseLrcLyrics(
            syncedLyrics = null,
            plainLyrics = "Line one\nLine two"
        )
        assertEquals(2, lines.size)
        assertEquals("Line one", lines[0].text)
        assertEquals("Line two", lines[1].text)
        assertEquals(0L, lines[0].timestamp)
        assertEquals(3000L, lines[1].timestamp)
    }

    @Test
    fun playlistEntity_computesTrackCountAccurately() {
        val empty = PlaylistEntity(name = "Empty", trackIds = "")
        val populated = PlaylistEntity(name = "Mix", trackIds = "a, b, , c")

        assertEquals(0, empty.trackCount)
        assertEquals(3, populated.trackCount)
        assertEquals(listOf("a", "b", "c"), populated.trackIdList)
    }

    @Test
    fun trackEntity_roundTripsSafelyWithUnknownSource() {
        val track = Track(
            id = "itunes_123",
            title = "Song",
            artist = "Artist",
            album = "Album",
            artworkUrl = "https://example.com/art.jpg",
            duration = 180_000L,
            source = TrackSource.ITUNES
        )
        val entity = TrackEntity.fromTrack(track, isDownloaded = true, localFilePath = "/tmp/song.m4a")
        val roundTripped = TrackEntity.toTrack(entity)

        assertEquals(track.id, roundTripped.id)
        assertEquals(TrackSource.ITUNES, roundTripped.source)
        assertTrue(roundTripped.isDownloaded)
        assertEquals("/tmp/song.m4a", roundTripped.localFilePath)

        val unknownEntity = entity.copy(source = "LEGACY_REMOVED_SOURCE")
        assertEquals(TrackSource.UNKNOWN, TrackEntity.toTrack(unknownEntity).source)
    }

    @Test
    fun resultWrapper_mapsAndUnwraps() {
        val success = Result.success(10).map { it * 2 }
        assertTrue(success.isSuccess())
        assertEquals(20, success.getOrThrow())
        assertEquals(20, success.getOrNull())

        val failure = Result.failure<Int>(IllegalStateException("boom")).map { it * 2 }
        assertTrue(failure.isFailure())
        assertEquals(null, failure.getOrNull())
    }

    @Test
    fun jioSaavnDecrypt_produces320KbpsHttpsUrl() {
        val encrypted = "ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyF/c5nqlFTXM0C74GbTF9AaylMpcN37HtcTaLl9ufWl/TC2QaaKAJJBw7tS9a8Gtq"
        val decrypted = JioSaavnHelper.decryptMediaUrl(encrypted, prefer320 = true)
        assertEquals(
            "https://aac.saavncdn.com/077/0b02a92687d1ae3369b6859f44872e52_320.mp4",
            decrypted
        )
    }

    @Test
    fun spotifyEmbed_parsesPlaylistAndUrlDetection() {
        assertTrue(SpotifyEmbedHelper.isSpotifyUrl("https://open.spotify.com/playlist/37i9dQZEVXbMDoHDwVN2tF"))
        assertTrue(SpotifyEmbedHelper.isSpotifyUrl("https://open.spotify.com/track/0VjIjW4GlUZAMYd2vXMi3b"))
        assertFalse(SpotifyEmbedHelper.isSpotifyUrl("blinding lights"))

        val sampleJson = """
            {
              "props": {
                "pageProps": {
                  "state": {
                    "data": {
                      "entity": {
                        "title": "Top 50 - Global",
                        "coverArt": {
                          "sources": [{"url": "https://example.com/cover.jpg"}]
                        },
                        "trackList": [
                          {
                            "uri": "spotify:track:0VjIjW4GlUZAMYd2vXMi3b",
                            "title": "Blinding Lights",
                            "subtitle": "The Weeknd",
                            "duration": 200040,
                            "isExplicit": false
                          }
                        ]
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val tracks = SpotifyEmbedHelper.parseEmbedJson(sampleJson)
        assertEquals(1, tracks.size)
        assertEquals("spotify_0VjIjW4GlUZAMYd2vXMi3b", tracks[0].id)
        assertEquals("Blinding Lights", tracks[0].title)
        assertEquals("The Weeknd", tracks[0].artist)
        assertEquals(TrackSource.SPOTIFY, tracks[0].source)
        assertEquals("https://example.com/cover.jpg", tracks[0].artworkUrl)
    }

    @Test
    fun trackMatching_selectsExactSongOverUnrelatedMatch() {
        assertEquals("Blinding Lights", cleanTrackTitle("Blinding Lights (Official Audio)"))
        val wrong = Track("1", "Random Song", "Someone", "", "", 1000)
        val right = Track("2", "Blinding Lights (Remix)", "The Weeknd", "", "", 200000)
        val best = findBestTrackMatch("Blinding Lights", "The Weeknd", listOf(wrong, right))
        assertNotNull(best)
        assertEquals("2", best?.id)
    }

    @Test
    fun youtubeVideoIdExtractor_handlesStandardAndShortUrls() {
        assertEquals("4NRXx6U8ABQ", YouTubeExtractorHelper.extractVideoId("https://www.youtube.com/watch?v=4NRXx6U8ABQ&list=PL123"))
        assertEquals("4NRXx6U8ABQ", YouTubeExtractorHelper.extractVideoId("https://youtu.be/4NRXx6U8ABQ?si=abc"))
    }

    @Test
    fun inferTrackLanguage_detectsExplicitKeywordAndScript() {
        val hindiTrack = Track("1", "Kesariya", "Arijit Singh", "Brahmastra", "", 200_000L, language = "hindi")
        assertEquals("hindi", inferTrackLanguage(hindiTrack))

        val tamilFromQuery = Track("2", "Why This Kolaveri", "Dhanush", "3", "", 200_000L)
        assertEquals("tamil", inferTrackLanguage(tamilFromQuery, "tamil love hits"))

        val devanagariTrack = Track("3", "केसरिया", "Arijit Singh", "Album", "", 200_000L)
        assertEquals("hindi", inferTrackLanguage(devanagariTrack))
    }

    @Test
    fun buildSearchPlaybackQueue_handlesSingleSongVsBroadSearch() {
        val clicked = Track("js_1", "Kesariya", "Arijit Singh", "Brahmastra", "", 240_000L, language = "hindi")
        val lofiVariant = Track("yt_1", "Kesariya (Lofi Remix)", "DJ", "", "", 200_000L, language = "hindi")
        val unrelatedEnglish = Track("it_1", "Kesariya Breeze", "Other Artist", "", "", 200_000L, language = "english")
        val sameArtistHindi = Track("js_2", "Apna Bana Le", "Arijit Singh", "Bhediya", "", 220_000L, language = "hindi")
        val otherHindi = Track("js_3", "Raataan Lambiyan", "Jubin Nautiyal", "Shershaah", "", 210_000L, language = "hindi")

        val singleSongQueue = buildSearchPlaybackQueue(
            clickedTrack = clicked,
            clickedIndex = 0,
            searchResults = listOf(clicked, lofiVariant, unrelatedEnglish, sameArtistHindi, otherHindi),
            searchQuery = "Kesariya"
        )
        assertEquals(listOf("js_1"), singleSongQueue.map { it.id })

        val broadQueue = buildSearchPlaybackQueue(
            clickedTrack = clicked,
            clickedIndex = 0,
            searchResults = listOf(clicked, unrelatedEnglish, otherHindi, sameArtistHindi),
            searchQuery = "hindi romantic hits"
        )
        // Keeps same-language matches and drops conflicting language when available
        assertFalse(broadQueue.any { it.id == "it_1" })
        assertEquals("js_1", broadQueue.first().id)
        assertEquals("js_2", broadQueue[1].id)
    }

    @Test
    fun rankRelatedCandidates_filtersSplitHooksAndVersionVariants() {
        val seed = Track("js_nk", "Na Kajare Ki Dhar (Duet Version)", "Pankaj Udhas", "Mohra", "", 300_000L, language = "hindi")
        val dupHyphen = Track("js_1", "Na Kajare Ki Dhar - Duet - With Beats", "Pankaj Udhas", "Mohra", "", 300_000L, language = "hindi")
        val dupPart = Track("js_2", "Na Kajare Ki Dhar, Pt. 1 (With Jhankar Beats)", "Pankaj Udhas", "Mohra", "", 300_000L, language = "hindi")
        val hookSplit = Track("js_3", "Na Kajare Ki Tasveer Teri", "Pankaj Udhas", "Mohra", "", 300_000L, language = "hindi")
        val realRelated = Track("js_4", "Tu Cheez Badi Hai Mast Mast", "Udit Narayan", "Mohra", "", 320_000L, language = "hindi")

        val ranked = rankRelatedCandidates(
            seedTrack = seed,
            seedLanguage = "hindi",
            seedGenre = null,
            searchContext = null,
            scoredInputs = listOf(dupHyphen to false, dupPart to false, hookSplit to false, realRelated to true),
            limit = 5
        )
        assertEquals(listOf("js_4"), ranked.map { it.id })
    }

    @Test
    fun rankRelatedCandidates_prefersSameLanguageGenreAndNativeRecommendations() {
        val seed = Track("js_seed", "Pasoori", "Ali Sethi", "Coke Studio", "", 220_000L, genre = "Pop", language = "punjabi")
        val wrongLang = Track("js_en", "Pop Hit", "Justin", "", "", 200_000L, genre = "Pop", language = "english")
        val sameLangNative = Track("js_pa", "Kana Yaari", "Kaifi Khalil", "", "", 210_000L, genre = "Pop", language = "punjabi")
        val sameArtist = Track("js_as", "Chan Kithan", "Ali Sethi", "", "", 210_000L, language = "punjabi")

        val ranked = rankRelatedCandidates(
            seedTrack = seed,
            seedLanguage = "punjabi",
            seedGenre = "Pop",
            searchContext = "coke studio punjabi",
            scoredInputs = listOf(wrongLang to false, sameArtist to false, sameLangNative to true),
            limit = 5
        )
        assertEquals("js_pa", ranked.first().id)
        assertTrue(ranked.any { it.id == "js_as" })
        assertEquals(2, ranked.size)

        val excluded = rankRelatedCandidates(
            seedTrack = seed,
            seedLanguage = "punjabi",
            seedGenre = "Pop",
            searchContext = "coke studio punjabi",
            scoredInputs = listOf(wrongLang to false, sameArtist to false, sameLangNative to true),
            limit = 5,
            excludeTitleKeys = setOf("kana yaari")
        )
        assertFalse(excluded.any { it.id == "js_pa" })
        assertEquals("js_as", excluded.first().id)
    }

    @Test
    fun youtubeChunkedDataSource_splitsGoogleVideoRequestsIntoBoundedChunks() {
        assertTrue(
            YouTubeChunkedDataSource.shouldChunkRequest(
                host = "rr3---sn-gwpa-qxal.googlevideo.com",
                encodedQuery = "expire=12345&itag=140",
                httpMethod = DataSpec.HTTP_METHOD_GET,
                length = C.LENGTH_UNSET.toLong(),
                chunkSizeBytes = 1000L
            )
        )
        assertFalse(
            YouTubeChunkedDataSource.shouldChunkRequest(
                host = "aac.saavncdn.com",
                encodedQuery = null,
                httpMethod = DataSpec.HTTP_METHOD_GET,
                length = C.LENGTH_UNSET.toLong(),
                chunkSizeBytes = 1000L
            )
        )
        assertFalse(
            YouTubeChunkedDataSource.shouldChunkRequest(
                host = "rr3---sn-gwpa-qxal.googlevideo.com",
                encodedQuery = "itag=140&range=0-1000",
                httpMethod = DataSpec.HTTP_METHOD_GET,
                length = C.LENGTH_UNSET.toLong(),
                chunkSizeBytes = 1000L
            )
        )
        assertEquals(
            3_449_447L,
            YouTubeChunkedDataSource.parseTotalLengthFromContentRange(
                mapOf("content-range" to listOf("bytes 0-524287/3449447"))
            )
        )

        val payload = ByteArray(2300) { idx -> (idx % 251).toByte() }
        val recordedSpecs = mutableListOf<Pair<Long, Long>>()
        val fakeUpstream = object : DataSource {
            private var pos = 0
            private var remaining = 0
            private var activeUri: Uri? = null
            private var headers: Map<String, List<String>> = emptyMap()

            override fun addTransferListener(transferListener: TransferListener) {}

            override fun open(dataSpec: DataSpec): Long {
                recordedSpecs.add(dataSpec.position to dataSpec.length)
                activeUri = dataSpec.uri
                pos = dataSpec.position.toInt()
                val reqLen = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                    payload.size - pos
                } else {
                    minOf(dataSpec.length.toInt(), payload.size - pos)
                }
                remaining = reqLen.coerceAtLeast(0)
                val endInclusive = pos + remaining - 1
                headers = mapOf("Content-Range" to listOf("bytes $pos-$endInclusive/${payload.size}"))
                return remaining.toLong()
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (remaining <= 0) return C.RESULT_END_OF_INPUT
                val count = minOf(length, remaining)
                System.arraycopy(payload, pos, buffer, offset, count)
                pos += count
                remaining -= count
                return count
            }

            override fun getUri(): Uri? = activeUri
            override fun getResponseHeaders(): Map<String, List<String>> = headers
            override fun close() {
                remaining = 0
            }
        }

        val mockUri = Mockito.mock(Uri::class.java)
        Mockito.`when`(mockUri.host).thenReturn("rr1---sn-gwpa-qxal.googlevideo.com")
        Mockito.`when`(mockUri.encodedQuery).thenReturn("itag=140")

        val chunked = YouTubeChunkedDataSource(fakeUpstream, chunkSizeBytes = 1000L)
        val totalLen = chunked.open(DataSpec.Builder().setUri(mockUri).setPosition(0L).build())
        assertEquals(2300L, totalLen)

        val actual = ByteArray(2300)
        var readTotal = 0
        val tmp = ByteArray(400)
        while (true) {
            val n = chunked.read(tmp, 0, tmp.size)
            if (n == C.RESULT_END_OF_INPUT) break
            System.arraycopy(tmp, 0, actual, readTotal, n)
            readTotal += n
        }
        chunked.close()

        assertEquals(2300, readTotal)
        assertTrue(payload.contentEquals(actual))
        assertEquals(
            listOf(0L to 1000L, 1000L to 1000L, 2000L to 300L),
            recordedSpecs
        )

        // Verify seeked open() also issues bounded chunks from the seek offset
        recordedSpecs.clear()
        val seekRemaining = chunked.open(DataSpec.Builder().setUri(mockUri).setPosition(1200L).build())
        assertEquals(1100L, seekRemaining)
        val seekBuf = ByteArray(1100)
        var seekTotal = 0
        while (true) {
            val n = chunked.read(tmp, 0, tmp.size)
            if (n == C.RESULT_END_OF_INPUT) break
            System.arraycopy(tmp, 0, seekBuf, seekTotal, n)
            seekTotal += n
        }
        chunked.close()
        assertEquals(1100, seekTotal)
        assertTrue(payload.copyOfRange(1200, 2300).contentEquals(seekBuf))
        assertEquals(listOf(1200L to 1000L, 2200L to 100L), recordedSpecs)
    }
}
