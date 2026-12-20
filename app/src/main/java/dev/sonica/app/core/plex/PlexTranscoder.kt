package dev.sonica.app.core.plex

import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.core.plex.model.PlexServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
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

    private fun buildQueryParams(
        server: PlexServerConfig,
        clientIdentifier: String,
        track: MusicTrack,
        quality: StreamQuality,
        sessionId: String
    ): String {
        val targetBitrate = quality.bitrateKbps ?: 192
        val targetCodec = quality.codec ?: "mp3"
        val isOpus = targetCodec == "opus"
        val container = if (isOpus) "ogg" else "mp3"

        val encodedPath = URLEncoder.encode("/library/metadata/${track.ratingKey}", "UTF-8")
        val encodedToken = URLEncoder.encode(server.accessToken, "UTF-8")
        val encodedClientId = URLEncoder.encode(clientIdentifier, "UTF-8")
        val profileExtra = URLEncoder.encode(
            "add-transcode-target(type=musicProfile&context=streaming&protocol=http&container=$container&audioCodec=$targetCodec)",
            "UTF-8"
        )

        return "path=$encodedPath" +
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
            "&X-Plex-Version=0.2.6" +
            "&X-Plex-Platform=Android" +
            "&X-Plex-Device=Android" +
            "&X-Plex-Client-Profile-Name=Android" +
            "&X-Plex-Client-Profile-Extra=$profileExtra" +
            "&X-Plex-Client-Identifier=$encodedClientId" +
            "&X-Plex-Token=$encodedToken"
    }

    /**
     * Builds the Plex `/music/:/transcode/universal/decision` URL used to register the transcode
     * session with Plex Media Server before opening the audio stream.
     */
    fun buildDecisionUrl(
        server: PlexServerConfig,
        clientIdentifier: String,
        track: MusicTrack,
        quality: StreamQuality,
        sessionId: String
    ): String {
        val base = server.baseUrl.trimEnd('/')
        val query = buildQueryParams(server, clientIdentifier, track, quality, sessionId)
        return "$base/music/:/transcode/universal/decision?$query"
    }

    /**
     * Resolves the optimal Plex stream URL for [track] under [quality].
     * - `MAXIMUM` always direct-plays the original file.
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

        // Only skip transcoding if the file is already the SAME lossy codec at or below target bitrate
        if (!isLossless && sourceCodec == targetCodec && sourceBitrate != null && sourceBitrate in 1..targetBitrate) {
            return track.streamUrl
        }

        val base = server.baseUrl.trimEnd('/')
        val endpoint = if (targetCodec == "opus") "start.ogg" else "start.mp3"
        val query = buildQueryParams(server, clientIdentifier, track, quality, sessionId)
        return "$base/music/:/transcode/universal/$endpoint?$query"
    }

    /**
     * Calls Plex `/music/:/transcode/universal/decision` first so PMS creates the transcode
     * decision/session, then returns the matching `start.ogg` / `start.mp3` URL.
     */
    suspend fun resolveAndPrepareStreamUrl(
        httpClient: OkHttpClient,
        server: PlexServerConfig,
        clientIdentifier: String,
        track: MusicTrack,
        quality: StreamQuality
    ): String {
        if (quality == StreamQuality.MAXIMUM) return track.streamUrl
        val sessionId = UUID.randomUUID().toString()
        val streamUrl = buildStreamUrl(server, clientIdentifier, track, quality, sessionId)
        if (streamUrl == track.streamUrl) return streamUrl

        val decisionUrl = buildDecisionUrl(server, clientIdentifier, track, quality, sessionId)
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url(decisionUrl)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                httpClient.newCall(req).execute().close()
            }
        }
        return streamUrl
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
