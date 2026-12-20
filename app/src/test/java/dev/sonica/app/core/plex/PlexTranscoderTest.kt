package dev.sonica.app.core.plex

import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.core.plex.model.PlexServerConfig
import dev.sonica.app.core.plex.model.TrackAudioProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlexTranscoderTest {

    private val server = PlexServerConfig(
        name = "Home",
        machineIdentifier = "abc123",
        baseUrl = "https://plex.example.com:32400",
        accessToken = "tok-xyz",
        sectionId = "1"
    )

    private fun track(codec: String, bitrate: Int) = MusicTrack(
        ratingKey = "42",
        title = "Track",
        artist = "Artist",
        album = "Album",
        albumRatingKey = "10",
        artistRatingKey = "5",
        trackNumber = 1,
        discNumber = 1,
        durationMs = 200_000L,
        year = 2024,
        thumbUrl = null,
        streamUrl = "https://plex.example.com:32400/library/parts/99/file.flac?X-Plex-Token=tok-xyz",
        lyricsStreamKey = null,
        lyricsFormat = null,
        userRating = null,
        audioProfile = TrackAudioProfile(codec = codec, bitrateKbps = bitrate)
    )

    @Test
    fun buildStreamUrl_returnsDirectPlayForMaximum() {
        val t = track("flac", 1050)
        val url = PlexTranscoder.buildStreamUrl(server, "client-1", t, StreamQuality.MAXIMUM)
        assertEquals(t.streamUrl, url)
    }

    @Test
    fun buildStreamUrl_directPlaysWhenSameLossyCodecAlreadyBelowCap() {
        val t = track("mp3", 128)
        val url = PlexTranscoder.buildStreamUrl(server, "client-1", t, StreamQuality.MP3_192)
        assertEquals(t.streamUrl, url)
    }

    @Test
    fun buildStreamUrl_transcodesMp3ToOpusWhenCodecDiffers() {
        val t = track("mp3", 128)
        val url = PlexTranscoder.buildStreamUrl(server, "client-1", t, StreamQuality.OPUS_128, sessionId = "s1")
        assertTrue(url.contains("/music/:/transcode/universal/start.m3u8"))
        assertTrue(url.contains("audioCodec%3Dopus"))
        assertTrue(url.contains("container%3Dmp4"))
    }

    @Test
    fun buildStreamUrl_transcodesFlacToOpusSeekableHls() {
        val t = track("flac", 1100)
        val url = PlexTranscoder.buildStreamUrl(server, "client-1", t, StreamQuality.OPUS_128, sessionId = "s1")
        assertTrue(url.contains("/music/:/transcode/universal/start.m3u8"))
        assertTrue(url.contains("protocol=hls"))
        assertTrue(url.contains("fastSeek=1"))
        assertTrue(url.contains("musicBitrate=128"))
        assertTrue(url.contains("container%3Dmp4"))
        assertTrue(url.contains("audioCodec%3Dopus"))
        assertTrue(url.contains("X-Plex-Platform=Android"))
        assertTrue(url.contains("X-Plex-Product=Sonica"))
    }

    @Test
    fun buildStreamUrl_transcodesFlacToMp3SeekableHls() {
        val t = track("flac", 1100)
        val url = PlexTranscoder.buildStreamUrl(server, "client-1", t, StreamQuality.MP3_320, sessionId = "s1")
        assertTrue(url.contains("/music/:/transcode/universal/start.m3u8"))
        assertTrue(url.contains("protocol=hls"))
        assertTrue(url.contains("fastSeek=1"))
        assertTrue(url.contains("musicBitrate=320"))
        assertTrue(url.contains("container%3Dmpegts"))
        assertTrue(url.contains("audioCodec%3Dmp3"))
    }
}
