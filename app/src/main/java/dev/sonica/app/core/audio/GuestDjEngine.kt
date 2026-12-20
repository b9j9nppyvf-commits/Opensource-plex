package dev.sonica.app.core.audio

import dev.sonica.app.core.data.GuestDjMode
import dev.sonica.app.core.plex.PlexMediaClient
import dev.sonica.app.core.plex.model.MusicTrack
import dev.sonica.app.core.plex.model.PlexServerConfig

/**
 * Full suite of 8 Plexamp-inspired Guest DJs powered by Plex Pass Sonic Analysis:
 * - DJ Stretch: Sonic Adventure bridges between consecutive queue tracks.
 * - DJ Freeze: Locks onto the current track's sonic neighborhood endlessly.
 * - DJ Doppelgänger: Interleaves close sonic twins from other artists.
 * - DJ Twofer: Adds a second popular track from the same artist.
 * - DJ Groupie: Picks a track from a sonically similar artist.
 * - DJ Sidekick: Picks a track from a sonically similar album.
 * - DJ Contender: Picks a top track from a sonically related artist.
 * - DJ Gemini: Pairs each track with a close sonic twin from a different album.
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
                        limit = 18,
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

                twins.filterNot { it.ratingKey in existingQueueKeys }.take(1)
            }

            GuestDjMode.TWOFER -> {
                val artistKey = currentTrack.artistRatingKey ?: return emptyList()
                val topTracks = runCatching {
                    plexMediaClient.getArtistTopTracks(server, clientIdentifier, artistKey, limit = 12)
                }.getOrDefault(emptyList())

                topTracks
                    .filterNot { it.ratingKey == currentTrack.ratingKey || it.ratingKey in existingQueueKeys }
                    .take(1)
            }

            GuestDjMode.GROUPIE -> {
                val artistKey = currentTrack.artistRatingKey ?: return emptyList()
                val similarArtists = runCatching {
                    plexMediaClient.getSonicallySimilarArtists(server, clientIdentifier, artistKey, limit = 6)
                }.getOrDefault(emptyList())

                for (artist in similarArtists.shuffled()) {
                    val tracks = runCatching {
                        plexMediaClient.getArtistTopTracks(server, clientIdentifier, artist.ratingKey, limit = 6)
                    }.getOrDefault(emptyList())
                    val pick = tracks.firstOrNull { it.ratingKey !in existingQueueKeys }
                    if (pick != null) return listOf(pick)
                }
                emptyList()
            }

            GuestDjMode.SIDEKICK -> {
                val albumKey = currentTrack.albumRatingKey ?: return emptyList()
                val similarAlbums = runCatching {
                    plexMediaClient.getSonicallySimilarAlbums(server, clientIdentifier, albumKey, limit = 6)
                }.getOrDefault(emptyList())

                for (album in similarAlbums.shuffled()) {
                    val tracks = runCatching {
                        plexMediaClient.getAlbumTracks(server, clientIdentifier, album.ratingKey)
                    }.getOrDefault(emptyList())
                    val pick = tracks.shuffled().firstOrNull { it.ratingKey !in existingQueueKeys }
                    if (pick != null) return listOf(pick)
                }
                emptyList()
            }

            GuestDjMode.CONTENDER -> {
                val artistKey = currentTrack.artistRatingKey ?: return emptyList()
                val similarArtists = runCatching {
                    plexMediaClient.getSonicallySimilarArtists(server, clientIdentifier, artistKey, limit = 5)
                }.getOrDefault(emptyList())

                val picks = mutableListOf<MusicTrack>()
                for (artist in similarArtists.take(2)) {
                    val top = runCatching {
                        plexMediaClient.getArtistTopTracks(server, clientIdentifier, artist.ratingKey, limit = 5)
                    }.getOrDefault(emptyList())
                    val candidate = top.firstOrNull {
                        it.ratingKey !in existingQueueKeys && picks.none { p -> p.ratingKey == it.ratingKey }
                    }
                    if (candidate != null) picks += candidate
                }
                picks
            }

            GuestDjMode.GEMINI -> {
                val twins = runCatching {
                    plexMediaClient.getSonicallySimilarTracks(
                        server = server,
                        clientIdentifier = clientIdentifier,
                        trackRatingKey = currentTrack.ratingKey,
                        limit = 10,
                        maxDistance = 0.28,
                        excludeParentId = currentTrack.albumRatingKey
                    )
                }.getOrDefault(emptyList())

                twins.filterNot { it.ratingKey in existingQueueKeys }.take(1)
            }
        }
    }
}
