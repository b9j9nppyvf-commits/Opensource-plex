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

    private fun buildHlsQueryParams(
        server: PlexServerConfig,
        clientIdentifier: String,
        track: MusicTrack,
        quality: StreamQuality,
        sessionId: String
    ): String {
        val targetBitrate = quality.bitrateKbps ?: 192
        val targetCodec = quality.codec ?: "mp3"
        val isOpus = targetCodec == "opus"
        // Plex Universal Transcoder uses fMP4 (mp4) segments for Opus HLS and mpegts for MP3 HLS
        val container = if (isOpus) "mp4" else "mpegts"

        val encodedPath = URLEncoder.encode("/library/metadata/${track.ratingKey}", "UTF-8")
        val encodedToken = URLEncoder.encode(server.accessToken, "UTF-8")
        val encodedClientId = URLEncoder.encode(clientIdentifier, "UTF-8")
        val profileExtra = URLEncoder.encode(
            "add-transcode-target(type=musicProfile&context=streaming&protocol=hls&container=$container&audioCodec=$targetCodec)",
            "UTF-8"
        )

        return "path=$encodedPath" +
            "&protocol=hls" +
            "&fastSeek=1" +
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
            "&X-Plex-Version=0.2.7" +
            "&X-Plex-Platform=Android" +
            "&X-Plex-Device=Android" +
            "&X-Plex-Client-Profile-Name=Android" +
            "&X-Plex-Client-Profile-Extra=$profileExtra" +
            "&X-Plex-Client-Identifier=$encodedClientId" +
            "&X-Plex-Token=$encodedToken"
    }

    /**
     * Builds the Plex `/music/:/transcode/universal/decision` URL to register the seekable HLS
     * transcode session with Plex Media Server before opening `start.m3u8`.
     */
    fun buildDecisionUrl(
        server: PlexServerConfig,
        clientIdentifier: String,
        track: MusicTrack,
        quality: StreamQuality,
        sessionId: String
    ): String {
        val base = server.baseUrl.trimEnd('/')
        val query = buildHlsQueryParams(server, clientIdentifier, track, quality, sessionId)
        return "$base/music/:/transcode/universal/decision?$query"
    }

    /**
     * Resolves the optimal Plex stream URL for [track] under [quality].
     * - `MAXIMUM` always direct-plays the original file.
     * - Otherwise constructs a **seekable HLS** (`start.m3u8` + `fastSeek=1`) URL using
     *   fMP4/Opus for Opus tiers and MPEG-TS/MP3 for MP3 tiers.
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

        if (!isLossless && sourceCodec == targetCodec && sourceBitrate != null && sourceBitrate in 1..targetBitrate) {
            return track.streamUrl
        }

        val base = server.baseUrl.trimEnd('/')
        val query = buildHlsQueryParams(server, clientIdentifier, track, quality, sessionId)
        return "$base/music/:/transcode/universal/start.m3u8?$query"
    }

    /**
     * Calls Plex `/music/:/transcode/universal/decision` first so PMS creates the transcode
     * decision/session, then returns the matching seekable `start.m3u8` URL.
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
     * Builds a progressive single-file HTTP URL suitable for offline downloads.
     */
    fun buildDownloadUrl(
        server: PlexServerConfig,
        clientIdentifier: String,
        track: MusicTrack,
        quality: StreamQuality
    ): String {
        if (quality == StreamQuality.MAXIMUM) return track.streamUrl
        val targetBitrate = quality.bitrateKbps ?: 192
        val base = server.baseUrl.trimEnd('/')
        val encodedPath = URLEncoder.encode("/library/metadata/${track.ratingKey}", "UTF-8")
        val encodedToken = URLEncoder.encode(server.accessToken, "UTF-8")
        val encodedClientId = URLEncoder.encode(clientIdentifier, "UTF-8")
        val profileExtra = URLEncoder.encode(
            "add-transcode-target(type=musicProfile&context=streaming&protocol=http&container=mp3&audioCodec=mp3)",
            "UTF-8"
        )
        return "$base/music/:/transcode/universal/start.mp3" +
            "?path=$encodedPath" +
            "&protocol=http" +
            "&mediaIndex=0" +
            "&partIndex=0" +
            "&musicBitrate=$targetBitrate" +
            "&maxAudioBitrate=$targetBitrate" +
            "&directPlay=0" +
            "&directStream=0" +
            "&hasMDE=1" +
            "&session=${UUID.randomUUID()}" +
            "&X-Plex-Product=Sonica" +
            "&X-Plex-Version=0.2.7" +
            "&X-Plex-Platform=Android" +
            "&X-Plex-Device=Android" +
            "&X-Plex-Client-Profile-Name=Android" +
            "&X-Plex-Client-Profile-Extra=$profileExtra" +
            "&X-Plex-Client-Identifier=$encodedClientId" +
            "&X-Plex-Token=$encodedToken"
    }
}
