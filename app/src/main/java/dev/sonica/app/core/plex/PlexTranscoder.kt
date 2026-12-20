package dev.sonica.app.core.plex

import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.core.plex.model.PlexServerConfig
import java.net.URLEncoder
import java.util.UUID

enum class StreamQuality(
    val label: String,
    val shortLabel: String,
    val bitrateKbps: Int?,
    val codec: String?
) {
    MAXIMUM("Maximum (Original)", "Original", null, null),
    OPUS_256("Opus 256 kbps", "Opus 256", 256, "opus"),
    OPUS_192("Opus 192 kbps", "Opus 192", 192, "opus"),
    OPUS_128("Opus 128 kbps", "Opus 128", 128, "opus"),
    OPUS_96("Opus 96 kbps", "Opus 96", 96, "opus"),
    MP3_320("MP3 320 kbps", "MP3 320", 320, "mp3"),
    MP3_192("MP3 192 kbps", "MP3 192", 192, "mp3"),
    MP3_128("MP3 128 kbps", "MP3 128", 128, "mp3")
}

object PlexTranscoder {

    /**
     * Resolves the optimal Plex stream URL for [track] under [quality].
     * - `MAXIMUM` always direct-plays the original file.
     * - If the track's native bitrate is already <= target bitrate and not lossless, direct-plays to avoid transcoding loss.
     * - Otherwise constructs a Plex Universal Transcoder URL (HLS Opus or progressive MP3).
     */
    fun buildStreamUrl(
        server: PlexServerConfig,
        clientIdentifier: String,
        track: MusicTrack,
        quality: StreamQuality,
        sessionId: String = UUID.randomUUID().toString()
    ): String {
        val targetBitrate = quality.bitrateKbps ?: return track.streamUrl
        val targetCodec = quality.codec ?: return track.streamUrl

        val sourceBitrate = track.audioProfile.bitrateKbps
        val sourceCodec = track.audioProfile.codec?.lowercase()
        val isLossless = sourceCodec in setOf("flac", "alac", "wav", "pcm", "aiff", "dsd", "ape")

        if (!isLossless && sourceBitrate != null && sourceBitrate in 1..targetBitrate) {
            return track.streamUrl
        }

        val base = server.baseUrl.trimEnd('/')
        val encodedPath = URLEncoder.encode("/library/metadata/${track.ratingKey}", "UTF-8")
        val encodedToken = URLEncoder.encode(server.accessToken, "UTF-8")
        val encodedClientId = URLEncoder.encode(clientIdentifier, "UTF-8")

        return when (targetCodec) {
            "opus" -> {
                val profileExtra = URLEncoder.encode(
                    "add-transcode-target(type=musicProfile&context=streaming&protocol=hls&container=mpegts&audioCodec=opus)",
                    "UTF-8"
                )
                "$base/music/:/transcode/universal/start.m3u8" +
                    "?path=$encodedPath" +
                    "&protocol=hls" +
                    "&mediaIndex=0" +
                    "&partIndex=0" +
                    "&musicBitrate=$targetBitrate" +
                    "&maxAudioBitrate=$targetBitrate" +
                    "&directPlay=0" +
                    "&directStream=0" +
                    "&directStreamAudio=0" +
                    "&hasMDE=1" +
                    "&session=$sessionId" +
                    "&X-Plex-Client-Profile-Extra=$profileExtra" +
                    "&X-Plex-Client-Identifier=$encodedClientId" +
                    "&X-Plex-Token=$encodedToken"
            }

            else -> {
                // Progressive MP3 transcode works seamlessly for both streaming and offline downloads
                "$base/music/:/transcode/universal/start.mp3" +
                    "?path=$encodedPath" +
                    "&mediaIndex=0" +
                    "&partIndex=0" +
                    "&musicBitrate=$targetBitrate" +
                    "&maxAudioBitrate=$targetBitrate" +
                    "&directPlay=0" +
                    "&directStream=0" +
                    "&directStreamAudio=0" +
                    "&hasMDE=1" +
                    "&session=$sessionId" +
                    "&X-Plex-Client-Identifier=$encodedClientId" +
                    "&X-Plex-Token=$encodedToken"
            }
        }
    }

    /**
     * Builds a progressive file URL suitable for offline downloads.
     * Uses Direct Play for MAXIMUM, or progressive MP3 transcode when a bitrate cap is chosen.
     */
    fun buildDownloadUrl(
        server: PlexServerConfig,
        clientIdentifier: String,
        track: MusicTrack,
        quality: StreamQuality
    ): String {
        if (quality == StreamQuality.MAXIMUM) return track.streamUrl
        // For single-file offline caching, progressive MP3 at the requested bitrate is universally playable offline
        val mp3Equivalent = when (quality) {
            StreamQuality.OPUS_256, StreamQuality.MP3_320 -> StreamQuality.MP3_320
            StreamQuality.OPUS_192, StreamQuality.MP3_192 -> StreamQuality.MP3_192
            else -> StreamQuality.MP3_128
        }
        return buildStreamUrl(server, clientIdentifier, track, mp3Equivalent)
    }
}
