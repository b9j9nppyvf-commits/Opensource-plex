package dev.sonica.app.core.audio

import dev.sonica.app.core.data.GuestDjMode
import dev.sonica.app.core.plex.PlexMediaClient
import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.core.plex.model.PlexServerConfig

/**
 * Plexamp-inspired Guest DJs powered by Plex Pass Sonic Analysis:
 * - DJ Stretch: computes a smooth Sonic Adventure bridge between consecutive queue tracks.
 * - DJ Freeze: locks onto the current track's sonic neighborhood and keeps feeding similar tracks.
 * - DJ Doppelgänger: interleaves close sonic twins from other artists right after each track.
 */
class GuestDjEngine(
    private val plexMediaClient: PlexMediaClient
) {
    suspend fun generateInsertions(
        mode: GuestDjMode,
        server: PlexServerConfig,
        clientIdentifier: String,
        currentTrack: MusicTrack,
        nextTrack: MusicTrack?,
        existingQueueKeys: Set<String>
    ): List<MusicTrack> {
        return when (mode) {
            GuestDjMode.OFF -> emptyList()

            GuestDjMode.STRETCH -> {
                if (nextTrack == null || nextTrack.ratingKey == currentTrack.ratingKey) return emptyList()
                // Skip bridging consecutive tracks on the same album
                if (!currentTrack.albumRatingKey.isNullOrBlank() &&
                    currentTrack.albumRatingKey == nextTrack.albumRatingKey &&
                    currentTrack.trackNumber + 1 == nextTrack.trackNumber
                ) {
                    return emptyList()
                }
                val path = runCatching {
                    plexMediaClient.computeSonicPath(
                        server = server,
                        clientIdentifier = clientIdentifier,
                        startTrackKey = currentTrack.ratingKey,
                        endTrackKey = nextTrack.ratingKey
                    )
                }.getOrDefault(emptyList())

                // Drop start and end (already in queue) and keep up to 3 bridge tracks
                path.filterNot {
                    it.ratingKey == currentTrack.ratingKey ||
                        it.ratingKey == nextTrack.ratingKey ||
                        it.ratingKey in existingQueueKeys
                }.take(3)
            }

            GuestDjMode.FREEZE -> {
                val similar = runCatching {
                    plexMediaClient.getSonicallySimilarTracks(
                        server = server,
                        clientIdentifier = clientIdentifier,
                        trackRatingKey = currentTrack.ratingKey,
                        limit = 15,
                        maxDistance = 0.28
                    )
                }.getOrDefault(emptyList())

                similar.filterNot { it.ratingKey in existingQueueKeys }.take(4)
            }

            GuestDjMode.DOPPELGANGER -> {
                val twins = runCatching {
                    plexMediaClient.getSonicallySimilarTracks(
                        server = server,
                        clientIdentifier = clientIdentifier,
                        trackRatingKey = currentTrack.ratingKey,
                        limit = 10,
                        maxDistance = 0.30,
                        excludeGrandparentId = currentTrack.artistRatingKey
                    )
                }.getOrDefault(emptyList())

                twins.filterNot { it.ratingKey in existingQueueKeys }.take(2)
            }
        }
    }
}
