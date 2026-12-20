package dev.sonica.app.core.plex.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// --- Plex.tv Auth & Discovery DTOs ---

@Serializable
data class PlexPinResponse(
    val id: Long,
    val code: String,
    val authToken: String? = null,
    val expiresIn: Int? = null
)

@Serializable
data class PlexUserResponse(
    val id: Long,
    val username: String = "",
    val title: String = "",
    val email: String = "",
    val thumb: String? = null,
    val subscription: PlexSubscription? = null,
    val subscriptions: List<PlexSubscription> = emptyList()
) {
    val hasActivePlexPass: Boolean
        get() = subscription?.active == true || subscriptions.any { it.active }
}

@Serializable
data class PlexSubscription(
    val active: Boolean = false,
    val status: String? = null,
    val plan: String? = null,
    val features: List<String> = emptyList()
)

@Serializable
data class PlexResource(
    val name: String,
    val product: String = "",
    val provides: String = "",
    val clientIdentifier: String,
    val accessToken: String? = null,
    val owned: Boolean = false,
    val presence: Boolean = false,
    val connections: List<PlexConnection> = emptyList()
)

@Serializable
data class PlexConnection(
    val protocol: String = "https",
    val address: String = "",
    val port: Int = 32400,
    val uri: String,
    val local: Boolean = false,
    val relay: Boolean = false
)

// --- Plex Media Server DTOs ---

@Serializable
data class PlexContainerResponse(
    @SerialName("MediaContainer")
    val mediaContainer: PlexMediaContainer = PlexMediaContainer()
)

@Serializable
data class PlexMediaContainer(
    val size: Int = 0,
    val totalSize: Int? = null,
    val playQueueID: Long? = null,
    val playQueueSelectedItemID: Long? = null,
    @SerialName("Directory")
    val directories: List<PlexDirectoryDto> = emptyList(),
    @SerialName("Metadata")
    val metadata: List<PlexMetadataDto> = emptyList(),
    @SerialName("Hub")
    val hubs: List<PlexHubDto> = emptyList()
)

@Serializable
data class PlexHubDto(
    val hubIdentifier: String = "",
    val title: String = "",
    val type: String = "",
    @SerialName("Metadata")
    val metadata: List<PlexMetadataDto> = emptyList()
)

@Serializable
data class PlexDirectoryDto(
    val key: String = "",
    val type: String = "",
    val title: String = "",
    val uuid: String = "",
    val thumb: String? = null
)

@Serializable
data class PlexMetadataDto(
    val ratingKey: String = "",
    val key: String = "",
    val parentRatingKey: String? = null,
    val grandparentRatingKey: String? = null,
    val type: String = "",
    val title: String = "",
    val parentTitle: String? = null,
    val grandparentTitle: String? = null,
    val originalTitle: String? = null,
    val summary: String? = null,
    val index: Int? = null,
    val parentIndex: Int? = null,
    val year: Int? = null,
    val thumb: String? = null,
    val parentThumb: String? = null,
    val grandparentThumb: String? = null,
    val art: String? = null,
    val duration: Long? = null,
    val userRating: Float? = null,
    val distance: Double? = null,
    val leafCount: Int? = null,
    val viewCount: Int? = null,
    @SerialName("Media")
    val media: List<PlexMediaDto> = emptyList()
)

@Serializable
data class PlexMediaDto(
    val id: Long = 0,
    val duration: Long? = null,
    val bitrate: Int? = null,
    val audioChannels: Int? = null,
    val audioCodec: String? = null,
    val container: String? = null,
    @SerialName("Part")
    val parts: List<PlexPartDto> = emptyList()
)

@Serializable
data class PlexPartDto(
    val id: Long = 0,
    val key: String = "",
    val duration: Long? = null,
    val file: String? = null,
    val size: Long? = null,
    val container: String? = null,
    @SerialName("Stream")
    val streams: List<PlexStreamDto> = emptyList()
)

@Serializable
data class PlexStreamDto(
    val id: Long = 0,
    val streamType: Int = 0, // 2 = audio, 4 = lyrics
    val codec: String? = null,
    val format: String? = null,
    val key: String? = null,
    val channels: Int? = null,
    val samplingRate: Int? = null,
    val bitDepth: Int? = null,
    val bitrate: Int? = null,
    val gain: String? = null,
    val albumGain: String? = null,
    val peak: String? = null,
    val albumPeak: String? = null,
    val loudness: String? = null,
    val lra: String? = null,
    val startRamp: String? = null,
    val endRamp: String? = null
)

// --- Clean Domain Models ---

@Serializable
data class PlexServerConfig(
    val name: String,
    val machineIdentifier: String,
    val baseUrl: String,
    val accessToken: String,
    val sectionId: String = "",
    val sectionTitle: String = "Music"
)

data class MusicSection(
    val id: String,
    val title: String,
    val uuid: String
)

data class RampPoint(
    val db: Float,
    val seconds: Float
)

data class TrackAudioProfile(
    val audioStreamId: Long? = null,
    val gainDb: Float? = null,
    val albumGainDb: Float? = null,
    val peak: Float? = null,
    val albumPeak: Float? = null,
    val loudnessLufs: Float? = null,
    val startRamp: List<RampPoint> = emptyList(),
    val endRamp: List<RampPoint> = emptyList(),
    val codec: String? = null,
    val bitrateKbps: Int? = null,
    val samplingRateHz: Int? = null,
    val bitDepth: Int? = null
)

data class MusicTrack(
    val ratingKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumRatingKey: String?,
    val artistRatingKey: String?,
    val trackNumber: Int,
    val discNumber: Int,
    val durationMs: Long,
    val year: Int?,
    val thumbUrl: String?,
    val streamUrl: String,
    val lyricsStreamKey: String?,
    val lyricsFormat: String?,
    val userRating: Float?,
    val sonicDistance: Double? = null,
    val audioProfile: TrackAudioProfile = TrackAudioProfile()
)

data class MusicAlbum(
    val ratingKey: String,
    val title: String,
    val artist: String,
    val artistRatingKey: String?,
    val year: Int?,
    val thumbUrl: String?,
    val trackCount: Int,
    val sonicDistance: Double? = null
)

data class MusicArtist(
    val ratingKey: String,
    val name: String,
    val thumbUrl: String?,
    val summary: String?,
    val sonicDistance: Double? = null
)

data class MusicPlaylist(
    val ratingKey: String,
    val title: String,
    val thumbUrl: String?,
    val trackCount: Int
)

data class SonicStation(
    val key: String,
    val title: String,
    val type: String,
    val thumbUrl: String?
)

data class PlexTagItem(
    val id: String,
    val title: String,
    val filterKey: String // "mood", "style", "decade"
)

data class LyricLine(
    val timestampMs: Long?,
    val text: String
)

data class LyricsDocument(
    val isSynced: Boolean,
    val lines: List<LyricLine>
)
