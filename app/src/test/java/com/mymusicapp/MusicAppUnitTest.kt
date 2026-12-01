package com.mymusicapp

import com.mymusicapp.data.api.JioSaavnHelper
import com.mymusicapp.data.api.SpotifyEmbedHelper
import com.mymusicapp.data.api.YouTubeExtractorHelper
import com.mymusicapp.data.model.PlaylistEntity
import com.mymusicapp.data.model.Track
import com.mymusicapp.data.model.TrackEntity
import com.mymusicapp.data.model.TrackSource
import com.mymusicapp.data.repository.Result
import com.mymusicapp.data.repository.cleanTrackTitle
import com.mymusicapp.data.repository.findBestTrackMatch
import com.mymusicapp.data.repository.parseLrcLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
