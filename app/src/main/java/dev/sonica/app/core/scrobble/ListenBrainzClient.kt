package dev.sonica.app.core.scrobble

import dev.sonica.app.core.plex.model.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
private data class LbSubmitRequest(
    val listen_type: String,
    val payload: List<LbPayloadItem>
)

@Serializable
private data class LbPayloadItem(
    val listened_at: Long? = null,
    val track_metadata: LbTrackMetadata
)

@Serializable
private data class LbTrackMetadata(
    val artist_name: String,
    val track_name: String,
    val release_name: String? = null
)

class ListenBrainzClient(
    private val httpClient: OkHttpClient,
    private val json: Json
) {
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun submitPlayingNow(token: String, track: MusicTrack) {
        if (token.isBlank()) return
        submit(
            token = token,
            body = LbSubmitRequest(
                listen_type = "playing_now",
                payload = listOf(
                    LbPayloadItem(
                        track_metadata = LbTrackMetadata(
                            artist_name = track.artist,
                            track_name = track.title,
                            release_name = track.album.takeIf { it.isNotBlank() }
                        )
                    )
                )
            )
        )
    }

    suspend fun submitListen(token: String, track: MusicTrack, listenedAtEpochSec: Long = System.currentTimeMillis() / 1000L) {
        if (token.isBlank()) return
        submit(
            token = token,
            body = LbSubmitRequest(
                listen_type = "single",
                payload = listOf(
                    LbPayloadItem(
                        listened_at = listenedAtEpochSec,
                        track_metadata = LbTrackMetadata(
                            artist_name = track.artist,
                            track_name = track.title,
                            release_name = track.album.takeIf { it.isNotBlank() }
                        )
                    )
                )
            )
        )
    }

    private suspend fun submit(token: String, body: LbSubmitRequest) = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(body).toRequestBody(mediaType)
            val req = Request.Builder()
                .url("https://api.listenbrainz.org/1/submit-listens")
                .header("Authorization", "Token ${token.trim()}")
                .post(payload)
                .build()
            httpClient.newCall(req).execute().close()
        }
    }
}
