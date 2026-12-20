package dev.sonica.app.core.audio

import dev.sonica.app.core.data.GuestDjMode
import dev.sonica.app.core.plex.PlexMediaClient
import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.core.plex.model.PlexServerConfig

/**
 * Full suite of 8 Plexamp-inspired Guest DJs powered by Plex Pass Sonic Analysis.
 * Uses progressive distance thresholds and fallbacks so every DJ reliably populates Up Next.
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
        if (mode == GuestDjMode.OFF) return emptyList()

        val picks: List<MusicTrack> = when (mode) {
            GuestDjMode.OFF -> emptyList()

            GuestDjMode.STRETCH -> {
                if (nextTrack != null && nextTrack.ratingKey != currentTrack.ratingKey) {
                    val path = runCatching {
                        plexMediaClient.computeSonicPath(
                            server = server,
                            clientIdentifier = clientIdentifier,
                            startTrackKey = currentTrack.ratingKey,
                            endTrackKey = nextTrack.ratingKey
                        )
                    }.getOrDefault(emptyList())

                    path.filterNot {
                        it.ratingKey == currentTrack.ratingKey ||
                            it.ratingKey == nextTrack.ratingKey ||
                            it.ratingKey in existingQueueKeys
                    }.take(3)
                } else {
                    // Single track or end of queue: start a sonic journey from current track
                    plexMediaClient.getSonicRadioTracks(server, clientIdentifier, currentTrack, limit = 10)
                        .filterNot { it.ratingKey in existingQueueKeys }
                        .take(5)
                }
            }

            GuestDjMode.FREEZE -> {
                plexMediaClient.getSonicRadioTracks(server, clientIdentifier, currentTrack, limit = 20)
                    .filterNot { it.ratingKey in existingQueueKeys }
                    .take(6)
            }

            GuestDjMode.DOPPELGANGER -> {
                val twins = runCatching {
                    plexMediaClient.getSonicallySimilarTracks(
                        server = server,
                        clientIdentifier = clientIdentifier,
                        trackRatingKey = currentTrack.ratingKey,
                        limit = 15,
                        maxDistance = 0.65,
                        excludeGrandparentId = currentTrack.artistRatingKey
                    )
                }.getOrDefault(emptyList())

                twins.filterNot { it.ratingKey in existingQueueKeys }.take(3)
            }

            GuestDjMode.TWOFER -> {
                val artistKey = currentTrack.artistRatingKey
                if (artistKey != null) {
                    plexMediaClient.getArtistTopTracks(server, clientIdentifier, artistKey, limit = 15)
                        .filterNot { it.ratingKey == currentTrack.ratingKey || it.ratingKey in existingQueueKeys }
                        .take(2)
                } else {
                    emptyList()
                }
            }

            GuestDjMode.GROUPIE -> {
                val artistKey = currentTrack.artistRatingKey
                if (artistKey != null) {
                    val similarArtists = runCatching {
                        plexMediaClient.getSonicallySimilarArtists(server, clientIdentifier, artistKey, limit = 8, maxDistance = 0.70)
                    }.getOrDefault(emptyList())

                    val result = mutableListOf<MusicTrack>()
                    for (artist in similarArtists.shuffled()) {
                        val tracks = plexMediaClient.getArtistTopTracks(server, clientIdentifier, artist.ratingKey, limit = 8)
                        val pick = tracks.firstOrNull { it.ratingKey !in existingQueueKeys && result.none { r -> r.ratingKey == it.ratingKey } }
                        if (pick != null) result += pick
                        if (result.size >= 3) break
                    }
                    result
                } else {
                    emptyList()
                }
            }

            GuestDjMode.SIDEKICK -> {
                val albumKey = currentTrack.albumRatingKey
                if (albumKey != null) {
                    val similarAlbums = runCatching {
                        plexMediaClient.getSonicallySimilarAlbums(server, clientIdentifier, albumKey, limit = 8, maxDistance = 0.70)
                    }.getOrDefault(emptyList())

                    val result = mutableListOf<MusicTrack>()
                    for (album in similarAlbums.shuffled()) {
                        val tracks = runCatching {
                            plexMediaClient.getAlbumTracks(server, clientIdentifier, album.ratingKey)
                        }.getOrDefault(emptyList())
                        val pick = tracks.shuffled().firstOrNull {
                            it.ratingKey !in existingQueueKeys && result.none { r -> r.ratingKey == it.ratingKey }
                        }
                        if (pick != null) result += pick
                        if (result.size >= 3) break
                    }
                    result
                } else {
                    emptyList()
                }
            }

            GuestDjMode.CONTENDER -> {
                val artistKey = currentTrack.artistRatingKey
                if (artistKey != null) {
                    val similarArtists = runCatching {
                        plexMediaClient.getSonicallySimilarArtists(server, clientIdentifier, artistKey, limit = 6, maxDistance = 0.75)
                    }.getOrDefault(emptyList())

                    val result = mutableListOf<MusicTrack>()
                    for (artist in similarArtists.take(3)) {
                        val top = plexMediaClient.getArtistTopTracks(server, clientIdentifier, artist.ratingKey, limit = 6)
                        val pick = top.firstOrNull { it.ratingKey !in existingQueueKeys && result.none { r -> r.ratingKey == it.ratingKey } }
                        if (pick != null) result += pick
                    }
                    result
                } else {
                    emptyList()
                }
            }

            GuestDjMode.GEMINI -> {
                val twins = runCatching {
                    plexMediaClient.getSonicallySimilarTracks(
                        server = server,
                        clientIdentifier = clientIdentifier,
                        trackRatingKey = currentTrack.ratingKey,
                        limit = 15,
                        maxDistance = 0.65,
                        excludeParentId = currentTrack.albumRatingKey
                    )
                }.getOrDefault(emptyList())

                twins.filterNot { it.ratingKey in existingQueueKeys }.take(3)
            }
        }

        if (picks.isNotEmpty()) return picks

        // Universal fallback so an enabled Guest DJ always queues music
        return plexMediaClient.getSonicRadioTracks(server, clientIdentifier, currentTrack, limit = 10)
            .filterNot { it.ratingKey in existingQueueKeys }
            .take(3)
    }
}
