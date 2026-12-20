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
     * - If the track's native bitrate is already <= target bitrate and not lossless, direct-plays.
     * - Otherwise constructs a Plex Universal Transcoder progressive HTTP URL (`start.ogg` for Opus,
     *   `start.mp3` for MP3) with all required `X-Plex-*` client/profile parameters.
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

        val isOpus = targetCodec == "opus"
        val endpoint = if (isOpus) "start.ogg" else "start.mp3"
        val container = if (isOpus) "ogg" else "mp3"
        val profileExtra = URLEncoder.encode(
            "add-transcode-target(type=musicProfile&context=streaming&protocol=http&container=$container&audioCodec=$targetCodec)",
            "UTF-8"
        )

        return "$base/music/:/transcode/universal/$endpoint" +
            "?path=$encodedPath" +
            "&protocol=http" +
            "&mediaIndex=0" +
            "&partIndex=0" +
            "&musicBitrate=$targetBitrate" +
            "&maxAudioBitrate=$targetBitrate" +
            "&audioBitrate=$targetBitrate" +
            "&directPlay=0" +
            "&directStream=0" +
            "&directStreamAudio=0" +
            "&hasMDE=1" +
            "&session=$sessionId" +
            "&X-Plex-Product=Sonica" +
            "&X-Plex-Version=0.2.5" +
            "&X-Plex-Platform=Android" +
            "&X-Plex-Device=Android" +
            "&X-Plex-Client-Profile-Name=Generic" +
            "&X-Plex-Client-Profile-Extra=$profileExtra" +
            "&X-Plex-Client-Identifier=$encodedClientId" +
            "&X-Plex-Token=$encodedToken"
    }

    /**
     * Builds a progressive file URL suitable for offline downloads.
     */
    fun buildDownloadUrl(
        server: PlexServerConfig,
        clientIdentifier: String,
        track: MusicTrack,
        quality: StreamQuality
    ): String {
        if (quality == StreamQuality.MAXIMUM) return track.streamUrl
        return buildStreamUrl(server, clientIdentifier, track, quality)
    }
}
